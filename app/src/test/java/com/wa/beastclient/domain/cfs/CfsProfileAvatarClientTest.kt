package com.wa.beastclient.domain.cfs

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CfsProfileAvatarClientTest {
    private val site = CfsConnection("https://school.example/wp/", "tester", "not-real")

    @Test fun postsOnlyImageToCurrentUserOnConnectedSite() = runBlocking {
        val client = CfsProfileAvatarClient(site, CfsTransport { url, auth, body ->
            assertEquals("school.example", url.host)
            assertEquals("/wp/", url.encodedPath)
            assertEquals("/cfs/v1/profile/avatar", url.queryParameter("rest_route"))
            assertTrue(auth.startsWith("Basic "))
            assertEquals("""{"image_base64":"AQID"}""", body)
            CfsResult.Ok(CfsHttpResponse(200, """{"updated":true}"""))
        })
        assertEquals(CfsResult.Ok(true), client.sync("AQID"))
    }

    @Test fun rejectsOversizedOrMalformedImagesBeforeNetwork() = runBlocking {
        val client = CfsProfileAvatarClient(site, CfsTransport { _, _, _ -> error("Unexpected network call") })
        for (invalid in listOf("", "data:image/jpeg;base64,AQID", "A".repeat(180_000))) {
            assertEquals(CfsResult.Error(CfsError.INVALID_DRAFT), client.sync(invalid))
        }
    }

    @Test fun distinguishesOldPluginAndRejectsNonJsonSuccess() = runBlocking {
        val old = CfsProfileAvatarClient(site, CfsTransport { _, _, _ -> CfsResult.Ok(CfsHttpResponse(404, "")) })
        assertEquals(CfsResult.Error(CfsError.NOT_FOUND, 404), old.sync("AQID"))
        val failure = CfsProfileAvatarClient(site, CfsTransport { _, _, _ -> CfsResult.Ok(CfsHttpResponse(200, "<html>")) })
        assertEquals(CfsResult.Error(CfsError.INVALID_RESPONSE), failure.sync("AQID"))
    }
}
