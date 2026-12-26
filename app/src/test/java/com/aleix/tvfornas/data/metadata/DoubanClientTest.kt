package com.aleix.tvfornas.data.metadata

import org.junit.Assert.*
import org.junit.Test

class DoubanClientTest {
    @Test fun requireUniqueTitleAndReleaseYear() {
        val hits = """[{"title":"月球","sub_title":"Moon","year":"2009","id":"123"},
            {"title":"月球","year":"2018","id":"456"}]"""
        assertEquals("123", matchSubject(hits, "moon", 2009))
        assertNull(matchSubject(hits, "月球", null))
        assertNull(matchSubject(hits, "月球", 2008))
        assertNull(matchSubject(hits, "月球之旅", 2009))
    }

    @Test fun readStructuredCreditsAndRejectWrongTypeOrYear() {
        val page = """<script type="application/ld+json">
            {"@type":"Movie","image":"https://example.org/poster.jpg","datePublished":"2009-07-10",
            "actor":[{"name":"Sam"}],"director":[{"name":"Duncan"}],
            "description":"科幻电影","aggregateRating":{"ratingValue":"8.5"}}
            </script>"""
        val result = checkNotNull(readSubject(page, false, 2009))
        assertEquals(8.5, result.rating)
        assertTrue(result.credits!!.contains("Sam"))
        assertEquals("科幻电影", result.overview)
        assertNull(readSubject(page, true, 2009))
        assertNull(readSubject(page, false, 2020))
        assertNull(readSubject(page.replace("8.5", "11.0"), false, 2009)?.rating)
        assertNull(readSubject("<html>登录</html>", false, null))
    }
}
