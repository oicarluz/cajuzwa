package com.wa.beastclient.domain.google

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SocialDriveContractTest {
    private val id = "11111111-1111-4111-8111-111111111111"
    private fun permission(type:String="user",role:String="owner",id:String="one") =
        JSONObject().put("id",id).put("type",type).put("role",role)
    private fun folder() = JSONObject().put("id","folder_123").put("name","Social")
        .put("mimeType",SocialDriveContract.FOLDER).put("trashed",false).put("ownedByMe",true)
        .put("appProperties",SocialDriveContract.marker(id,"circle"))
        .put("capabilities",JSONObject().put("canShare",true).put("canAddChildren",true))
    private fun asset() = JSONObject().put("id","asset_1").put("name","Foto.jpg")
        .put("mimeType","image/jpeg").put("trashed",false).put("ownedByMe",true)
        .put("parents",JSONArray(listOf("folder_123"))).put("size","100")
        .put("appProperties",SocialDriveContract.marker(id,"asset"))

    @Test fun scopeAndIdentifiers() {
        assertEquals("https://www.googleapis.com/auth/drive.file",SocialDriveContract.SCOPE)
        assertTrue(SocialDriveContract.isCircleId(id))
        assertFalse(SocialDriveContract.isCircleId("folder_123"))
        assertFalse(SocialDriveContract.isId("x' or 'y"))
        assertFalse(SocialDriveContract.validName("../Shared"))
        assertTrue(SocialDriveContract.validName("Viagens e amigos"))
        assertTrue(SocialDriveContract.validMime("application/pdf"))
        assertTrue(SocialDriveContract.validMime("image/jpeg"))
        assertFalse(SocialDriveContract.validMime(SocialDriveContract.SHORTCUT))
        assertFalse(SocialDriveContract.validMime("image/jpeg\nfoo"))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad","abc".toByteArray().let(SocialDriveContract::checksum))
    }
    @Test fun rootRequiresPrivateCompleteAclAndExactMarker() {
        val owner=permission()
        assertNotNull(SocialDriveContract.parseCircle(folder(),listOf(owner)))
        for(type in listOf("anyone","domain","group"))
            assertNull(SocialDriveContract.parseCircle(folder(),listOf(owner,permission(type,"reader","two"))))
        assertNull(SocialDriveContract.parseCircle(folder(),emptyList()))
        assertNull(SocialDriveContract.parseCircle(folder(),listOf(owner,permission(role="writer",id="two"))))
        assertNull(SocialDriveContract.parseCircle(folder(),listOf(permission(role="reader"))))
        assertNull(SocialDriveContract.parseCircle(folder().put("trashed",true),listOf(owner)))
        assertNull(SocialDriveContract.parseCircle(folder().put("appProperties",JSONObject()),listOf(owner)))
        assertNull(SocialDriveContract.parseCircle(folder(),listOf(owner,permission(role="reader",id="two"))))
        assertNull(SocialDriveContract.parseCircle(folder().put("ownedByMe",false),listOf(owner)))
    }
    @Test fun filesStayInsideCircleAndItsPrivateAudience() {
        val owner=permission()
        val guest=permission(role="reader",id="two")
        val audience=setOf("one")
        val circle=requireNotNull(SocialDriveContract.parseCircle(folder(),listOf(owner)))
        assertEquals("Foto.jpg",SocialDriveContract.parseAsset(asset(),circle,listOf(owner),audience)?.name)
        assertNull(SocialDriveContract.parseAsset(asset(),circle,listOf(owner,guest),audience))
        assertNull(SocialDriveContract.parseAsset(asset().put("ownedByMe",false),circle,listOf(owner),audience))
        assertNull(SocialDriveContract.parseAsset(asset().put("mimeType",SocialDriveContract.SHORTCUT),circle,listOf(owner),audience))
        assertNull(SocialDriveContract.parseAsset(asset().put("parents",JSONArray(listOf("other"))),circle,listOf(owner),audience))
        assertNull(SocialDriveContract.parseAsset(asset().put("appProperties",SocialDriveContract.marker("22222222-2222-4222-8222-222222222222","asset")),circle,listOf(owner),audience))
        assertNull(SocialDriveContract.parseAsset(asset(),circle,listOf(owner,permission("anyone","reader","public")),audience))
        assertNull(SocialDriveContract.parseAsset(asset(),circle,listOf(owner,permission(role="reader",id="uninvited")),audience))
    }
}
