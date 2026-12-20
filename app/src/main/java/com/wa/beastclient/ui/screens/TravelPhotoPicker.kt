package com.wa.beastclient.ui.screens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.TRAVEL_MEDIA_MAX
import com.wa.beastclient.domain.google.cleanTravelMediaName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

private const val MAX_IMPORT_BYTES = 32 * 1024 * 1024

internal fun manualTravelPhotoName(now: Long = System.currentTimeMillis()) =
    cleanTravelMediaName("Photo $now | photo.jpg")

internal fun travelPhotoSelectionTime(name: String): Long =
    travelPhotoCredit(name)?.timestamp ?: Regex("^Photo ([0-9]{1,19}) [|] photo[.]jpg$")
        .matchEntire(name)?.groupValues?.get(1)?.toLongOrNull() ?: 0L

/** Read only the chosen URI, scale down phone-camera images and strip source metadata before Drive sync. */
private fun importTravelPhoto(resolver: ContentResolver, uri: Uri): PickedTravelPhoto {
    val original = requireNotNull(resolver.openInputStream(uri)).use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            require(output.size().toLong() + count <= MAX_IMPORT_BYTES)
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(original, 0, original.size, options)
    val dimension = maxOf(options.outWidth, options.outHeight)
    require(options.outWidth > 0 && options.outHeight > 0 && dimension <= 32768)
    var sample = 1
    while (dimension / sample > 2048) sample *= 2
    options.inSampleSize = sample
    options.inJustDecodeBounds = false
    val decoded = requireNotNull(BitmapFactory.decodeByteArray(original, 0, original.size, options))
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(original)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
        }
    }
    val bitmap = if (matrix.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    val bytes = (90 downTo 45 step 15).firstNotNullOfOrNull { quality ->
        val out = ByteArrayOutputStream()
        if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() <= TRAVEL_MEDIA_MAX) out.toByteArray() else null
    } ?: error("Image exceeds travel media limit")
    return PickedTravelPhoto(manualTravelPhotoName(), bytes, requireNotNull(decodeTravelMediaImage(bytes)))
}

@Composable
internal fun TravelPhotoPickerDialog(onDismiss: () -> Unit, onPick: (PickedTravelPhoto) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val picked by rememberUpdatedState(onPick)
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) dismiss()
        else {
            busy = true
            failed = false
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) { importTravelPhoto(resolver, uri) }
                    picked(result)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { failed = true }
                finally { busy = false }
            }
        }
    }
    fun open() {
        failed = false
        try { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        catch (_: Exception) { failed = true }
    }
    LaunchedEffect(Unit) { open() }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(stringResource(R.string.carluz_photo_pick)) },
        text = {
            if (busy) LinearProgressIndicator()
            else if (failed) Text(stringResource(R.string.carluz_photo_pick_error))
        },
        confirmButton = { TextButton(enabled = !busy, onClick = ::open) { Text(stringResource(R.string.carluz_photo_pick)) } },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}
