package com.emilburzo.stirimm.stirimmwebapp.controller

import com.emilburzo.stirimm.stirimmwebapp.persistence.News
import com.emilburzo.stirimm.stirimmwebapp.persistence.NewsRepository
import com.emilburzo.stirimm.stirimmwebapp.service.NewsService
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.time.LocalDateTime
import java.time.ZoneOffset

@SpringBootTest
@AutoConfigureMockMvc
class IndexControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var repository: NewsRepository

    @Autowired
    private lateinit var service: NewsService

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Test
    fun `GET popular redirects to populare with 301`() {
        mockMvc.perform(get("/popular"))
            .andExpect(status().isMovedPermanently)
            .andExpect(header().string("Location", "/populare"))
    }

    @Test
    fun `markup in a headline stays inside the JSON-LD`() {
        val title = "Știre </script><script>alert(1)</script> <!-- \"test\""
        val now = LocalDateTime.now(ZoneOffset.UTC)
        repository.save(News(1, now, now, title, "descriere", "https://example.org/1", "test"))
        service.refresh()
        try {
            val page = mockMvc.perform(get("/")).andReturn().response.getContentAsString(Charsets.UTF_8)

            assertFalse(page.contains("<script>alert(1)"))
            val jsonLd = page.substringAfter("<script type=\"application/ld+json\">").substringBefore("</script>")
            assertEquals(title, objectMapper.readTree(jsonLd).at("/mainEntity/itemListElement/0/item/headline").asString())
        } finally {
            repository.deleteById(1)
            service.refresh()
        }
    }
}
