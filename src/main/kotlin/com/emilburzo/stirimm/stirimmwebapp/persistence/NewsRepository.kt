package com.emilburzo.stirimm.stirimmwebapp.persistence

import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import java.time.LocalDateTime

interface NewsRepository : CrudRepository<News, Long> {

    fun findTop300ByOrderByPublishDateDesc(): Iterable<News>

    fun findByPublishDateAfter(since: LocalDateTime): List<News>

    @Query("SELECT MAX(n.id) FROM News n")
    fun findMaxId(): Long?

}
