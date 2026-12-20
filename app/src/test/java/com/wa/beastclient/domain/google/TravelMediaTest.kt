package com.wa.beastclient.domain.google

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravelMediaTest {
    private val trip="00000000-0000-4000-8000-000000000010"
    private val stop="00000000-0000-4000-8000-000000000901"
    private val jpg=byteArrayOf(-1,-40,-1,0,0,1,2,3,4,5,6,7,8,9)
    @Test fun validatesPrivateMetadataAndBytes() {
        val generated=TravelMediaInfo.fromLocal(trip,"stop",stop,"../cidade.jpg",jpg).copy(fileId="drive_file123")
        val meta=generated.meta().put("spaces",JSONArray(listOf("appDataFolder")))
        val read=TravelMediaInfo.parse(meta,trip,true)
        assertEquals(generated,read)
        assertEquals("image/jpeg",read.mime)
        assertArrayEquals(jpg,read.check(jpg))
        assertThrows(DriveIntegrityException::class.java){read.check(jpg.copyOf().also { it[4]=12 })}
        assertThrows(DriveIntegrityException::class.java){
            TravelMediaInfo.parse(meta.put("spaces",JSONArray(listOf("drive"))),trip,true)
        }
    }
    @Test fun rejectsUnsupportedImagesAndMalformedTargets() {
        assertNull(travelMediaMime("<svg onload=bad()>".encodeToByteArray()))
        assertEquals("application/pdf",travelMediaMime("%PDF-1.4\nFOO\n".encodeToByteArray()))
        assertFalse(validTravelMediaTarget("activity","origin"))
        assertTrue(validTravelMediaTarget("activity",stop))
        assertThrows(DriveIntegrityException::class.java){TravelMediaInfo.fromLocal(trip,"stop",stop,"foo.jpg","<html>hello world</html>".encodeToByteArray())}
    }
}
