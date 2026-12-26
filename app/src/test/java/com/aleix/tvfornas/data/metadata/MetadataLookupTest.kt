package com.aleix.tvfornas.data.metadata

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class MetadataLookupTest {
    private fun client(status: Int = 200, response: (String) -> String) =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status)
                .message("fixture").body(response(request.url.encodedPath).toResponseBody()).build()
        }.build()

    @Test fun doubanBilingualLookupWithoutTmdbKey() {
        assertEquals("流浪地球2", doubanQuery("流浪地球2 The Wandering Earth II"))
        assertEquals("The Moon", doubanQuery("The Moon"))
        val api = DoubanClient(client {
            when (it) {
                "/j/subject_suggest" -> """[{"title":"月球","year":"2009","id":"123"}]"""
                "/subject/123/" -> """<script type="application/ld+json">{"@type":"Movie",
                    "aggregateRating":{"ratingValue":8.1}}</script>"""
                else -> error("Unexpected path $it")
            }
        })
        assertEquals(8.1, api.lookup("月球 Moon", 2009, false)?.rating)
    }

    @Test fun tmdbReturnsImagesCollectionAndCredits() = runBlocking {
        val tmdb = TmdbApiClient(client {
            when (it) {
                "/3/search/movie" -> """{"results":[{"id":41,"title":"月球"}]}"""
                "/3/movie/41" -> """{"id":41,"title":"月球","poster_path":"/a.jpg","backdrop_path":"/b.jpg",
                    "belongs_to_collection":{"name":"合集测试"},"credits":{"cast":[{"name":"演员甲"}],
                    "crew":[{"name":"导演乙","job":"Director"}]}}"""
                else -> error("Unexpected path $it")
            }
        })
        val info = checkNotNull(tmdb.scrapeForParsedFile(MediaFilenameParser.parse("月球.2009.mkv"), "fixture"))
        assertEquals("合集测试", info.collectionName)
        assertTrue(info.credits!!.contains("导演乙"))
        assertTrue(info.credits.contains("演员甲"))
        assertTrue(info.backdropUrl!!.endsWith("/b.jpg"))
        assertTrue(info.posterUrl!!.endsWith("/a.jpg"))
    }

    @Test fun rateLimitStopsLookup() {
        val api = DoubanClient(client(429) { "" })
        assertThrows(IOException::class.java) { api.lookup("月球", 2009, false) }
    }
}
