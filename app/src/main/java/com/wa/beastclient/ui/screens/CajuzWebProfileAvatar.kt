package com.wa.beastclient.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.domain.cfs.CfsConnectionStore
import com.wa.beastclient.domain.cfs.CfsProfileAvatarClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kept in memory only and discarded when the account, login or privacy state changes. */
@Composable
internal fun rememberCajuzWebAvatar(account: String, generation: Long, allowed: Boolean): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val revision by CfsConnectionStore.revision.collectAsStateWithLifecycle()
    var avatar by remember(account, generation, revision, allowed) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(context, account, generation, revision, allowed) {
        if (!allowed || account.isBlank()) return@LaunchedEffect
        avatar = withContext(Dispatchers.IO) {
            val connection = CfsConnectionStore(context).load(account) ?: return@withContext null
            val bytes = CfsProfileAvatarClient(connection).load() ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return@withContext null
            val options = BitmapFactory.Options().apply {
                inSampleSize = avatarSampleSize(bounds.outWidth, bounds.outHeight)
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
        }
    }
    return avatar
}
