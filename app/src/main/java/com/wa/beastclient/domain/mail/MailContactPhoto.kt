package com.wa.beastclient.domain.mail

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import androidx.core.content.ContextCompat
import java.util.Locale

internal fun hasMailContactPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

internal fun mailContactKey(raw: String?): String? {
    val address = raw?.trim() ?: return null
    if (address.length !in 3..254 || address.count { it == '@' } != 1 ||
        address.any { it.isWhitespace() || it.isISOControl() || it in "<>/," }) return null
    val domain = address.substringAfterLast('@').lowercase(Locale.ROOT).takeIf { it.isNotEmpty() } ?: return null
    val local = address.substringBeforeLast('@').takeIf { it.isNotEmpty() } ?: return null
    return (if (domain in setOf("gmail.com", "googlemail.com")) local.lowercase(Locale.ROOT) else local) + "@" + domain
}

internal fun mailContactPhotoUri(value: String?): Uri? {
    val uri = value?.let(Uri::parse) ?: return null
    return uri.takeIf { it.scheme == "content" && it.authority == ContactsContract.AUTHORITY }
}

/** Find by exact mailbox address, not by sender name or domain. No remote requests. */
internal fun findMailContactPhoto(context: Context, address: String?): Uri? {
    if (!hasMailContactPermission(context)) return null
    val key = mailContactKey(address) ?: return null
    val uri = Uri.withAppendedPath(Email.CONTENT_LOOKUP_URI, Uri.encode(key))
    val photos = mutableSetOf<Uri>()
    val contacts = mutableSetOf<Long>()
    try {
        context.contentResolver.query(
            uri, arrayOf(Email.ADDRESS, ContactsContract.RawContacts.CONTACT_ID, ContactsContract.Contacts.PHOTO_THUMBNAIL_URI),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (mailContactKey(cursor.getString(0)) != key) continue
                contacts.add(cursor.getLong(1))
                if (contacts.size > 1) return null
                mailContactPhotoUri(cursor.getString(2))?.let(photos::add)
            }
        }
    } catch (_: SecurityException) { return null }
    catch (_: IllegalArgumentException) { return null }
    return photos.singleOrNull()
}
