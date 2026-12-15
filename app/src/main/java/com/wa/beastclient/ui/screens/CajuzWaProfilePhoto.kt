package com.wa.beastclient.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.cfs.CFS_AVATAR_LIMIT
import com.wa.bridge.whatsbridge.Whatsbridge
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Resolve the connected account's own picture through the existing avatar bridge. */
internal suspend fun currentWaPhotoBase64(
    context: Context, account: String, ownJid: String, isCurrent: () -> Boolean,
): String? = withContext(Dispatchers.IO) {
    if (account.isBlank() || !ownJid.matches(Regex("[0-9]{1,24}(?::[0-9]{1,5})?@(s\\.whatsapp\\.net|lid)")) ||
        !isCurrent()) return@withContext null
    val rawPath = runCatching { Whatsbridge.fetchFullProfilePicture(ownJid) }.getOrNull()
        ?.takeIf(String::isNotBlank) ?: return@withContext null
    ensureActive()
    if (!isCurrent()) return@withContext null
    runCatching {
        val data = AccountManager.dataDir(context, account)
        val avatarDir = File(data, "media/avatars").canonicalFile
        val image = File(rawPath).canonicalFile
        if (image.parentFile != avatarDir || !image.isFile || image.length() !in 1..(8L * 1024 * 1024)) {
            return@runCatching null
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(image.path, bounds)
        if (bounds.outWidth !in 1..8192 || bounds.outHeight !in 1..8192) return@runCatching null
        val options = BitmapFactory.Options().apply {
            inSampleSize = avatarSampleSize(bounds.outWidth, bounds.outHeight, 256)
        }
        val original = BitmapFactory.decodeFile(image.path, options) ?: return@runCatching null
        val scale = 256f / maxOf(256, original.width, original.height)
        val resized = Bitmap.createScaledBitmap(original, (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1), true)
        try {
            val buffer = ByteArrayOutputStream()
            if (!resized.compress(Bitmap.CompressFormat.JPEG, 86, buffer) || buffer.size() !in 1..CFS_AVATAR_LIMIT) {
                null
            } else Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (resized !== original) resized.recycle()
            original.recycle()
        }
    }.getOrNull()
}
