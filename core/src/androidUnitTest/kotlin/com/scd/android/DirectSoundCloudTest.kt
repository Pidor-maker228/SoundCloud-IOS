package com.scd.android

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.AssertTrue
import org.junit.Test

class DirectSoundCloudTest {
    @Test
    fun searchUsesSoundCloudAndRefreshesTheClientIdOn401() = runBlocking {
        Prefs.init(MemorySettings())
        val previousDirect = Prefs.directSoundCloud
        val previousEngine = if (Http.ready) Http.engine else null
        val store = MemorySettings().apply {
            edit().putString("client_id", "old-client").putLong("client_id_at", nowMillis()).apply()
        }
        val requests = mutableListOf<String>()
        try {
            Prefs.changeDirectSoundCloud(true)
            ScAnon.init(store)
            Http.engine = object : HttpEngine {
                override suspend fun execute(req: HttpRequest): HttpResponse {
                    requests += req.url
                    if ("client_id=old-client" in req.url) {
                        return HttpResponse(401, emptyMap(), ByteArray(0), req.url)
                    }
                    return HttpResponse(
                        200,
                        emptyMap(),
                        """{"collection":[{"id":42,"title":"Direct track","duration":1000}],"next_href":"https://api-v2.soundcloud.com/search/tracks?offset=20"}""".encodeToByteArray(),
                        req.url,
                    )
                }

                override fun <T> stream(req: HttpRequest, block: (HttpStream) -> T): T {
                    val body = """{"hydratable":"apiClient","data":{"id":"new-client"}}""".encodeToByteArray()
                    val stream = object : HttpStream {
                        override val code = 200
                        override fun header(name: String): String? = null
                        private var offset = 0
                        override fun read(buf: ByteArray): Int {
                            if (offset >= body.size) return -1
                            val size = minOf(buf.size, body.size - offset)
                            body.copyInto(buf, 0, offset, offset + size)
                            offset += size
                            return size
                        }
                    }
                    return block(stream)
                }
            }

            val page = Api.searchTracks("direct test")

            assertEquals("soundcloud:tracks:42", page.collection.single().urn)
            assertEquals("Direct track", page.collection.single().title)
            assertTrue(page.has_more)
            assertTrue(requests.all { it.startsWith("https://api-v2.soundcloud.com/") })
            assertTrue(requests.any { "client_id=new-client" in it })
        } finally {
            Prefs.changeDirectSoundCloud(previousDirect)
            if (previousEngine != null) Http.engine = previousEngine
            else Http::class.java.getDeclaredField("engine").apply { isAccessible = true }.set(null, null)
        }
    }
}
