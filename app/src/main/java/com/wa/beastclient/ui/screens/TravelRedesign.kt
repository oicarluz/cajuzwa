package com.wa.beastclient.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.domain.google.*
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PickedTravelPhoto(val name: String, val bytes: ByteArray, val preview: ImageBitmap)

internal fun readPickedTravelPhoto(resolver: ContentResolver, uri: Uri): PickedTravelPhoto {
    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "image"
    val out = ByteArrayOutputStream()
    var oversized = false
    resolver.openInputStream(uri)?.use { stream ->
        val buffer = ByteArray(8192)
        while (true) {
            val size = stream.read(buffer)
            if (size < 0) break
            if (out.size() + size > TRAVEL_MEDIA_MAX) { oversized = true; break }
            out.write(buffer, 0, size)
        }
    } ?: throw DriveIntegrityException()
    // Preserve the existing encrypted media limit; resize large gallery photos rather than reject them.
    if (oversized && android.os.Build.VERSION.SDK_INT >= 28) {
        val source = android.graphics.ImageDecoder.createSource(resolver, uri)
        val bitmap = android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val scale = minOf(1.0, 1600.0 / maxOf(width, height))
            decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val jpeg = ByteArrayOutputStream()
        try {
            require(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, jpeg))
        } finally { bitmap.recycle() }
        val bytes = jpeg.toByteArray()
        require(bytes.size <= TRAVEL_MEDIA_MAX && travelMediaMime(bytes)?.startsWith("image/") == true)
        return PickedTravelPhoto(name.substringBeforeLast('.') + ".jpg", bytes, requireNotNull(decodeTravelMediaImage(bytes)))
    }
    require(!oversized)
    val bytes = out.toByteArray()
    require(travelMediaMime(bytes)?.startsWith("image/") == true)
    return PickedTravelPhoto(name, bytes, requireNotNull(decodeTravelMediaImage(bytes)))
}

internal suspend fun cachePickedTravelPhoto(repo: TravelMediaRepository, tripId: String, kind: String, target: String, photo: PickedTravelPhoto): String {
    val hash = java.security.MessageDigest.getInstance("SHA-256").digest(photo.bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun match(row: TravelMediaRecord) = row.info.targetKind == kind && row.info.targetId == target && row.info.sha256 == hash && row.offline
    repo.list(tripId).firstOrNull(::match)?.let { return it.info.attachmentId }
    repo.add(tripId, kind, target, photo.name, photo.bytes)
    return repo.list(tripId).first(::match).info.attachmentId
}

@Composable
internal fun rememberTravelPhoto(repo: TravelMediaRepository, tripId: String, attachmentId: String?, revision: Int): ImageBitmap? {
    var picture by remember(repo, tripId, attachmentId) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(repo, tripId, attachmentId, revision) {
        picture = if (attachmentId == null) null else try {
            withContext(Dispatchers.IO) {
                val record = repo.list(tripId).singleOrNull {
                    it.info.attachmentId == attachmentId && it.offline && it.info.mime.startsWith("image/")
                }
                record?.let { decodeTravelMediaImage(repo.content(it, null, pin = false)) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
    return picture
}

internal fun travelDateLabel(date: String): String = runCatching {
    LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
}.getOrDefault(date)

internal fun travelPeriodLabel(start: String, end: String): String =
    listOf(start, end).filter { it.isNotBlank() }.distinct().joinToString(" – ", transform = ::travelDateLabel)

@Composable
internal fun TravelHero(title: String, route: String, period: String, image: ImageBitmap?, modifier: Modifier = Modifier, compact: Boolean = false, onCover: (() -> Unit)? = null) {
    val theme = MaterialTheme.colorScheme
    Box(modifier.fillMaxWidth().height(if (compact) 146.dp else 216.dp).clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(theme.primaryContainer, theme.surfaceContainerHigh)))) {
        if (image != null) {
            Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .86f)))))
        } else if (onCover == null) {
            Icon(Icons.Rounded.Place, null, Modifier.align(Alignment.TopEnd).padding(18.dp).size(40.dp),
                tint = theme.onPrimaryContainer.copy(alpha = .48f))
        }
        val color = if (image != null) Color.White else theme.onPrimaryContainer
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold, color = color)
            if (period.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp), tint = color)
                Text(period, color = color, style = MaterialTheme.typography.bodyMedium)
            }
            Text(route, color = color, style = MaterialTheme.typography.bodyMedium)
        }
        if (onCover != null) {
            Surface(onClick = onCover, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                shape = RoundedCornerShape(24.dp), color = theme.surface.copy(alpha = .92f)) {
                Row(Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.CameraAlt, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.carluz_travel_cover_label), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun TravelDateButton(value: String, label: Int, enabled: Boolean, onDate: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedButton(modifier = modifier.heightIn(min = 48.dp), enabled = enabled, onClick = {
        val date = runCatching { LocalDate.parse(value) }.getOrElse { LocalDate.now() }
        DatePickerDialog(context, { _, year, month, day -> onDate(LocalDate.of(year, month + 1, day).toString()) },
            date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) {
        Icon(Icons.Rounded.DateRange, null, Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(value.takeIf(String::isNotBlank)?.let(::travelDateLabel) ?: stringResource(label))
    }
}

@Composable
internal fun TravelTimeButton(value: String, label: Int, enabled: Boolean, onTime: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedButton(modifier = modifier.heightIn(min = 48.dp), enabled = enabled, onClick = {
        val time = runCatching { LocalTime.parse(value) }.getOrElse { LocalTime.now() }
        TimePickerDialog(context, { _, hour, minute -> onTime(String.format(Locale.ROOT, "%02d:%02d", hour, minute)) },
            time.hour, time.minute, true).show()
    }) { Text(value.ifBlank { stringResource(label) }) }
}

internal data class TravelLegDraft(
    val company: String = "", val details: String = "",
    val departDate: String = "", val departTime: String = "", val departOffset: String = "-03:00",
    val arriveDate: String = "", val arriveTime: String = "", val arriveOffset: String = "-03:00",
) {
    val hasTime get() = listOf(departDate, departTime, arriveDate, arriveTime).any(String::isNotBlank)
    fun timing(key: DriveLegKey) = DriveLegTiming(key.from, key.to, "${departDate}T$departTime", departOffset,
        "${arriveDate}T$arriveTime", arriveOffset)
}

@Composable
internal fun TravelLegFields(draft: TravelLegDraft, enabled: Boolean, onChange: (TravelLegDraft) -> Unit) {
    OutlinedTextField(draft.company, { onChange(draft.copy(company = it.take(160))) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.carluz_travel_company)) }, enabled = enabled, singleLine = true, shape = RoundedCornerShape(16.dp))
    OutlinedTextField(draft.details, { onChange(draft.copy(details = it.take(600))) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.carluz_travel_leg_info)) }, enabled = enabled, shape = RoundedCornerShape(16.dp))
    Text(stringResource(R.string.carluz_travel_timing_depart), style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TravelDateButton(draft.departDate, R.string.carluz_travel_timing_date, enabled, { onChange(draft.copy(departDate = it)) }, Modifier.weight(1f))
        TravelTimeButton(draft.departTime, R.string.carluz_travel_timing_time, enabled, { onChange(draft.copy(departTime = it)) }, Modifier.weight(1f))
    }
    OutlinedTextField(draft.departOffset, { onChange(draft.copy(departOffset = it.take(6))) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.carluz_travel_timing_offset)) }, enabled = enabled)
    Text(stringResource(R.string.carluz_travel_timing_arrive), style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TravelDateButton(draft.arriveDate, R.string.carluz_travel_timing_date, enabled, { onChange(draft.copy(arriveDate = it)) }, Modifier.weight(1f))
        TravelTimeButton(draft.arriveTime, R.string.carluz_travel_timing_time, enabled, { onChange(draft.copy(arriveTime = it)) }, Modifier.weight(1f))
    }
    OutlinedTextField(draft.arriveOffset, { onChange(draft.copy(arriveOffset = it.take(6))) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(R.string.carluz_travel_timing_offset)) }, enabled = enabled)
}

@Composable
internal fun TravelRouteNode(label: Int, value: String, active: Boolean, onChange: (String) -> Unit, onRemove: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        OutlinedTextField(value, { onChange(it.take(DRIVE_TRIP_FIELD_LIMIT)) }, Modifier.weight(1f),
            label = { Text(stringResource(label)) }, singleLine = true, enabled = active, shape = RoundedCornerShape(16.dp))
        if (onRemove != null) IconButton(onClick = onRemove, enabled = active) {
            Icon(Icons.Rounded.Close, stringResource(R.string.carluz_travel_stop_remove))
        }
    }
}

internal data class TravelTimelineRow(
    val id: String, val day: String, val city: String, val time: String, val title: String,
    val subtitle: String, val type: String, val past: Boolean, val instant: java.time.Instant?,
    val agenda: DriveAgendaItem? = null, val photoId: String? = null, val leg: DriveRouteLeg? = null,
)

internal fun travelTimelineRows(
    trip: DriveTrip, route: List<DriveRouteLeg>, timings: List<DriveLegTiming>,
    agenda: List<DriveAgendaItem>, companies: Map<DriveLegKey, Pair<String, String>>,
    prices: Map<String, String>, photos: Map<String, String>, now: java.time.Instant,
): List<TravelTimelineRow> {
    val cities = mapOf("origin" to trip.origin, "destination" to trip.destination) + route.associate { it.key.to to it.to }
    val pastIds = tripAgendaDays(agenda, now).pastByDay.values.flatten().map { it.id }.toSet()
    fun instant(local: String, offset: String) = runCatching {
        (if (local.length == 10) LocalDate.parse(local).atStartOfDay() else java.time.LocalDateTime.parse(local))
            .toInstant(java.time.ZoneOffset.of(offset))
    }.getOrNull()
    val scheduled = route.mapNotNull { leg ->
        val timing = timings.firstOrNull { it.key == leg.key }
        val company = companies[leg.key]
        if (timing == null && company == null) return@mapNotNull null
        val departure = timing?.departureInstant()
        TravelTimelineRow("leg:${leg.key.from}:${leg.key.to}", timing?.departLocal?.take(10).orEmpty(), leg.from,
            timing?.departLocal?.substringAfter('T').orEmpty(), "${leg.from} → ${leg.to}",
            listOf(company?.first.orEmpty(), company?.second.orEmpty(), timing?.arriveLocal?.replace('T', ' ').orEmpty())
                .filter(String::isNotBlank).joinToString(" · "),
            "flight", timing?.arrivalInstant()?.let { !now.isBefore(it) } == true, departure, leg = leg)
    }
    val activities = agenda.map { item ->
        TravelTimelineRow(item.id, item.startLocal.take(10), cities[item.stopId].orEmpty(),
            item.startLocal.substringAfter('T', ""), item.title,
            listOf(item.address, if (item.type == "stay") item.endLocal.replace('T', ' ') else "",
                prices[item.id]?.takeIf(String::isNotBlank)?.let { "R$ $it" }.orEmpty()).filter(String::isNotBlank).joinToString(" · "),
            item.type, item.id in pastIds, instant(item.startLocal, item.startOffset), item, photos[item.id])
    }
    return (scheduled + activities).sortedWith(compareBy({ it.day.ifBlank { "9999" } }, { it.instant ?: java.time.Instant.MAX }, { it.id }))
}

@Composable
internal fun TravelTimeline(
    rows: List<TravelTimelineRow>, start: String, end: String, now: java.time.Instant,
    photo: @Composable (String?) -> ImageBitmap?, onRow: (TravelTimelineRow) -> Unit,
    canRemove: (TravelTimelineRow) -> Boolean = { false }, onRemove: (TravelTimelineRow) -> Unit = {},
) {
    var chosenDay by remember(start, end) { mutableStateOf<String?>(null) }
    var showPast by remember { mutableStateOf(false) }
    val days = remember(rows, start, end) {
        val saved = rows.map { it.day }.filter(String::isNotBlank)
        val period = runCatching {
            val a = LocalDate.parse(start); val b = LocalDate.parse(end)
            val count = java.time.temporal.ChronoUnit.DAYS.between(a, b).coerceIn(0, 366).toInt()
            (0..count).map { a.plusDays(it.toLong()).toString() }
        }.getOrDefault(emptyList())
        (saved + period).distinct().sorted()
    }
    val next = rows.filter { !it.past && it.instant?.isAfter(now) == true }.minByOrNull { it.instant!! }?.id
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        days.forEach { day ->
            FilterChip(selected = chosenDay == day, onClick = { chosenDay = if (chosenDay == day) null else day },
                label = {
                    Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.takeLast(2), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(runCatching { LocalDate.parse(day).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())) }.getOrDefault(""),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }, shape = RoundedCornerShape(16.dp))
        }
    }
    val visible = rows.filter { chosenDay == null || it.day == chosenDay }
    val upcoming = visible.filterNot { it.past }
    val past = visible.filter { it.past }
    if (upcoming.isEmpty()) Text(stringResource(R.string.carluz_travel_summary_no_appointment),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    TravelTimelineGroups(upcoming, next, photo, onRow, canRemove, onRemove)
    if (past.isNotEmpty()) {
        Surface(onClick = { showPast = !showPast }, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.carluz_trip_agenda_past) + " · ${past.size}", Modifier.weight(1f))
                Icon(if (showPast) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
            }
        }
        if (showPast) TravelTimelineGroups(past, null, photo, onRow, canRemove, onRemove)
    }
}

@Composable
private fun TravelTimelineGroups(rows: List<TravelTimelineRow>, next: String?, photo: @Composable (String?) -> ImageBitmap?,
    onRow: (TravelTimelineRow) -> Unit, canRemove: (TravelTimelineRow) -> Boolean, onRemove: (TravelTimelineRow) -> Unit) {
    rows.forEachIndexed { index, row -> key(row.id) {
        val previous = rows.getOrNull(index - 1)
        if (previous == null || previous.day != row.day || previous.city != row.city) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Place, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                val date = row.day.takeIf(String::isNotBlank)?.let(::travelDateLabel) ?: stringResource(R.string.carluz_trip_agenda_no_date)
                Text(listOf(row.city.ifBlank { stringResource(R.string.carluz_trip_agenda_missing_stop) }, date).joinToString(" · "),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(18.dp).heightIn(min = 70.dp), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.width(2.dp).height(70.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Box(Modifier.padding(top = 22.dp).size(10.dp).clip(CircleShape)
                    .background(if (row.id == next) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
            }
            Surface(onClick = { onRow(row) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
                color = if (row.id == next) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bitmap = photo(row.photoId)
                    if (bitmap != null) Image(bitmap, null, Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    else Icon(when (row.type) { "stay" -> Icons.Rounded.Hotel; "flight", "flightCheckIn" -> Icons.Rounded.Flight; else -> Icons.Rounded.Place },
                        null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        if (row.id == next) Text(stringResource(R.string.carluz_trip_agenda_next),
                            color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelMedium)
                        Text(listOf(row.time, row.title).filter(String::isNotBlank).joinToString(" · "),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (row.subtitle.isNotBlank()) Text(row.subtitle, style = MaterialTheme.typography.bodySmall)
                    }
                    if (canRemove(row)) IconButton(onClick = { onRemove(row) }) {
                        Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.carluz_trip_agenda_delete),
                            tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TravelActivitySheet(
    original: DriveAgendaItem?, cities: List<Pair<String, String>>, initialDate: String, initialPrice: String,
    saving: Boolean, error: Boolean, onDismiss: () -> Unit,
    onSave: (DriveAgendaItem, String, PickedTravelPhoto?) -> Unit,
    onFlight: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = remember(original?.id) { original?.id ?: DriveAgendaItem.newId() }
    var type by remember(id) { mutableStateOf(original?.type ?: "activity") }
    var city by remember(id) { mutableStateOf(original?.stopId ?: cities.lastOrNull()?.first.orEmpty()) }
    var title by remember(id) { mutableStateOf(original?.title.orEmpty()) }
    var address by remember(id) { mutableStateOf(original?.address.orEmpty()) }
    var link by remember(id) { mutableStateOf(original?.link.orEmpty()) }
    var startDate by remember(id) { mutableStateOf(original?.startLocal?.take(10) ?: initialDate) }
    var startTime by remember(id) { mutableStateOf(original?.startLocal?.substringAfter('T', "").orEmpty()) }
    var endDate by remember(id) { mutableStateOf(original?.endLocal?.take(10).orEmpty()) }
    var endTime by remember(id) { mutableStateOf(original?.endLocal?.substringAfter('T', "").orEmpty()) }
    var startOffset by remember(id) { mutableStateOf(original?.startOffset?.ifBlank { "-03:00" } ?: "-03:00") }
    var endOffset by remember(id) { mutableStateOf(original?.endOffset?.ifBlank { "-03:00" } ?: "-03:00") }
    var price by remember(id) { mutableStateOf(initialPrice) }
    var done by remember(id) { mutableStateOf(original?.done ?: false) }
    var more by remember(id) { mutableStateOf(false) }
    var menu by remember(id) { mutableStateOf(false) }
    var photo by remember(id) { mutableStateOf<PickedTravelPhoto?>(null) }
    var loading by remember(id) { mutableStateOf(false) }
    var mediaError by remember(id) { mutableStateOf(false) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !saving) {
            loading = true
            scope.launch {
                try { photo = withContext(Dispatchers.IO) { readPickedTravelPhoto(context.contentResolver, uri) }; mediaError = false }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { mediaError = true }
                finally { loading = false }
            }
        }
    }
    val item = DriveAgendaItem(id, city, type, trimDriveTripField(title), trimDriveTripField(address), trimDriveTripField(link),
        startDate + if (startDate.isNotBlank() && startTime.isNotBlank()) "T$startTime" else "", if (startDate.isBlank()) "" else startOffset,
        endDate + if (endDate.isNotBlank() && endTime.isNotBlank()) "T$endTime" else "", if (endDate.isBlank()) "" else endOffset, done)
    val cents = travelPriceMinor(price)
    val valid = validDriveAgendaItem(item) && (original != null || startDate.isNotBlank()) &&
        (type != "stay" || price.isBlank() || cents != null)
    ModalBottomSheet(onDismissRequest = { if (!saving && !loading) onDismiss() }) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (original == null) R.string.carluz_trip_agenda_add else R.string.carluz_trip_agenda_edit),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(enabled = valid && !saving && !loading, onClick = { onSave(item, price, photo) }) {
                    Text(stringResource(R.string.carluz_travel_save))
                }
            }
            if (original == null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(type == "activity", { type = "activity" }, { Text(stringResource(R.string.carluz_trip_agenda_activity)) }, enabled = !saving)
                FilterChip(type == "stay", { type = "stay" }, { Text(stringResource(R.string.carluz_trip_agenda_stay)) }, enabled = !saving)
                if (onFlight != null) FilterChip(false, onFlight, { Text(stringResource(R.string.carluz_trip_agenda_flight)) },
                    enabled = !saving && !loading)
            }
            OutlinedTextField(title, { title = it.take(DRIVE_TRIP_FIELD_LIMIT) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.carluz_trip_agenda_name)) }, enabled = !saving, singleLine = true, shape = RoundedCornerShape(16.dp))
            Box {
                OutlinedButton(onClick = { menu = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Place, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(cities.firstOrNull { it.first == city }?.second ?: stringResource(R.string.carluz_trip_agenda_missing_stop), Modifier.weight(1f))
                    Icon(Icons.Rounded.KeyboardArrowDown, null)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    cities.forEach { (key, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { city = key; menu = false }) }
                }
            }
            if (type == "stay") Text(stringResource(R.string.carluz_trip_agenda_check_in), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TravelDateButton(startDate, R.string.carluz_travel_timing_date, !saving, { startDate = it }, Modifier.weight(1f))
                TravelTimeButton(startTime, R.string.carluz_travel_timing_time, !saving, { startTime = it }, Modifier.weight(1f))
            }
            if (type == "stay") {
                Text(stringResource(R.string.carluz_trip_agenda_check_out), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TravelDateButton(endDate, R.string.carluz_travel_timing_date, !saving, { endDate = it }, Modifier.weight(1f))
                    TravelTimeButton(endTime, R.string.carluz_travel_timing_time, !saving, { endTime = it }, Modifier.weight(1f))
                }
                OutlinedTextField(price, { price = it.take(18) }, Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text(stringResource(R.string.carluz_travel_hotel_price)) }, singleLine = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { more = !more }, label = { Text(stringResource(R.string.carluz_trip_agenda_link)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, null, Modifier.size(18.dp)) })
                AssistChip(onClick = { if (!saving && !loading) picker.launch("image/*") }, label = { Text(stringResource(R.string.carluz_travel_media)) },
                    leadingIcon = { Icon(Icons.Rounded.Image, null, Modifier.size(18.dp)) })
            }
            photo?.let { Image(it.preview, null, Modifier.fillMaxWidth().height(94.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop) }
            if (more) {
                OutlinedTextField(link, { link = it.take(2048) }, Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text(stringResource(R.string.carluz_trip_agenda_link)) }, singleLine = true)
                OutlinedTextField(address, { address = it.take(300) }, Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text(stringResource(R.string.carluz_trip_agenda_address)) })
                OutlinedTextField(startOffset, { startOffset = it.take(6) }, Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text(stringResource(R.string.carluz_travel_timing_offset)) }, singleLine = true)
                if (type != "stay") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TravelDateButton(endDate, R.string.carluz_trip_agenda_end, !saving, { endDate = it }, Modifier.weight(1f))
                    TravelTimeButton(endTime, R.string.carluz_travel_timing_time, !saving, { endTime = it }, Modifier.weight(1f))
                }
                if (endDate.isNotBlank()) OutlinedTextField(endOffset, { endOffset = it.take(6) }, Modifier.fillMaxWidth(), enabled = !saving,
                    label = { Text(stringResource(R.string.carluz_travel_timing_offset)) }, singleLine = true)
            }
            if (original != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, { done = it }, enabled = !saving); Text(stringResource(R.string.carluz_trip_agenda_done))
            }
            if (saving || loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error || mediaError) Text(stringResource(if (mediaError) R.string.carluz_travel_media_bad_file else R.string.carluz_travel_save_error), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(24.dp))
        }
    }
}

internal fun travelPriceMinor(text: String): Long? = runCatching {
    require(text.trim().matches(Regex("[0-9]{1,10}([,.][0-9]{1,2})?")))
    text.trim().replace(',', '.').toBigDecimal().movePointRight(2).longValueExact().also { require(it in 0..TRIP_HOTEL_PRICE_CAP) }
}.getOrNull()
