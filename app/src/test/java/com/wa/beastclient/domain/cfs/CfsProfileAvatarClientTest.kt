package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class CfsProfileAvatarClientTest {
    private val site = "https://school.example/wp/".toHttpUrl()

    @Test fun readsOnlyOwnAvatarAndKeepsCredentialsOnSchoolHost() = runBlocking {
        val image = "https://secure.gravatar.com/avatar/test?s=96"
        val transport = CfsTransport { url, authorization, body ->
            assertEquals(site.host, url.host)
            assertEquals(site.encodedPath, url.encodedPath)
            assertEquals("/wp/v2/users/me", url.queryParameter("rest_route"))
            assertEquals("avatar_urls", url.queryParameter("_fields"))
            assertTrue(authorization.startsWith("Basic "))
            assertNull(body)
            CfsResult.Ok(CfsHttpResponse(200, """{"avatar_urls":{"96":"$image"}}"""))
        }
        val client = CfsProfileAvatarClient(CfsConnection(site.toString(), "test", "not-real"),
            transport) { url ->
            assertEquals(image, url.toString())
            byteArrayOf(1, 2, 3)
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), client.load())
    }

    @Test fun rejectsUntrustedAndNonHttpsImageLocations() {
        for (bad in listOf(
            "http://school.example/avatar", "https://elsewhere.example/avatar",
            "https://school.example:8443/avatar", "https://user@school.example/avatar",
            "https://secure.gravatar.com.bad.example/avatar",
        )) assertNull(cfsAvatarUrl(site, """{"avatar_urls":{"96":"$bad"}}"""))
        val sameOrigin = "https://school.example/wp/photo.png"
        assertEquals(sameOrigin, cfsAvatarUrl(site, """{"avatar_urls":{"48":"$sameOrigin"}}""").toString())
    }

    @Test fun doesNotFetchImageWhenLoginIsRejected() = runBlocking {
        val client = CfsProfileAvatarClient(CfsConnection(site.toString(), "test", "not-real"),
            CfsTransport { _, _, _ -> CfsResult.Ok(CfsHttpResponse(401, "")) }) {
            error("Should not download")
        }
        assertNull(client.load())
    }
}
