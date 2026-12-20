package com.wa.beastclient.ui.screens

import com.wa.beastclient.domain.google.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelPhotoSearchTest {
    private fun result(id: Long, license: String, url: String = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Photo.jpg/640px-Photo.jpg",
                       artist: String = "Photographer", restriction: String = ""): JSONObject {
        val metadata = JSONObject()
        fun meta(key: String, value: String) { metadata.put(key, JSONObject().put("value", value)) }
        meta("LicenseShortName", license); meta("Artist", artist); meta("Restrictions", restriction)
        meta("LicenseUrl", "https://creativecommons.org/licenses/by-sa/4.0/")
        return JSONObject().put("pageid", id).put("ns", 6).put("title", "File:Photo.jpg").put("index", id)
            .put("imageinfo", JSONArray().put(JSONObject().put("mime", "image/jpeg").put("mediatype", "BITMAP")
                .put("thumburl", url).put("extmetadata", metadata)))
    }
    @Test fun searchAllowsReusablePhotosAndRejectsUntrustedOrRestrictedResults() {
        val pages = JSONArray().put(result(1, "CC BY-SA 4.0"))
            .put(result(2, "All rights reserved"))
            .put(result(3, "CC0", "https://evil.example/photo.jpg"))
            .put(result(4, "CC BY-SA 4.0", artist = ""))
            .put(result(5, "CC0", restriction = "restricted"))
            .put(result(6, "Public domain"))
        val candidates = TravelPhotoSearch.parse(JSONObject().put("query", JSONObject().put("pages", pages)))
        assertEquals(listOf(1L, 6L), candidates.map { it.pageId })
        val credit = requireNotNull(travelPhotoCredit(candidates.first().attachmentName(12345)))
        assertEquals(12345L, credit.timestamp)
        assertEquals("Photographer", credit.artist)
        assertEquals("https://commons.wikimedia.org/?curid=1", credit.source)
        assertEquals("https://creativecommons.org/licenses/by-sa/4.0/", credit.licenseUrl)
    }

    @Test fun latestWebChoiceWinsEvenBeforeRemoteImageIsDownloaded() {
        val tripId = "10000000-0000-4000-8000-000000000001"
        val activity = "10000000-0000-4000-8000-000000000002"
        val bytes = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 0, 1, 2, 3, 4, 5, 6, 7, 8)
        fun row(name: String, offline: Boolean) = TravelMediaRecord(
            TravelMediaInfo.fromLocal(tripId, "activity", activity, name, bytes), false, offline)
        val old = row("Old.jpg", true)
        val first = row("Commons 1000:10 | CC0 | Artist", true)
        val latest = row("Commons 2000:11 | CC0 | Artist", false)
        assertEquals(latest, selectedActivityPhotos(listOf(latest, old, first))[activity])
        assertEquals(old, selectedActivityPhotos(listOf(old))[activity])
        val manual = row(manualTravelPhotoName(3000), false)
        assertEquals(3000L, travelPhotoSelectionTime(manual.info.name))
        assertEquals(manual, selectedActivityPhotos(listOf(first, latest, manual))[activity])
        assertNull(travelPhotoCredit(manual.info.name))
    }
}
