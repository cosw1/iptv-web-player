package com.cosw1.mastv.tv

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val SPORTS_REMINDERS_KEY = "sports_reminders"
private const val SPORTS_NOTIFICATION_CHANNEL = "sports_events"

private data class ScheduledSportEvent(
    val id: String,
    val channel: StreamItem,
    val title: String,
    val league: String,
    val startUtc: Long,
    val endUtc: Long?,
)

class SportsReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    SPORTS_NOTIFICATION_CHANNEL,
                    "Recordatorios deportivos",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, SPORTS_NOTIFICATION_CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        manager.notify(
            intent.getStringExtra("event_id").orEmpty().hashCode(),
            builder.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(intent.getStringExtra("title") ?: "Evento deportivo")
                .setContentText("Comienza ahora en ${intent.getStringExtra("channel").orEmpty()}")
                .setAutoCancel(true)
                .build(),
        )
    }
}

private fun reminderIntent(
    context: Context,
    id: String,
    title: String,
    channelName: String,
): PendingIntent {
    val intent = Intent(context, SportsReminderReceiver::class.java).apply {
        action = "com.cosw1.mastv.tv.SPORTS_REMINDER"
        data = Uri.parse("mastv-tv://sports-reminder/${Uri.encode(id)}")
        putExtra("event_id", id)
        putExtra("title", title)
        putExtra("channel", channelName)
    }
    return PendingIntent.getBroadcast(
        context,
        id.hashCode(),
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

private fun scheduleReminder(context: Context, event: ScheduledSportEvent) {
    if (event.startUtc <= System.currentTimeMillis()) return
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        event.startUtc,
        reminderIntent(context, event.id, event.title, event.channel.name),
    )
}

private fun cancelReminder(context: Context, event: ScheduledSportEvent) {
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.cancel(reminderIntent(context, event.id, event.title, event.channel.name))
}

private fun queryValue(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name())

private fun decodeProgrammeTitle(raw: String): String {
    if (raw.length < 8 || !raw.matches(Regex("[A-Za-z0-9+/]+=*"))) return raw
    val decoded = runCatching {
        String(Base64.decode(raw, Base64.DEFAULT), StandardCharsets.UTF_8).trim()
    }.getOrNull() ?: return raw
    return decoded.takeIf { it.isNotBlank() && it.none { char -> char.isISOControl() } } ?: raw
}

private fun epgTimestamp(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    value.toLongOrNull()?.let { return if (it < 1_000_000_000_000L) it * 1000 else it }
    val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss")
    return patterns.firstNotNullOfOrNull { pattern ->
        runCatching {
            SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(value)?.time
        }.getOrNull()
    }
}

private fun parseEvents(channel: StreamItem, category: String, response: JSONObject): List<ScheduledSportEvent> {
    val listings = response.optJSONArray("epg_listings") ?: return emptyList()
    return (0 until listings.length()).mapNotNull { index ->
        val item = listings.optJSONObject(index) ?: return@mapNotNull null
        val title = decodeProgrammeTitle(item.optString("title", item.optString("name"))).trim()
        val start = epgTimestamp(item.optString("start_timestamp").takeIf { it != "null" }
            ?: item.optString("start").takeIf { it != "null" }) ?: return@mapNotNull null
        if (title.isBlank()) return@mapNotNull null
        val end = epgTimestamp(item.optString("stop_timestamp").takeIf { it != "null" }
            ?: item.optString("end").takeIf { it != "null" })
        ScheduledSportEvent("${channel.id}:$start:$title", channel, title, category, start, end)
    }
}

private suspend fun fetchChannelEvents(
    dns: String,
    credentials: String,
    channel: StreamItem,
    category: String,
    apiCache: SessionApiCache,
): List<ScheduledSportEvent> {
    val simple = runCatching {
        JSONObject(
            apiCache.fetch(
                "$dns/player_api.php?$credentials&action=get_simple_data_table&stream_id=${queryValue(channel.id)}",
                5000,
            ),
        )
    }.getOrNull()
    val simpleListings = simple?.optJSONArray("epg_listings")
        ?: simple?.optJSONArray("epg_listings_data")
    if (simpleListings != null && simpleListings.length() > 0) {
        return parseEvents(channel, category, JSONObject().put("epg_listings", simpleListings))
    }
    val short = JSONObject(
        apiCache.fetch(
            "$dns/player_api.php?$credentials&action=get_short_epg&stream_id=${queryValue(channel.id)}&limit=20",
            5000,
        ),
    )
    return parseEvents(channel, category, short)
}

private fun dateKey(time: Long): Pair<Int, Int> =
    Calendar.getInstance().apply { timeInMillis = time }.let {
        it.get(Calendar.YEAR) to it.get(Calendar.DAY_OF_YEAR)
    }

@Composable
fun SportsScreen(
    dns: String,
    user: String,
    pass: String,
    apiCache: SessionApiCache,
    reminderPrefs: SharedPreferences,
    onSelectMatch: (StreamItem) -> Unit,
) {
    val context = LocalContext.current
    var events by remember { mutableStateOf<List<ScheduledSportEvent>>(emptyList()) }
    var sportsChannels by remember { mutableStateOf<List<StreamItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableStateOf("HORARIO") }
    var selectedDay by remember { mutableIntStateOf(0) }
    var reminders by remember {
        mutableStateOf(reminderPrefs.getStringSet(SPORTS_REMINDERS_KEY, emptySet()).orEmpty().toSet())
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val days = remember {
        (0..6).map { offset ->
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, offset)
            }
        }
    }

    LaunchedEffect(dns, user, pass) {
        loading = true
        error = null
        events = emptyList()
        sportsChannels = emptyList()
        try {
            val credentials = "username=${queryValue(user)}&password=${queryValue(pass)}"
            val sportsRegex = Regex("deportes|eventos|espn|fox\\s*sports|d\\s*sports|ufc|nba|nfl", RegexOption.IGNORE_CASE)
            val channelsByCategory = withTimeout(5000) {
                val categoriesJson = JSONArray(apiCache.fetch("$dns/player_api.php?$credentials&action=get_live_categories", 5000))
                val categories = (0 until categoriesJson.length()).mapNotNull { index ->
                    val category = categoriesJson.optJSONObject(index) ?: return@mapNotNull null
                    CategoryItem(category.optString("category_id"), category.optString("category_name"))
                }
                val sportsCategories = categories.filter { sportsRegex.containsMatchIn(it.name) }
                val cachedChannels = categories.filterNot { sportsRegex.containsMatchIn(it.name) }.mapNotNull { category ->
                    val url = "$dns/player_api.php?$credentials&action=get_live_streams&category_id=${queryValue(category.id)}"
                    val cached = apiCache.cached(url) ?: return@mapNotNull null
                    val array = JSONArray(cached)
                    val matches = (0 until array.length()).mapNotNull { index ->
                        val item = array.optJSONObject(index) ?: return@mapNotNull null
                        val name = item.optString("name")
                        if (!sportsRegex.containsMatchIn(name)) return@mapNotNull null
                        StreamItem(item.optString("stream_id"), name, item.optString("stream_icon"), categoryId = category.id)
                    }
                    if (matches.isEmpty()) null else category to matches
                }
                coroutineScope {
                    cachedChannels + sportsCategories.map { category ->
                        async {
                            val url = "$dns/player_api.php?$credentials&action=get_live_streams&category_id=${queryValue(category.id)}"
                            val channelJson = JSONArray(apiCache.fetch(url, 5000))
                            category to (0 until channelJson.length()).mapNotNull { index ->
                                val item = channelJson.optJSONObject(index) ?: return@mapNotNull null
                                val name = item.optString("name")
                                if (!sportsRegex.containsMatchIn(name) && !sportsRegex.containsMatchIn(category.name)) {
                                    return@mapNotNull null
                                }
                                StreamItem(
                                    id = item.optString("stream_id"),
                                    name = name,
                                    icon = item.optString("stream_icon"),
                                    categoryId = category.id,
                                )
                            }
                        }
                    }.awaitAll()
                }
            }
            sportsChannels = channelsByCategory.flatMap { it.second }.distinctBy(StreamItem::id).take(30)
            loading = false
            if (sportsChannels.isEmpty()) {
                error = "No se encontraron canales deportivos en los datos de sesión."
                return@LaunchedEffect
            }
            val fetched = withTimeoutOrNull(5000) {
                coroutineScope {
                    channelsByCategory.flatMap { (category, channels) ->
                        channels.chunked(6).flatMap { batch ->
                            batch.map { channel ->
                                async {
                                    runCatching {
                                        fetchChannelEvents(dns, credentials, channel, category.name, apiCache)
                                    }.getOrElse {
                                        emptyList()
                                    }
                                }
                            }.awaitAll()
                        }
                    }
                }
            }.orEmpty()
            val orderedEvents = fetched.flatten().sortedBy(ScheduledSportEvent::startUtc)
            events = orderedEvents
            val savedReminders = reminderPrefs.getStringSet(SPORTS_REMINDERS_KEY, emptySet()).orEmpty()
            orderedEvents.filter { it.id in savedReminders }.forEach { scheduleReminder(context, it) }
        } catch (exception: Exception) {
            error = exception.message ?: "No se pudo cargar la programación deportiva"
        } finally {
            loading = false
        }
    }

    val grouped = remember(events) { events.groupBy(ScheduledSportEvent::league).toSortedMap() }
    var expandedLeagues by remember(events) { mutableStateOf(grouped.keys.toSet()) }
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dayFormat = remember { SimpleDateFormat("EEE", Locale("es")) }
    val dateFormat = remember { SimpleDateFormat("dd/MM", Locale.getDefault()) }
    val now = System.currentTimeMillis()
    val selectedKey = days.getOrNull(selectedDay)?.timeInMillis?.let(::dateKey)
    val visibleEvents = when (selectedTab) {
        "DÍAS" -> events.filter { dateKey(it.startUtc) == selectedKey }
        else -> events
    }

    Column(Modifier.fillMaxSize().background(BgDark).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = OrangeMain)
            Spacer(Modifier.width(8.dp))
            Text("PARTIDOS", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            listOf("HORARIO", "LIGAS", "DÍAS").forEach { tab ->
                Column(
                    Modifier.weight(1f).clickable { selectedTab = tab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tab,
                        color = if (selectedTab == tab) OrangeMain else Color.Gray,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Box(
                        Modifier.fillMaxWidth().height(2.dp)
                            .background(if (selectedTab == tab) OrangeMain else Color.Transparent),
                    )
                }
            }
        }
        if (selectedTab == "DÍAS") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                days.forEachIndexed { index, day ->
                    val label = when (index) {
                        0 -> "Hoy"
                        1 -> "Mañana"
                        else -> dayFormat.format(day.time).replaceFirstChar { it.uppercase() }
                    }
                    Column(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (selectedDay == index) OrangeMain else CardDark)
                            .clickable { selectedDay = index }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(dateFormat.format(day.time), color = Color.White.copy(alpha = 0.8f), fontSize = 10.sp)
                    }
                }
            }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = OrangeMain)
            }
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(error.orEmpty(), color = Color.LightGray)
            }
            events.isEmpty() && sportsChannels.isNotEmpty() -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(sportsChannels, key = StreamItem::id) { channel ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(CardDark).clickable { onSelectMatch(channel) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(channel.name, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.PlayArrow, contentDescription = "Ver canal", tint = OrangeMain)
                    }
                }
            }
            events.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("El servidor no publica horarios EPG para los canales deportivos.", color = Color.Gray)
            }
            selectedTab == "LIGAS" -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                grouped.forEach { (league, leagueEvents) ->
                    item(key = "league-$league") {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF18110C))
                                .clickable {
                                    expandedLeagues = if (league in expandedLeagues) {
                                        expandedLeagues - league
                                    } else {
                                        expandedLeagues + league
                                    }
                                }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(league, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("${leagueEvents.size}", color = OrangeMain, fontWeight = FontWeight.Black)
                            Icon(
                                if (league in expandedLeagues) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = OrangeMain,
                            )
                        }
                    }
                    if (league in expandedLeagues) {
                        items(leagueEvents.sortedBy(ScheduledSportEvent::startUtc), key = ScheduledSportEvent::id) { event ->
                            SportEventRow(
                                event, reminders, now, timeFormat, reminderPrefs, context,
                                requestPermission = { permission -> permissionLauncher.launch(permission) },
                                onRemindersChanged = { reminders = it },
                            ) {
                                onSelectMatch(event.channel)
                            }
                        }
                    }
                }
            }
            visibleEvents.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No hay eventos programados para este día.", color = Color.Gray)
            }
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(visibleEvents, key = ScheduledSportEvent::id) { event ->
                    SportEventRow(
                        event, reminders, now, timeFormat, reminderPrefs, context,
                        requestPermission = { permission -> permissionLauncher.launch(permission) },
                        onRemindersChanged = { reminders = it },
                    ) {
                        onSelectMatch(event.channel)
                    }
                }
            }
        }
    }
}

@Composable
private fun SportEventRow(
    event: ScheduledSportEvent,
    reminders: Set<String>,
    now: Long,
    timeFormat: SimpleDateFormat,
    prefs: SharedPreferences,
    context: Context,
    requestPermission: (String) -> Unit,
    onRemindersChanged: (Set<String>) -> Unit,
    onPlay: () -> Unit,
) {
    val isLive = event.endUtc?.let { event.startUtc <= now && it > now } == true
    val isFinished = event.endUtc?.let { it <= now } == true
    val reminded = event.id in reminders
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .background(CardDark, RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                when {
                    isLive -> "EN VIVO"
                    isFinished -> "FINALIZADO"
                    else -> "PROGRAMADO"
                },
                color = if (isLive) Color(0xFF4ADE80) else if (isFinished) Color.Gray else OrangeMain,
                fontSize = 8.sp,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
            Text(timeFormat.format(Date(event.startUtc)), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (event.channel.icon.isNotBlank()) {
                    AsyncImage(
                        model = event.channel.icon,
                        contentDescription = null,
                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(5.dp)),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    event.title,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("${event.league} · ${event.channel.name}", color = Color.Gray, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(
            onClick = {
                if (reminded) {
                    cancelReminder(context, event)
                    val updated = reminders - event.id
                    prefs.edit().putStringSet(SPORTS_REMINDERS_KEY, updated).apply()
                    onRemindersChanged(updated)
                } else {
                    scheduleReminder(context, event)
                    val updated = reminders + event.id
                    prefs.edit().putStringSet(SPORTS_REMINDERS_KEY, updated).apply()
                    onRemindersChanged(updated)
                    if (Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) requestPermission(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            enabled = reminded || event.startUtc > now,
            modifier = Modifier.size(38.dp),
        ) {
            Icon(
                if (reminded) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                contentDescription = if (reminded) "Desactivar recordatorio" else "Activar recordatorio",
                tint = if (reminded) OrangeMain else Color.Gray,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onPlay, modifier = Modifier.size(38.dp).clip(CircleShape).background(OrangeMain)) {
            Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir evento", tint = Color.White)
        }
    }
}
