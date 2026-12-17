package com.emilburzo.stirimm.stirimmwebapp.service

import com.emilburzo.stirimm.stirimmwebapp.persistence.News
import kotlin.math.ln
import kotlin.math.min

/**
 * In how many articles of a reference period each content word appears. Words that most articles share
 * ("baia", "mare", "maramures", month names, police press-release wording) weigh less in the word-level
 * similarity, so sharing only them doesn't make two articles the same story.
 */
class DocumentFrequencies(private val documents: Int, private val counts: Map<String, Int>) {

    /**
     * min(1, idf / [CAP]): words in fewer than ~1/e^CAP of the articles (about 1 in 20) keep the full weight,
     * as with plain Dice; more common words weigh proportionally less.
     */
    fun weight(word: String): Double {
        if (documents == 0) return 1.0
        val idf = ln(documents.toDouble() / maxOf(counts[word] ?: 0, 1))
        return min(1.0, idf / CAP)
    }

    companion object {
        const val CAP = 3.0

        /** Every word weighs 1: plain Dice. */
        val UNIFORM = DocumentFrequencies(0, emptyMap())

        fun of(articles: Collection<News>): DocumentFrequencies {
            val counts = HashMap<String, Int>()
            for (article in articles) {
                val words = NewsClusterService.words(article.title) +
                    NewsClusterService.words(article.description.take(NewsClusterService.DESCRIPTION_CHARS))
                for (word in words) counts.merge(word, 1, Int::plus)
            }
            return DocumentFrequencies(articles.size, counts)
        }
    }
}
