package com.wa.beastclient.domain.google

import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Separate normal-Drive namespace. Never pass a token from drive.appdata. */
internal object SocialDriveContract {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val FOLDER = "application/vnd.google-apps.folder"
    const val MAX_UPLOAD = 32 * 1024 * 1024
    const val SHORTCUT = "application/vnd.google-apps.shortcut"
    const val SCHEMA = "carluzSocialSchema"
    const val CIRCLE = "carluzSocialCircle"
    const val KIND = "carluzSocialKind"
    val idPattern = Regex("^[A-Za-z0-9_-]{1,256}$")
    fun isId(value: String) = idPattern.matches(value)
    fun isCircleId(value: String) = runCatching {
        val uuid = UUID.fromString(value)
        uuid.version() == 4 && uuid.toString() == value
    }.getOrDefault(false)
    fun validName(value: String) = value.isNotBlank() && value.length <= 120 &&
        value.none { it.isISOControl() || it == '/' || it == '\\' }
    fun marker(circle: String, kind: String): JSONObject {
        require(isCircleId(circle) && kind in setOf("circle","asset"))
        return JSONObject().put(SCHEMA,"1").put(CIRCLE,circle).put(KIND,kind)
    }
    fun validMime(value: String) = value.length in 3..127 && Regex("^[A-Za-z0-9][A-Za-z0-9_.+-]*/[A-Za-z0-9][A-Za-z0-9_.+-]*$").matches(value) &&
        !value.startsWith("application/vnd.google-apps.")
    fun checksum(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    fun ownsMarker(file: JSONObject, circle: String, kind: String): Boolean {
        val props = file.optJSONObject("appProperties") ?: return false
        return isCircleId(circle) && props.optString(SCHEMA) == "1" &&
            props.optString(CIRCLE) == circle && props.optString(KIND) == kind
    }
    fun privatePermissions(permissions: List<JSONObject>): Boolean {
        // Missing/partial ACL is not proof of privacy. Ignore deleted permissions only.
        val active = permissions.filterNot { it.optBoolean("deleted") }
        return active.size == 1 && active.single().let { it.optString("type") == "user" &&
            it.optString("role") == "owner" && isId(it.optString("id")) }
    }
    fun parseCircle(file: JSONObject, permissions: List<JSONObject>): SocialCircle? {
        val id = file.optString("id")
        val name = file.optString("name")
        val circle = file.optJSONObject("appProperties")?.optString(CIRCLE).orEmpty()
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            file.optString("mimeType") != FOLDER || !ownsMarker(file,circle,"circle") ||
            !privatePermissions(permissions) || !file.optBoolean("ownedByMe")) return null
        // No write actions from cached ACL. A fresh capabilities check is required.
        val caps = file.optJSONObject("capabilities")
        return SocialCircle(id,circle,name,caps?.optBoolean("canAddChildren") == true,true)
    }
    fun parseAsset(file: JSONObject, circle: SocialCircle, permissions: List<JSONObject>, audience: Set<String>): SocialAsset? {
        val id = file.optString("id")
        val name = file.optString("name")
        val mime = file.optString("mimeType")
        val parents = file.optJSONArray("parents")
        if (!isId(id) || !validName(name) || file.optBoolean("trashed",true) ||
            !validMime(mime) ||
            parents?.length() != 1 || parents?.optString(0) != circle.fileId ||
            !ownsMarker(file,circle.circleId,"asset") || !privatePermissions(permissions) || !file.optBoolean("ownedByMe") ||
            !audience.containsAll(permissions.filterNot { it.optBoolean("deleted") }.map { it.optString("id") })) return null
        return SocialAsset(id,name,mime,file.optString("size").toLongOrNull()?.takeIf { it >= 0 })
    }
}

internal data class SocialCircle(val fileId: String, val circleId: String, val name: String,
                                 val canAdd: Boolean, val owned: Boolean)
internal data class SocialAsset(val fileId: String, val name: String, val mimeType: String, val size: Long?)
