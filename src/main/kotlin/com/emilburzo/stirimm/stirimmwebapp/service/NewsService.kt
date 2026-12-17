package com.emilburzo.stirimm.stirimmwebapp.service

import com.emilburzo.stirimm.stirimmwebapp.persistence.NewsRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

@Service
class NewsService(
    private val repository: NewsRepository,
    private val clusterService: NewsClusterService
) {

    private val logger = LoggerFactory.getLogger(javaClass)

    @Volatile
    private var cachedClusters: List<NewsCluster>? = null

    @Volatile
    private var frequencies: DocumentFrequencies? = null

    @Volatile
    private var frequenciesLoadedAt: Instant = Instant.EPOCH

    fun findRecent(): List<NewsCluster> {
        // Lazy init: if cache hasn't been populated yet (startup race),
        // the first request triggers a synchronous load.
        cachedClusters?.let { return it }
        synchronized(this) {
            cachedClusters?.let { return it }
            refresh()
            return cachedClusters ?: emptyList()
        }
    }

    fun refresh() {
        val articles = repository.findTop300ByOrderByPublishDateDesc().toList()
        cachedClusters = clusterService.cluster(articles, documentFrequencies())
    }

    // Word counts over the last FREQUENCIES_PERIOD, reloaded at most once per FREQUENCIES_MAX_AGE
    private fun documentFrequencies(): DocumentFrequencies {
        val current = frequencies
        val now = Instant.now()
        if (current != null && Duration.between(frequenciesLoadedAt, now) < FREQUENCIES_MAX_AGE) return current
        return try {
            val since = LocalDateTime.now(ZoneOffset.UTC).minus(FREQUENCIES_PERIOD)
            val articles = repository.findByPublishDateAfter(since)
            DocumentFrequencies.of(articles).also {
                frequencies = it
                frequenciesLoadedAt = now
                logger.info("Word frequencies loaded from {} articles", articles.size)
            }
        } catch (e: Exception) {
            logger.warn("Loading word frequencies failed, keeping the previous ones", e)
            current ?: DocumentFrequencies.UNIFORM
        }
    }

    companion object {
        private val FREQUENCIES_PERIOD = Duration.ofDays(30)
        private val FREQUENCIES_MAX_AGE = Duration.ofHours(24)
    }
}
