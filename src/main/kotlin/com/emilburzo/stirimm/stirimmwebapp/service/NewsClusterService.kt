package com.emilburzo.stirimm.stirimmwebapp.service

import com.emilburzo.stirimm.stirimmwebapp.persistence.News
import org.springframework.stereotype.Service
import java.text.Normalizer

data class NewsCluster(
    val primary: News,
    val duplicates: List<News>
)

@Service
class NewsClusterService {

    fun cluster(
        articles: List<News>,
        frequencies: DocumentFrequencies = DocumentFrequencies.UNIFORM
    ): List<NewsCluster> {
        val n = articles.size
        if (n == 0) return emptyList()

        // Union-Find
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (c != r) { val next = parent[c]; parent[c] = r; c = next }
            return r
        }
        fun union(a: Int, b: Int) { parent[find(a)] = find(b) }

        // Precompute trigram sets and weighted content words
        val titleTrigrams = articles.map { trigrams(it.title) }
        val descTrigrams = articles.map { trigrams(it.description.take(DESCRIPTION_CHARS)) }
        val titleWords = articles.map { weigh(words(it.title), frequencies) }
        val descWords = articles.map { weigh(words(it.description.take(DESCRIPTION_CHARS)), frequencies) }

        // Four scoring signals (best one wins):
        // 1. Title char-trigram Jaccard — catches similar titles
        // 2. Description char-trigram Jaccard (×0.9) — catches copy-pasted press releases
        // 3. Description word-level Dice (stop words removed, common words weighted down) — catches same-event
        //    articles with different prose but shared entities/numbers/key terms
        // 4. Title word-level Dice (×0.9, same weights) — catches same-event articles covered from different
        //    angles that share key entity names (proper nouns, locations) in their titles
        fun score(i: Int, j: Int): Double = maxOf(
            jaccardSimilarity(titleTrigrams[i], titleTrigrams[j]),
            jaccardSimilarity(descTrigrams[i], descTrigrams[j]) * 0.9,
            weightedDice(descWords[i], descWords[j]),
            weightedDice(titleWords[i], titleWords[j]) * 0.9
        )

        // Cross-source: threshold 0.35 (same event covered by different outlets)
        // Same-source: threshold 0.8 (catch true duplicates, e.g. RSS republish with minor edits)
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val threshold = if (articles[i].source == articles[j].source) SAME_SOURCE_THRESHOLD else CROSS_SOURCE_THRESHOLD
                if (score(i, j) > threshold) {
                    union(i, j)
                }
            }
        }

        // Group by cluster root
        val groups = mutableMapOf<Int, MutableList<Int>>()
        for (i in 0 until n) {
            groups.getOrPut(find(i)) { mutableListOf() }.add(i)
        }

        // For each cluster:
        // 1. Primary: collapse each source to its latest article (corrected version), then pick the earliest
        //    across sources (first to report)
        // 2. Per other source: its article closest to the primary — a source can have another story's article in
        //    the cluster when two stories got linked — and of that article's republished versions, the latest
        return groups.values.map { indices ->
            val bySource = indices.groupBy { articles[it].source }
            val primaryIndex = bySource.values
                .map { sourceIndices -> sourceIndices.maxBy { articles[it].publishDate } }
                .minBy { articles[it].publishDate }
            val primary = articles[primaryIndex]
            val duplicates = bySource
                .filterKeys { it != primary.source }
                .values
                .map { sourceIndices ->
                    val closest = sourceIndices.maxWith(
                        compareBy({ score(primaryIndex, it) }, { articles[it].publishDate })
                    )
                    sourceIndices
                        .filter { it == closest || score(closest, it) > SAME_SOURCE_THRESHOLD }
                        .maxBy { articles[it].publishDate }
                }
                .sortedBy { articles[it].publishDate }
                .map { articles[it] }
            NewsCluster(primary = primary, duplicates = duplicates)
        }.sortedByDescending { it.primary.publishDate }
    }

    companion object {
        const val CROSS_SOURCE_THRESHOLD = 0.35
        const val SAME_SOURCE_THRESHOLD = 0.8

        // Descriptions are compared on their start: enough for press release copies
        const val DESCRIPTION_CHARS = 500

        // NFKD decomposition normalizes Unicode mathematical bold/italic/sans-serif characters
        // (e.g. 𝐓𝐀𝐑𝐎𝐌 → TAROM) which news sites use for styling. Also strips diacritics
        // (ă→a, ș→s) which improves matching across variant spellings.
        private val COMBINING_MARKS = Regex("\\p{M}")
        private fun normalizeUnicode(text: String): String {
            return Normalizer.normalize(text, Normalizer.Form.NFKD).replace(COMBINING_MARKS, "")
        }

        // Common Romanian stop words — filtered from word-level comparison to focus on
        // content words (entity names, numbers, domain-specific terms).
        // Stored in normalized form (no diacritics) to match NFKD-normalized input.
        private val STOP_WORDS = setOf(
            "al", "am", "ar", "au", "ca", "ce", "cu", "da", "de", "din", "ea", "ei",
            "el", "eu", "fi", "ia", "ii", "la", "le", "li", "mai", "ne", "ni", "nu",
            "pe", "sa", "se", "si", "un", "va", "in", "una", "sau", "cum",
            "dar", "ori", "prin", "sub", "tot", "sunt", "este", "fost", "care", "pentru",
            "dupa", "intre", "aceasta", "acest", "asupra", "fiind", "intr"
        )

        fun trigrams(text: String): Set<String> {
            val normalized = normalizeUnicode(text).lowercase().replace(Regex("\\s+"), " ").trim()
            if (normalized.length < 3) return emptySet()
            return (0..normalized.length - 3).mapTo(mutableSetOf()) { normalized.substring(it, it + 3) }
        }

        fun words(text: String): Set<String> {
            return normalizeUnicode(text).lowercase()
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .toSet()
        }

        fun weigh(words: Set<String>, frequencies: DocumentFrequencies): Map<String, Double> =
            words.associateWith { frequencies.weight(it) }

        fun jaccardSimilarity(a: Set<String>, b: Set<String>): Double {
            if (a.isEmpty() && b.isEmpty()) return 0.0
            val intersection = a.count { it in b }
            val union = a.size + b.size - intersection
            return if (union == 0) 0.0 else intersection.toDouble() / union
        }

        /** Sørensen–Dice over weighted words: 2 × weight(A ∩ B) / (weight(A) + weight(B)). */
        fun weightedDice(a: Map<String, Double>, b: Map<String, Double>): Double {
            val total = a.values.sum() + b.values.sum()
            if (total == 0.0) return 0.0
            val shared = a.entries.sumOf { (word, weight) -> if (word in b) weight else 0.0 }
            return 2.0 * shared / total
        }
    }
}
