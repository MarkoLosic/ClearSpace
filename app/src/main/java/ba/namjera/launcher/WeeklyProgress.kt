package ba.namjera.launcher

import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

internal data class DailyProgress(
    val date: LocalDate,
    val steps: Int?,
    val screenTimeMillis: Long?,
    val reflection: String?,
    val pausesReturned: Int = 0,
    val minutesPlannedBack: Int = 0
)

internal suspend fun loadWeeklyProgress(
    context: Context,
    usageAccessGranted: Boolean,
    currentReflectionDate: String,
    currentReflection: String
): List<DailyProgress> = withContext(Dispatchers.IO) {
    val today = LocalDate.now()
    val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val stepPreferences = context.getSharedPreferences("namjera_steps", Context.MODE_PRIVATE)
    val history = context.getSharedPreferences("namjera_progress_history", Context.MODE_PRIVATE)
    val usageManager = context.getSystemService(UsageStatsManager::class.java)
    val zone = ZoneId.systemDefault()

    dates.map { date ->
        val dateKey = date.toString()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = if (date == today) System.currentTimeMillis()
        else date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val screenTime = if (usageAccessGranted && usageManager != null) {
            runCatching {
                usageManager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                    .orEmpty()
                    .asSequence()
                    .filter { it.packageName != context.packageName }
                    .sumOf { it.totalTimeInForeground }
            }.getOrNull()
        } else null

        val savedSteps = history.getInt("steps_$dateKey", -1).takeIf { it >= 0 }
        val todaySteps = if (date == today && stepPreferences.getString("date", null) == dateKey) {
            stepPreferences.getInt("count", 0).coerceAtLeast(0)
        } else null
        val reflection = history.getString("reflection_$dateKey", null)
            ?: currentReflection.takeIf { currentReflectionDate == dateKey && it.isNotBlank() }
        val pausesReturned = history.getInt("returned_$dateKey", 0)
        val minutesPlannedBack = history.getInt("minutes_back_$dateKey", 0)

        DailyProgress(date, savedSteps ?: todaySteps, screenTime, reflection, pausesReturned, minutesPlannedBack)
    }
}

internal fun savePauseDecision(context: Context, date: String, returned: Boolean) {
    val history = context.getSharedPreferences("namjera_progress_history", Context.MODE_PRIVATE)
    history.edit().apply {
        if (returned) {
            putInt("returned_$date", history.getInt("returned_$date", 0) + 1)
            putInt("minutes_back_$date", history.getInt("minutes_back_$date", 0) + 10)
        } else {
            putInt("opened_after_pause_$date", history.getInt("opened_after_pause_$date", 0) + 1)
        }
    }.apply()
}

internal fun saveDailyReflection(context: Context, date: String, answer: String) {
    context.getSharedPreferences("namjera_progress_history", Context.MODE_PRIVATE)
        .edit()
        .putString("reflection_$date", answer)
        .apply()
}

@Composable
internal fun WeeklyProgressScreen(
    days: List<DailyProgress>,
    loading: Boolean,
    usageAccessGranted: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRequestUsageAccess: () -> Unit
) {
    BackHandler(onBack = onBack)
    val knownSteps = days.mapNotNull { it.steps }
    val totalSteps = knownSteps.sum()
    val knownUsage = days.mapNotNull { it.screenTimeMillis }
    val averageUsage = knownUsage.takeIf { it.isNotEmpty() }?.average()?.toLong()
    val totalReturns = days.sumOf { it.pausesReturned }
    val plannedMinutesBack = days.sumOf { it.minutesPlannedBack }
    val locale = Locale.forLanguageTag("bs-BA")
    val dateFormatter = DateTimeFormatter.ofPattern("EEE, d. MMM", locale)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
    ) {
        Header("Pregled sedmice", onBack)
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Posljednjih sedam dana", color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = onRefresh, enabled = !loading) { Text("Osvježi") }
        }

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
        } else {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Zabilježeni koraci", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text(java.text.NumberFormat.getIntegerInstance(locale).format(totalSteps), fontSize = 25.sp, fontWeight = FontWeight.Light)
                    Text("${knownSteps.size} od 7 dana", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Column(Modifier.weight(1f)) {
                    Text("Izmjereno korištenje · prosjek", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text(averageUsage?.let(::formatUsageTime) ?: "—", fontSize = 21.sp, fontWeight = FontWeight.Light)
                    Text("${knownUsage.size} od 7 dana", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
            }
            Surface(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 16.dp), color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("Povratci nakon pauze", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                            Text(totalReturns.toString(), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Planirano vrijeme", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                            Text("${plannedMinutesBack / 60} h ${plannedMinutesBack % 60} min", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Text("Procjena: 10 min po povratku. Ovo nije izmjereno niti potvrđuje spriječeno korištenje.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
            Text("Povratci nakon pauze", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
            val maxReturns = days.maxOfOrNull { it.pausesReturned }?.coerceAtLeast(1) ?: 1
            Row(Modifier.fillMaxWidth().height(116.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                days.forEach { item ->
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text(item.pausesReturned.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth(.72f).fillMaxHeight((item.pausesReturned.toFloat() / maxReturns).coerceAtLeast(.08f)).clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)).background(if (item.pausesReturned > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = .25f)))
                        }
                        Text(item.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).take(3).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        if (!usageAccessGranted) {
            Text("ClearSpace traži Androidovu dozvolu kako bi prikazao izmjeren dnevni zbir vremena provedenog u aplikacijama. Podaci se čitaju i prikazuju na ovom uređaju; historija korištenja se ne šalje.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            OutlinedButton(onClick = onRequestUsageAccess, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Otvori postavke pristupa")
            }
        }

        HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 4.dp))
        days.forEach { day ->
            val dateLabel = when (day.date) {
                LocalDate.now() -> "Danas"
                LocalDate.now().minusDays(1) -> "Jučer"
                else -> day.date.format(dateFormatter).replaceFirstChar { it.uppercase() }
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text(dateLabel, fontWeight = FontWeight.Medium)
                Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Povratci nakon pauze: ${day.pausesReturned}", style = MaterialTheme.typography.bodySmall)
                    Text("Planirano: ${day.minutesPlannedBack} min", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                Text("Koraci: ${day.steps?.let { java.text.NumberFormat.getIntegerInstance(locale).format(it) } ?: "—"} · Izmjereno korištenje: ${day.screenTimeMillis?.let(::formatUsageTime) ?: "—"}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 5.dp))
                Text(
                    day.reflection?.let { "Večernji osvrt: $it" } ?: "Večernji osvrt nije zabilježen",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = .15f))
        }
        Text(
            "Vrijeme po povratku je procjena od 10 minuta, a ne dokaz da je korištenje spriječeno. Izmjereno korištenje dolazi iz Androidove statistike upotrebe i prikazuje ukupno vrijeme aplikacija.",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 16.dp)
        )
    }
}
