package ba.namjera.launcher

import android.Manifest
import android.app.TimePickerDialog
import android.app.role.RoleManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.graphics.Canvas
import android.graphics.Bitmap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.time.LocalDate
import java.time.format.TextStyle

private val Context.dataStore by preferencesDataStore("namjera_preferences")
private val FavoritesKey = stringSetPreferencesKey("favorites")
private val FavoriteOrderKey = stringPreferencesKey("favorite_order")
private val HiddenKey = stringSetPreferencesKey("hidden")
private val PausedKey = stringSetPreferencesKey("pause_enabled")
private val AllowedKey = stringSetPreferencesKey("focus_allowed")
private val IntentionKey = stringPreferencesKey("intention")
private val IntentionDateKey = stringPreferencesKey("intention_date")
private val TomorrowIntentionKey = stringPreferencesKey("tomorrow_intention")
private val ReflectionDateKey = stringPreferencesKey("reflection_date")
private val ReflectionAnswerKey = stringPreferencesKey("reflection_answer")
private val LayoutKey = stringPreferencesKey("layout")
private val ThemeKey = stringPreferencesKey("theme")
private val AppearanceKey = stringPreferencesKey("appearance")
private val FocusActiveKey = booleanPreferencesKey("focus_active")
private val FocusRunningKey = booleanPreferencesKey("focus_running")
private val FocusEndsAtKey = longPreferencesKey("focus_ends_at")
private val FocusRemainingKey = intPreferencesKey("focus_remaining_seconds")
private val MorningReminderEnabledKey = booleanPreferencesKey("morning_reminder_enabled")
private val MorningReminderHourKey = intPreferencesKey("morning_reminder_hour")
private val MorningReminderMinuteKey = intPreferencesKey("morning_reminder_minute")
private val EveningReminderEnabledKey = booleanPreferencesKey("evening_reminder_enabled")
private val EveningReminderHourKey = intPreferencesKey("evening_reminder_hour")
private val EveningReminderMinuteKey = intPreferencesKey("evening_reminder_minute")
private val WeatherCityKey = stringPreferencesKey("weather_city")
private val LayoutVersionKey = intPreferencesKey("layout_version")
private val OnboardingKey = booleanPreferencesKey("onboarding_done")
private val ProfileKey = stringPreferencesKey("activity_profile")
private const val WEATHER_REFRESH_INTERVAL_MILLIS = 3 * 60 * 60 * 1_000L
private const val STEP_PERSIST_INTERVAL_MILLIS = 60 * 1_000L

data class UserPreferences(
    val favorites: Set<String> = emptySet(), val hidden: Set<String> = emptySet(),
    val pauseEnabled: Set<String> = emptySet(), val focusAllowed: Set<String> = emptySet(),
    val intention: String = "", val layout: String = "text", val onboardingDone: Boolean = false,
    val intentionDate: String = "", val tomorrowIntention: String = "",
    val reflectionDate: String = "", val reflectionAnswer: String = "",
    val favoriteOrder: List<String> = emptyList(), val theme: String = "sage",
    val appearance: String = "system", val focusActive: Boolean = false,
    val focusRunning: Boolean = false, val focusEndsAtMillis: Long = 0L,
    val focusRemainingSeconds: Int = 0, val loaded: Boolean = false,
    val morningReminderEnabled: Boolean = false, val morningReminderHour: Int = 8,
    val morningReminderMinute: Int = 0, val eveningReminderEnabled: Boolean = false,
    val eveningReminderHour: Int = 20, val eveningReminderMinute: Int = 30,
    val weatherCity: String = "", val activityProfile: String = "work"
)
data class FocusRoutine(val name: String = "Fokus", val durationMinutes: Int = 25)
data class DailyIntention(val text: String = "")
data class LaunchableApp(val id: String, val label: String, val component: ComponentName, val icon: Drawable)

class PreferencesRepository(private val context: Context) {
    val preferences: Flow<UserPreferences> = context.dataStore.data.map { p ->
        UserPreferences(p[ FavoritesKey ].orEmpty(), p[HiddenKey].orEmpty(), p[PausedKey].orEmpty(),
            p[AllowedKey].orEmpty(), p[IntentionKey].orEmpty(), p[LayoutKey] ?: "text", p[OnboardingKey] ?: false,
            p[IntentionDateKey].orEmpty(), p[TomorrowIntentionKey].orEmpty(), p[ReflectionDateKey].orEmpty(), p[ReflectionAnswerKey].orEmpty(),
            p[FavoriteOrderKey].orEmpty().split('\n').filter { it.isNotBlank() }, p[ThemeKey] ?: "sage", p[AppearanceKey] ?: "system",
            p[FocusActiveKey] ?: false, p[FocusRunningKey] ?: false, p[FocusEndsAtKey] ?: 0L, p[FocusRemainingKey] ?: 0, true,
            p[MorningReminderEnabledKey] ?: false, p[MorningReminderHourKey] ?: 8, p[MorningReminderMinuteKey] ?: 0,
            p[EveningReminderEnabledKey] ?: false, p[EveningReminderHourKey] ?: 20, p[EveningReminderMinuteKey] ?: 30,
            p[WeatherCityKey].orEmpty(), p[ProfileKey] ?: "work")
    }
    suspend fun update(block: (UserPreferences) -> UserPreferences) {
        context.dataStore.updateData { old ->
            val before = UserPreferences(old[ FavoritesKey ].orEmpty(), old[HiddenKey].orEmpty(), old[PausedKey].orEmpty(), old[AllowedKey].orEmpty(), old[IntentionKey].orEmpty(), old[LayoutKey] ?: "text", old[OnboardingKey] ?: false, old[IntentionDateKey].orEmpty(), old[TomorrowIntentionKey].orEmpty(), old[ReflectionDateKey].orEmpty(), old[ReflectionAnswerKey].orEmpty(), old[FavoriteOrderKey].orEmpty().split('\n').filter { it.isNotBlank() }, old[ThemeKey] ?: "sage", old[AppearanceKey] ?: "system", old[FocusActiveKey] ?: false, old[FocusRunningKey] ?: false, old[FocusEndsAtKey] ?: 0L, old[FocusRemainingKey] ?: 0, true, old[MorningReminderEnabledKey] ?: false, old[MorningReminderHourKey] ?: 8, old[MorningReminderMinuteKey] ?: 0, old[EveningReminderEnabledKey] ?: false, old[EveningReminderHourKey] ?: 20, old[EveningReminderMinuteKey] ?: 30, old[WeatherCityKey].orEmpty(), old[ProfileKey] ?: "work")
            val next = block(before).let { updated ->
                if (updated.intentionDate.isBlank()) updated.copy(intentionDate = LocalDate.now().toString()) else updated
            }
            old.toMutablePreferences().apply {
                this[ FavoritesKey ] = next.favorites; this[HiddenKey] = next.hidden; this[PausedKey] = next.pauseEnabled
                this[AllowedKey] = next.focusAllowed; this[IntentionKey] = next.intention; this[LayoutKey] = next.layout; this[OnboardingKey] = next.onboardingDone
                this[IntentionDateKey] = next.intentionDate; this[TomorrowIntentionKey] = next.tomorrowIntention
                this[ReflectionDateKey] = next.reflectionDate; this[ReflectionAnswerKey] = next.reflectionAnswer
                this[FavoriteOrderKey] = next.favoriteOrder.joinToString("\n")
                this[ThemeKey] = next.theme
                this[AppearanceKey] = next.appearance
                this[FocusActiveKey] = next.focusActive
                this[FocusRunningKey] = next.focusRunning
                this[FocusEndsAtKey] = next.focusEndsAtMillis
                this[FocusRemainingKey] = next.focusRemainingSeconds
                this[MorningReminderEnabledKey] = next.morningReminderEnabled
                this[MorningReminderHourKey] = next.morningReminderHour
                this[MorningReminderMinuteKey] = next.morningReminderMinute
                this[EveningReminderEnabledKey] = next.eveningReminderEnabled
                this[EveningReminderHourKey] = next.eveningReminderHour
                this[EveningReminderMinuteKey] = next.eveningReminderMinute
                this[WeatherCityKey] = next.weatherCity
                this[ProfileKey] = next.activityProfile
            }
        }
    }
    suspend fun reset() { context.dataStore.edit { it.clear(); it[OnboardingKey] = true } }
    suspend fun migrateLayoutDefault() {
        context.dataStore.edit { preferences ->
            if ((preferences[LayoutVersionKey] ?: 0) < 1) {
                preferences[LayoutKey] = "text"
                preferences[LayoutVersionKey] = 1
            }
            if ((preferences[LayoutVersionKey] ?: 0) < 2) {
                preferences[ThemeKey] = "sage"
                preferences[AppearanceKey] = "light"
                preferences[LayoutVersionKey] = 2
            }
        }
    }
    suspend fun rollOverDailyIntention() {
        val today = LocalDate.now().toString()
        context.dataStore.edit { preferences ->
            val savedDate = preferences[IntentionDateKey]
            if (savedDate == null) {
                preferences[IntentionDateKey] = today
            } else if (savedDate != today) {
                preferences[TomorrowIntentionKey].orEmpty().takeIf { it.isNotBlank() }?.let { next ->
                    preferences[IntentionKey] = next
                } ?: run { preferences[IntentionKey] = "" }
                preferences[TomorrowIntentionKey] = ""
                preferences[IntentionDateKey] = today
            }
        }
    }
}

class HomeViewModel(private val repository: PreferencesRepository) : ViewModel() {
    val preferences = repository.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())
    init { viewModelScope.launch { repository.migrateLayoutDefault(); repository.rollOverDailyIntention() } }
    fun update(block: (UserPreferences) -> UserPreferences) = viewModelScope.launch { repository.update(block) }
    fun reset() = viewModelScope.launch { repository.reset() }
    fun finishOnboarding() = update { it.copy(onboardingDone = true) }
    fun refreshDailyIntention() = viewModelScope.launch { repository.rollOverDailyIntention() }
    @Suppress("UNCHECKED_CAST")
    class Factory(private val repo: PreferencesRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repo) as T
    }
}

class MainActivity : ComponentActivity() {
    private var homeRequestCallback: ((Boolean) -> Unit)? = null
    private var notificationPermissionCallback: ((Boolean) -> Unit)? = null
    private val homeRole = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        homeRequestCallback?.invoke(isNamjeraDefaultHome())
        homeRequestCallback = null
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationPermissionCallback?.invoke(granted)
        notificationPermissionCallback = null
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(245, 243, 236)
        window.navigationBarColor = android.graphics.Color.rgb(245, 243, 236)
        setContent { NamjeraApp(onRequestHome = ::requestHome, onRequestNotificationPermission = ::requestNotificationPermission) }
    }
    private fun requestHome(onResult: (Boolean) -> Unit = {}) {
        homeRequestCallback = onResult
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            homeRole.launch(Intent(Settings.ACTION_HOME_SETTINGS))
            return
        }
        val roleManager = getSystemService(RoleManager::class.java)
        if (roleManager?.isRoleAvailable(RoleManager.ROLE_HOME) == true) {
            homeRole.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME))
        } else {
            homeRole.launch(Intent(Settings.ACTION_HOME_SETTINGS))
        }
    }

    private fun isNamjeraDefaultHome(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return getSystemService(RoleManager::class.java)
                ?.isRoleHeld(RoleManager.ROLE_HOME) == true
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(homeIntent, 0)?.activityInfo?.packageName == packageName
    }

    private fun requestNotificationPermission(onResult: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            onResult(true)
        } else {
            notificationPermissionCallback = onResult
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private enum class Screen { HOME, APPS, PAUSE, FOCUS_SETUP, FOCUS, REFLECTION, PROGRESS, FAVORITES, SETTINGS, ONBOARDING }
internal data class EarthTheme(
    val id: String,
    val label: String,
    val lightBackground: Color,
    val lightVariant: Color,
    val lightInk: Color,
    val lightPrimary: Color,
    val darkBackground: Color,
    val darkVariant: Color,
    val darkInk: Color,
    val darkPrimary: Color
)

internal val EarthThemes = listOf(
    EarthTheme("sage", "Kadulja", Color(0xFFF5F3EC), Color(0xFFE9EDE7), Color(0xFF292D2A), Color(0xFF536B58), Color(0xFF171B18), Color(0xFF28302A), Color(0xFFE7E9E4), Color(0xFFAFC3B1)),
    EarthTheme("terracotta", "Terakota", Color(0xFFF7F0EA), Color(0xFFF0E3DA), Color(0xFF332923), Color(0xFF89553F), Color(0xFF211A17), Color(0xFF342722), Color(0xFFF1E7E0), Color(0xFFD9A18A)),
    EarthTheme("ochre", "Oker", Color(0xFFF6F1E5), Color(0xFFECE4D0), Color(0xFF302A1F), Color(0xFF735A2E), Color(0xFF1E1B14), Color(0xFF322C20), Color(0xFFF1EBDD), Color(0xFFD8C18B)),
    EarthTheme("olive", "Maslina", Color(0xFFF1F2E8), Color(0xFFE5E8D6), Color(0xFF2D3123), Color(0xFF59613B), Color(0xFF1B1D15), Color(0xFF2C3020), Color(0xFFE8EBDD), Color(0xFFC4CE91)),
    EarthTheme("forest", "Šuma", Color(0xFFF0F3EE), Color(0xFFE0E9DF), Color(0xFF263028), Color(0xFF47634D), Color(0xFF151A16), Color(0xFF263028), Color(0xFFE4ECE4), Color(0xFFA9C1AC))
)

private fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
    return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
}

private fun todayForegroundUsage(context: Context): Long {
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val manager = context.getSystemService(UsageStatsManager::class.java) ?: return 0L
    return runCatching {
        manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, System.currentTimeMillis())
            .orEmpty()
            .asSequence()
            .filter { it.packageName != context.packageName }
            .sumOf { it.totalTimeInForeground }
    }.getOrDefault(0L)
}

internal fun formatUsageTime(milliseconds: Long): String {
    val minutes = (milliseconds / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return if (hours > 0) "$hours h $remainingMinutes min" else "$minutes min"
}

private fun secondsUntil(timestampMillis: Long): Int =
    ((timestampMillis - System.currentTimeMillis() + 999L) / 1_000L).coerceAtLeast(0L).toInt()

private fun UserPreferences.reminderEnabled(type: ReminderType): Boolean = when (type) {
    ReminderType.MORNING -> morningReminderEnabled
    ReminderType.EVENING -> eveningReminderEnabled
}

private fun UserPreferences.reminderTime(type: ReminderType): Pair<Int, Int> = when (type) {
    ReminderType.MORNING -> morningReminderHour to morningReminderMinute
    ReminderType.EVENING -> eveningReminderHour to eveningReminderMinute
}

private fun UserPreferences.withReminderEnabled(type: ReminderType, enabled: Boolean): UserPreferences = when (type) {
    ReminderType.MORNING -> copy(morningReminderEnabled = enabled)
    ReminderType.EVENING -> copy(eveningReminderEnabled = enabled)
}

private fun UserPreferences.withReminderTime(type: ReminderType, hour: Int, minute: Int): UserPreferences = when (type) {
    ReminderType.MORNING -> copy(morningReminderHour = hour, morningReminderMinute = minute)
    ReminderType.EVENING -> copy(eveningReminderHour = hour, eveningReminderMinute = minute)
}

private fun favoriteIdsInOrder(
    savedOrder: List<String>,
    favorites: Set<String>,
    availableOrder: Iterable<String> = favorites.sorted()
): List<String> {
    val saved = savedOrder.filter { it in favorites }.distinct()
    val savedSet = saved.toSet()
    val available = availableOrder.filter { it in favorites && it !in savedSet }.distinct()
    val positioned = savedSet + available.toSet()
    return saved + available + favorites.filter { it !in positioned }.sorted()
}

private fun moveFavoriteInOrder(savedOrder: List<String>, favorites: Set<String>, appId: String, offset: Int): List<String> {
    val ordered = favoriteIdsInOrder(savedOrder, favorites).toMutableList()
    if (ordered.isEmpty()) return emptyList()
    val current = ordered.indexOf(appId)
    val destination = (current + offset).coerceIn(0, ordered.lastIndex)
    if (current >= 0 && current != destination) {
        val moved = ordered.removeAt(current)
        ordered.add(destination, moved)
    }
    return ordered
}

@Composable
fun NamjeraApp(onRequestHome: ((Boolean) -> Unit) -> Unit, onRequestNotificationPermission: ((Boolean) -> Unit) -> Unit, vm: HomeViewModel = viewModel(factory = HomeViewModel.Factory(PreferencesRepository(LocalContext.current)))) {
    val context = LocalContext.current
    val prefs by vm.preferences.collectAsState()
    val launcherApps = remember { context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps }
    var apps by remember { mutableStateOf(emptyList<LaunchableApp>()) }
    var screen by remember { mutableStateOf(Screen.HOME) }
    var query by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<LaunchableApp?>(null) }
    var pauseReflection by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    var focusSessionActive by remember { mutableStateOf(false) }
    var focusRunning by remember { mutableStateOf(false) }
    var focusStateRestored by remember { mutableStateOf(false) }
    var focusEndsAtMillis by remember { mutableLongStateOf(0L) }
    var appsReturnToFocusSetup by remember { mutableStateOf(false) }
    var focusDurationMinutes by remember { mutableIntStateOf(25) }
    val activityProfiles = listOf("work", "home", "training", "sleep")
    val profileApps = remember(context, prefs.focusAllowed) {
        val saved = context.getSharedPreferences("clearspace_profiles", Context.MODE_PRIVATE)
        mutableStateMapOf<String, Set<String>>().apply {
            activityProfiles.forEach { profile ->
                val initial = if (saved.contains(profile)) saved.getStringSet(profile, emptySet()).orEmpty().toSet()
                    else if (profile == "work") prefs.focusAllowed else emptySet()
                put(profile, initial)
            }
        }
    }
    val allowedForProfile = profileApps[prefs.activityProfile].orEmpty()
    fun updateProfileApps(update: (Set<String>) -> Set<String>) {
        val next = update(allowedForProfile)
        profileApps[prefs.activityProfile] = next
        context.getSharedPreferences("clearspace_profiles", Context.MODE_PRIVATE).edit()
            .putStringSet(prefs.activityProfile, next.toSet()).apply()
        vm.update { it.copy(focusAllowed = next) }
    }
    var remaining by remember { mutableIntStateOf(25 * 60) }
    var menuApp by remember { mutableStateOf<LaunchableApp?>(null) }
    var intention by remember(prefs.intention) { mutableStateOf(prefs.intention) }
    var hasUsagePermission by remember { mutableStateOf(false) }
    var todayUsageMillis by remember { mutableLongStateOf(0L) }
    var weatherForecast by remember { mutableStateOf<WeatherForecast?>(null) }
    var weatherLoading by remember { mutableStateOf(false) }
    var weatherError by remember { mutableStateOf<String?>(null) }
    var lastWeatherFetchAt by remember(context) {
        mutableLongStateOf(context.getSharedPreferences("clearspace_weather_cache", Context.MODE_PRIVATE).getLong("fetched_at", 0L))
    }
    var weatherRefreshToken by remember { mutableIntStateOf(0) }
    var weatherCityDialog by remember { mutableStateOf(false) }
    val homeCardPreferences = remember(context) { context.getSharedPreferences("clearspace_home_cards", Context.MODE_PRIVATE) }
    var showWeatherCard by remember(context) { mutableStateOf(homeCardPreferences.getBoolean("weather", true)) }
    var showStepsCard by remember(context) { mutableStateOf(homeCardPreferences.getBoolean("steps", true)) }
    var showUsageCard by remember(context) { mutableStateOf(homeCardPreferences.getBoolean("usage", true)) }
    var stepsPermissionGranted by remember(context) {
        mutableStateOf(Build.VERSION.SDK_INT < 29 || context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED)
    }
    var stepSensorAvailable by remember { mutableStateOf(false) }
    var weeklyProgress by remember { mutableStateOf(emptyList<DailyProgress>()) }
    var weeklyLoading by remember { mutableStateOf(false) }
    var weeklyRefreshToken by remember { mutableIntStateOf(0) }
    var dailySteps by remember(context) {
        val stepPrefs = context.getSharedPreferences("namjera_steps", Context.MODE_PRIVATE)
        val savedSteps = if (stepPrefs.getString("date", null) == LocalDate.now().toString()) stepPrefs.getInt("count", 0) else 0
        mutableIntStateOf(savedSteps)
    }
    val activityRecognitionPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        stepsPermissionGranted = granted
        if (!granted) Toast.makeText(context, "Dozvola za prepoznavanje aktivnosti nije uključena.", Toast.LENGTH_SHORT).show()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshScope = rememberCoroutineScope()
    val refreshUsage = remember(context, refreshScope) {
        {
            refreshScope.launch {
                val allowed = withContext(Dispatchers.IO) { hasUsageAccess(context) }
                hasUsagePermission = allowed
                todayUsageMillis = if (allowed) withContext(Dispatchers.IO) { todayForegroundUsage(context) } else 0L
            }
        }
    }

    var appRefreshActive by remember { mutableStateOf(false) }
    val refreshApps = remember(launcherApps, refreshScope) {
        {
            if (!appRefreshActive) {
                appRefreshActive = true
                refreshScope.launch {
                    try {
                        apps = withContext(Dispatchers.IO) {
                            launcherApps.getActivityList(null, Process.myUserHandle()).mapNotNull { info ->
                                val component = info.componentName
                                runCatching {
                                    LaunchableApp("${component.packageName}/${component.className}", info.label?.toString().orEmpty(), component, info.getIcon(0))
                                }.getOrNull()
                            }.distinctBy { it.id }.sortedBy { it.label.lowercase(Locale.getDefault()) }
                        }
                    } finally {
                        appRefreshActive = false
                    }
                }
            }
        }
    }
    val currentScreen by rememberUpdatedState(screen)
    val currentWeatherCity by rememberUpdatedState(prefs.weatherCity)
    val currentWeatherFetchAt by rememberUpdatedState(lastWeatherFetchAt)
    val currentWeatherLoading by rememberUpdatedState(weatherLoading)

    LaunchedEffect(prefs.weatherCity, weatherRefreshToken) {
        val city = prefs.weatherCity.trim()
        if (city.isBlank()) {
            weatherForecast = null
            weatherError = null
            weatherLoading = false
        } else {
            val (cached, fetchedAt) = withContext(Dispatchers.IO) { WeatherService.readCache(context, city) }
            if (cached != null) weatherForecast = cached
            lastWeatherFetchAt = fetchedAt
            if (cached == null || System.currentTimeMillis() - fetchedAt >= WEATHER_REFRESH_INTERVAL_MILLIS) {
                weatherLoading = true
                weatherError = null
                try {
                    val fresh = WeatherService.forecast(city)
                    WeatherService.writeCache(context, city, fresh)
                    weatherForecast = fresh
                    lastWeatherFetchAt = System.currentTimeMillis()
                } catch (error: Exception) {
                    weatherError = when {
                        error.message?.contains("Grad nije pronađen") == true -> error.message
                        else -> "Prognoza nije dostupna. Provjeri internet i pokušaj ponovo."
                    }
                } finally {
                    weatherLoading = false
                }
            }
        }
    }

    LaunchedEffect(screen, weeklyRefreshToken, hasUsagePermission, todayUsageMillis, prefs.reflectionDate, prefs.reflectionAnswer) {
        if (screen == Screen.PROGRESS) {
            weeklyLoading = true
            weeklyProgress = loadWeeklyProgress(
                context = context,
                usageAccessGranted = hasUsagePermission,
                currentReflectionDate = prefs.reflectionDate,
                currentReflection = prefs.reflectionAnswer
            )
            weeklyLoading = false
        }
    }

    DisposableEffect(context, stepsPermissionGranted) {
        if (!stepsPermissionGranted) {
            stepSensorAvailable = false
            return@DisposableEffect onDispose { }
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val stepSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepSensorAvailable = stepSensor != null
        if (sensorManager == null || stepSensor == null) return@DisposableEffect onDispose { }

        val stepPrefs = context.getSharedPreferences("namjera_steps", Context.MODE_PRIVATE)
        val listener = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

            override fun onSensorChanged(event: SensorEvent) {
                val rawCount = event.values.firstOrNull()?.toLong()?.coerceAtLeast(0L) ?: return
                val today = LocalDate.now().toString()
                val savedDate = stepPrefs.getString("date", null)
                val sameDay = savedDate == today
                val previousRaw = stepPrefs.getLong("last_raw", rawCount)
                val previousTotal = if (sameDay) stepPrefs.getInt("count", 0) else 0
                val increase = when {
                    savedDate == null -> 0L
                    rawCount >= previousRaw -> rawCount - previousRaw
                    else -> rawCount
                }
                val total = (previousTotal.toLong() + increase).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val history = context.getSharedPreferences("namjera_progress_history", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val shouldPersist = !sameDay || now - stepPrefs.getLong("persisted_at", 0L) >= STEP_PERSIST_INTERVAL_MILLIS
                if (shouldPersist) {
                    if (savedDate != null && savedDate != today) {
                        history.edit().putInt("steps_$savedDate", stepPrefs.getInt("count", 0).coerceAtLeast(0)).apply()
                    }
                    stepPrefs.edit()
                        .putString("date", today)
                        .putLong("last_raw", rawCount)
                        .putInt("count", total)
                        .putLong("persisted_at", now)
                        .apply()
                    history.edit().putInt("steps_$today", total).apply()
                }
                if (dailySteps != total) dailySteps = total
            }
        }
        sensorManager.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sensorManager.unregisterListener(listener) }
    }

    DisposableEffect(lifecycleOwner, refreshUsage, refreshApps) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshUsage()
                refreshApps()
                vm.refreshDailyIntention()
                if (currentScreen == Screen.PROGRESS) weeklyRefreshToken++
                if (currentScreen == Screen.HOME && !currentWeatherLoading && currentWeatherCity.isNotBlank() &&
                    System.currentTimeMillis() - currentWeatherFetchAt >= WEATHER_REFRESH_INTERVAL_MILLIS
                ) weatherRefreshToken++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshApps) { refreshApps() }
    LaunchedEffect(prefs.onboardingDone) { screen = if (prefs.onboardingDone) Screen.HOME else Screen.ONBOARDING }
    LaunchedEffect(prefs.loaded, prefs.intention, prefs.theme, prefs.appearance) {
        if (prefs.loaded) {
            kotlinx.coroutines.delay(300)
            IntentionWidgetProvider.refresh(context)
        }
    }
    LaunchedEffect(prefs.loaded) {
        if (prefs.loaded && !focusStateRestored) {
            focusStateRestored = true
            val restoredRemaining = if (prefs.focusRunning) secondsUntil(prefs.focusEndsAtMillis) else prefs.focusRemainingSeconds.coerceAtLeast(0)
            if (prefs.focusActive && restoredRemaining > 0) {
                focusSessionActive = true
                focused = true
                remaining = restoredRemaining
                if (prefs.focusRunning && prefs.focusEndsAtMillis > System.currentTimeMillis()) {
                    focusEndsAtMillis = prefs.focusEndsAtMillis
                    focusRunning = true
                }
            } else if (prefs.focusActive) {
                vm.update { it.copy(focusActive = false, focusRunning = false, focusEndsAtMillis = 0L, focusRemainingSeconds = 0) }
            }
        }
    }
    LaunchedEffect(focusRunning, focusEndsAtMillis, screen, lifecycleOwner) {
        if (focusRunning && focusEndsAtMillis > 0L) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    remaining = secondsUntil(focusEndsAtMillis)
                    if (remaining <= 0) break
                    kotlinx.coroutines.delay(if (screen == Screen.FOCUS) 1_000L else remaining * 1_000L)
                }
                focusRunning = false
                focused = false
                focusSessionActive = false
                focusEndsAtMillis = 0L
                vm.update { it.copy(focusActive = false, focusRunning = false, focusEndsAtMillis = 0L, focusRemainingSeconds = 0) }
            }
        }
    }
    fun launch(app: LaunchableApp): Boolean {
        return try {
            launcherApps.startMainActivity(app.component, Process.myUserHandle(), null, null)
            true
        }
        catch (_: Exception) {
            Toast.makeText(context, "Aplikacija trenutno nije dostupna.", Toast.LENGTH_SHORT).show()
            false
        }
    }
    fun tap(app: LaunchableApp) { if (app.id in prefs.pauseEnabled) { pending = app; screen = Screen.PAUSE } else launch(app) }

    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (prefs.appearance) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val palette = EarthThemes.firstOrNull { it.id == prefs.theme } ?: EarthThemes.first()
    val bg = if (dark) palette.darkBackground else palette.lightBackground
    val fg = if (dark) palette.darkInk else palette.lightInk
    val primary = if (dark) palette.darkPrimary else palette.lightPrimary
    val colorScheme = if (dark) {
        darkColorScheme(
            primary = primary, onPrimary = palette.darkBackground,
            secondary = primary, onSecondary = palette.darkBackground,
            secondaryContainer = if (palette.id == "sage") Color(0xFF384837) else palette.darkVariant,
            onSecondaryContainer = fg,
            background = bg, surface = bg, surfaceVariant = palette.darkVariant,
            onBackground = fg, onSurface = fg, onSurfaceVariant = fg, outline = primary
        )
    } else {
        lightColorScheme(
            primary = primary, onPrimary = Color.White,
            secondary = primary, onSecondary = Color.White,
            secondaryContainer = if (palette.id == "sage") Color(0xFFDCE5C7) else palette.lightVariant,
            onSecondaryContainer = fg,
            background = bg, surface = bg, surfaceVariant = palette.lightVariant,
            onBackground = fg, onSurface = fg, onSurfaceVariant = fg, outline = primary
        )
    }
    MaterialTheme(colorScheme = colorScheme) {
        SideEffect {
            (context as? ComponentActivity)?.window?.let { window ->
                window.statusBarColor = bg.toArgb(); window.navigationBarColor = bg.toArgb()
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
        }
        Surface(Modifier.fillMaxSize(), color = bg) {
            when (screen) {
                Screen.ONBOARDING -> Onboarding(
                    onContinue = { vm.finishOnboarding(); screen = Screen.HOME },
                    onRequestHome = { onResult -> onRequestHome(onResult) }
                )
                Screen.HOME -> HomeScreen(
                    apps = apps, prefs = prefs, focused = focused, focusRunning = focusRunning, focusSessionActive = focusSessionActive,
                    profileApps = profileApps,
                    focusReady = focusStateRestored,
                    showWeatherCard = showWeatherCard,
                    showStepsCard = showStepsCard,
                    showUsageCard = showUsageCard,
                    usageAccessGranted = hasUsagePermission, todayUsage = formatUsageTime(todayUsageMillis),
                    weatherForecast = weatherForecast, weatherLoading = weatherLoading, weatherError = weatherError,
                    onChooseWeatherCity = { weatherCityDialog = true },
                    stepsPermissionGranted = stepsPermissionGranted, stepSensorAvailable = stepSensorAvailable,
                    dailySteps = dailySteps,
                    onRequestStepsPermission = {
                        if (Build.VERSION.SDK_INT >= 29) activityRecognitionPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                        else stepsPermissionGranted = true
                    },
                    onRequestUsageAccess = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                            .onFailure { Toast.makeText(context, "Otvori Android postavke i pronađi Pristup podacima o korištenju.", Toast.LENGTH_LONG).show() }
                    },
                    onProfile = { profile -> vm.update { p -> p.copy(activityProfile = profile, focusAllowed = profileApps[profile].orEmpty()) } },
                    onSearch = { appsReturnToFocusSetup = false; screen = Screen.APPS; query = "" },
                    onFocus = { screen = if (focusSessionActive) Screen.FOCUS else Screen.FOCUS_SETUP },
                    onSettings = { screen = Screen.SETTINGS },
                    onTap = ::tap, onLong = { menuApp = it }
                )
                Screen.APPS -> AppList(apps.filter { it.label.contains(query, true) }, query, { query = it }, prefs.copy(focusAllowed = allowedForProfile), focused || appsReturnToFocusSetup,
                    onBack = {
                        screen = if (appsReturnToFocusSetup) Screen.FOCUS_SETUP else Screen.HOME
                        appsReturnToFocusSetup = false
                    }, onTap = ::tap,
                    onFavorite = { app -> vm.update { p ->
                        val removing = app.id in p.favorites
                        p.copy(
                            favorites = if (removing) p.favorites - app.id else p.favorites + app.id,
                            hidden = p.hidden - app.id,
                            favoriteOrder = if (removing) p.favoriteOrder - app.id else p.favoriteOrder + app.id
                        )
                    } },
                    onAllowed = { app -> updateProfileApps { current -> if (app.id in current) current - app.id else current + app.id } },
                    onPause = { app -> vm.update { p -> p.copy(pauseEnabled = if (app.id in p.pauseEnabled) p.pauseEnabled - app.id else p.pauseEnabled + app.id) } },
                    onHide = { app -> vm.update { p ->
                        val hiding = app.id !in p.hidden
                        p.copy(
                            hidden = if (hiding) p.hidden + app.id else p.hidden - app.id,
                            favorites = if (hiding) p.favorites - app.id else p.favorites,
                            favoriteOrder = if (hiding) p.favoriteOrder - app.id else p.favoriteOrder
                        )
                    } })
                Screen.PAUSE -> PauseScreen(
                    onContinue = { reason ->
                        val openSelectedApp: (Boolean) -> Unit = { notificationsAllowed ->
                            pending?.let { app ->
                                if (launch(app)) {
                                    if (notificationsAllowed) ReminderScheduler.schedulePauseReturn(context)
                                    savePauseDecision(context, LocalDate.now().toString(), returned = false)
                                    pauseReflection = reason
                                }
                            }
                            pending = null
                            screen = Screen.HOME
                        }
                        if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                            openSelectedApp(true)
                        } else {
                            onRequestNotificationPermission(openSelectedApp)
                        }
                    },
                    onReturn = {
                        savePauseDecision(context, LocalDate.now().toString(), returned = true)
                        pending = null
                        screen = Screen.HOME
                    },
                    onBack = { pending = null; screen = Screen.HOME }
                )
                Screen.FOCUS_SETUP -> FocusSetupScreen(
                    selectedProfile = prefs.activityProfile,
                    selectedDuration = focusDurationMinutes,
                    allowedAppsCount = apps.count { it.id in allowedForProfile },
                    onBack = { screen = Screen.HOME },
                    onSelectProfile = { profile -> vm.update { p -> p.copy(activityProfile = profile, focusAllowed = profileApps[profile].orEmpty()) } },
                    onSelectDuration = { focusDurationMinutes = it },
                    onChooseApps = { appsReturnToFocusSetup = true; query = ""; screen = Screen.APPS },
                    onStart = {
                        val durationSeconds = it * 60
                        val endAtMillis = System.currentTimeMillis() + durationSeconds * 1_000L
                        focusDurationMinutes = it
                        remaining = durationSeconds
                        focusSessionActive = true
                        focused = true
                        focusRunning = true
                        focusEndsAtMillis = endAtMillis
                        vm.update { prefs ->
                            prefs.copy(focusActive = true, focusRunning = true, focusEndsAtMillis = endAtMillis, focusRemainingSeconds = durationSeconds)
                        }
                        screen = Screen.FOCUS
                    }
                )
                Screen.FOCUS -> FocusScreen(
                    remaining = remaining,
                    sessionActive = focusSessionActive,
                    isRunning = focusRunning,
                    apps = apps.filter { it.id in allowedForProfile },
                    onBack = { screen = Screen.HOME },
                    onPause = {
                        val pausedSeconds = secondsUntil(focusEndsAtMillis)
                        remaining = pausedSeconds
                        focusRunning = false
                        focusEndsAtMillis = 0L
                        vm.update { it.copy(focusActive = true, focusRunning = false, focusEndsAtMillis = 0L, focusRemainingSeconds = pausedSeconds) }
                    },
                    onResume = {
                        val resumedSeconds = remaining
                        val endAtMillis = System.currentTimeMillis() + resumedSeconds * 1_000L
                        focusEndsAtMillis = endAtMillis
                        focusRunning = true
                        vm.update { it.copy(focusActive = true, focusRunning = true, focusEndsAtMillis = endAtMillis, focusRemainingSeconds = resumedSeconds) }
                    },
                    onFinish = {
                        focusRunning = false; focused = false; focusSessionActive = false; remaining = 0; focusEndsAtMillis = 0L
                        vm.update { it.copy(focusActive = false, focusRunning = false, focusEndsAtMillis = 0L, focusRemainingSeconds = 0) }
                        screen = Screen.HOME
                    },
                    onTap = ::tap
                )
                Screen.REFLECTION -> ReflectionScreen(
                    savedAnswer = prefs.reflectionAnswer.takeIf { prefs.reflectionDate == LocalDate.now().toString() }.orEmpty(),
                    savedTomorrowIntention = prefs.tomorrowIntention,
                    onBack = { screen = Screen.HOME },
                    onSave = { answer, tomorrowIntention ->
                        val reflectionDate = LocalDate.now().toString()
                        vm.update {
                            it.copy(
                                reflectionDate = reflectionDate,
                                reflectionAnswer = answer,
                                tomorrowIntention = tomorrowIntention.trim()
                            )
                        }
                        saveDailyReflection(context, reflectionDate, answer)
                        screen = Screen.HOME
                    }
                )
                Screen.PROGRESS -> WeeklyProgressScreen(
                    days = weeklyProgress,
                    loading = weeklyLoading,
                    usageAccessGranted = hasUsagePermission,
                    onBack = { screen = Screen.HOME },
                    onRefresh = { weeklyRefreshToken++ },
                    onRequestUsageAccess = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                            .onFailure { Toast.makeText(context, "Otvori Android postavke i pronađi Pristup podacima o korištenju.", Toast.LENGTH_LONG).show() }
                    }
                )
                Screen.FAVORITES -> FavoriteOrderScreen(
                    apps = apps.filter { it.id in prefs.favorites && it.id !in prefs.hidden },
                    order = prefs.favoriteOrder,
                    onBack = { screen = Screen.SETTINGS },
                    onMove = { appId, offset -> vm.update { p -> p.copy(favoriteOrder = moveFavoriteInOrder(p.favoriteOrder, p.favorites, appId, offset)) } }
                )
                Screen.SETTINGS -> SettingsScreen(
                    prefs,
                    onBack = { screen = Screen.HOME },
                    onProgress = { screen = Screen.PROGRESS },
                    onReflection = { screen = Screen.REFLECTION },
                    showWeatherCard = showWeatherCard,
                    showStepsCard = showStepsCard,
                    showUsageCard = showUsageCard,
                    onShowWeatherCard = { value -> showWeatherCard = value; homeCardPreferences.edit().putBoolean("weather", value).apply() },
                    onShowStepsCard = { value -> showStepsCard = value; homeCardPreferences.edit().putBoolean("steps", value).apply() },
                    onShowUsageCard = { value -> showUsageCard = value; homeCardPreferences.edit().putBoolean("usage", value).apply() },
                    onRequestUsageAccess = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                            .onFailure { Toast.makeText(context, "Otvori Android postavke i pronađi Pristup podacima o korištenju.", Toast.LENGTH_LONG).show() }
                    },
                    onLayout = { value -> vm.update { it.copy(layout = value) } },
                    onApps = { screen = Screen.APPS },
                    onFavoriteOrder = {
                        vm.update { p -> p.copy(favoriteOrder = favoriteIdsInOrder(p.favoriteOrder, p.favorites, apps.map { it.id })) }
                        screen = Screen.FAVORITES
                    },
                    onTheme = { themeId -> vm.update { it.copy(theme = themeId) } },
                    onAppearance = { appearance -> vm.update { it.copy(appearance = appearance) } },
                    onReminderEnabled = { type, enabled ->
                        val (hour, minute) = prefs.reminderTime(type)
                        if (enabled) {
                            onRequestNotificationPermission { granted ->
                                if (granted) {
                                    vm.update { it.withReminderEnabled(type, true) }
                                    ReminderScheduler.schedule(context, type, true, hour, minute)
                                } else {
                                    Toast.makeText(context, "Dozvoli obavijesti u Android postavkama da bi podsjetnici radili.", Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            vm.update { it.withReminderEnabled(type, false) }
                            ReminderScheduler.schedule(context, type, false, hour, minute)
                        }
                    },
                    onReminderTime = { type, hour, minute ->
                        vm.update { it.withReminderTime(type, hour, minute) }
                        if (prefs.reminderEnabled(type)) ReminderScheduler.schedule(context, type, true, hour, minute)
                    },
                    onHome = { onRequestHome {} },
                    onReset = {
                        focused = false
                        focusRunning = false
                        focusSessionActive = false
                        focusEndsAtMillis = 0L
                        remaining = 0
                        vm.reset()
                        context.getSharedPreferences("clearspace_profiles", Context.MODE_PRIVATE).edit().clear().apply()
                        homeCardPreferences.edit().clear().apply()
                        showWeatherCard = true; showStepsCard = true; showUsageCard = true
                        context.getSharedPreferences("namjera_steps", Context.MODE_PRIVATE).edit().clear().apply()
                        context.getSharedPreferences("namjera_progress_history", Context.MODE_PRIVATE).edit().clear().apply()
                        ReminderScheduler.schedule(context, ReminderType.MORNING, false, 8, 0)
                        ReminderScheduler.schedule(context, ReminderType.EVENING, false, 20, 30)
                    }
                )
            }
        }
    }
    if (weatherCityDialog) WeatherCityDialog(
        currentCity = prefs.weatherCity,
        onDismiss = { weatherCityDialog = false },
        onSave = { city ->
            vm.update { it.copy(weatherCity = city) }
            weatherCityDialog = false
        }
    )
    menuApp?.let { app ->
        AlertDialog(onDismissRequest = { menuApp = null }, title = { Text(app.label) },
            text = { Column {
                TextButton(onClick = { vm.update { p ->
                    val removing = app.id in p.favorites
                    p.copy(
                        favorites = if (removing) p.favorites - app.id else p.favorites + app.id,
                        hidden = p.hidden - app.id,
                        favoriteOrder = if (removing) p.favoriteOrder - app.id else p.favoriteOrder + app.id
                    )
                }; menuApp = null }) { Text(if (app.id in prefs.favorites) "Ukloni iz favorita" else "Dodaj u favorite") }
                TextButton(onClick = { vm.update { it.copy(hidden = it.hidden + app.id, favorites = it.favorites - app.id, favoriteOrder = it.favoriteOrder - app.id) }; menuApp = null }) { Text("Ascunde de pe ecran") }
                TextButton(onClick = { vm.update { p -> p.copy(pauseEnabled = if (app.id in p.pauseEnabled) p.pauseEnabled - app.id else p.pauseEnabled + app.id) }; menuApp = null }) { Text(if (app.id in prefs.pauseEnabled) "Dezactivează scurta pauză" else "Activează scurta pauză") }
                TextButton(onClick = { updateProfileApps { current -> if (app.id in current) current - app.id else current + app.id }; menuApp = null }) { Text(if (app.id in allowedForProfile) "Ukloni iz profila fokusa" else "Dozvoli u profilu fokusa") }
            } }, confirmButton = { TextButton(onClick = { menuApp = null }) { Text("Gata") } })
    }
    pauseReflection?.let { reason ->
        AlertDialog(
            onDismissRequest = { pauseReflection = null },
            title = { Text("Kratka provjera") },
            text = { Text("Prije otvaranja odabrao/la si: $reason. Jesi li uradio/la ono zbog čega si otvorio/la aplikaciju?") },
            confirmButton = {
                TextButton(onClick = { pauseReflection = null }) { Text("Da, gotovo") }
            },
            dismissButton = {
                TextButton(onClick = { pauseReflection = null }) { Text("Još mi treba vremena") }
            }
        )
    }
}

@Composable private fun Onboarding(onContinue: () -> Unit, onRequestHome: ((Boolean) -> Unit) -> Unit) {
    var homeNotSelected by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        Text("ClearSpace", fontSize = 42.sp, fontWeight = FontWeight.Light, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(24.dp))
        Text("Jednostavniji početni ekran", fontSize = 25.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))
        Text("ClearSpace može zamijeniti početni ekran Androida ako ga izabereš kao podrazumijevani Home launcher. Ne briše niti onemogućava tvoje aplikacije.", fontSize = 16.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(28.dp))
        Button(onClick = {
            homeNotSelected = false
            onRequestHome { accepted ->
                if (accepted) onContinue() else homeNotSelected = true
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("Postavi ClearSpace kao početni ekran") }
        if (homeNotSelected) {
            Text("ClearSpace nije izabran kao početni ekran. Možeš pokušati ponovo ili nastaviti bez promjene.", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        }
        TextButton(onClick = onContinue, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Nastavi bez promjene") }
    }
}

@Composable private fun HomeScreen(apps: List<LaunchableApp>, prefs: UserPreferences, focused: Boolean, focusRunning: Boolean, focusSessionActive: Boolean, focusReady: Boolean, profileApps: Map<String, Set<String>>, showWeatherCard: Boolean, showStepsCard: Boolean, showUsageCard: Boolean, usageAccessGranted: Boolean, todayUsage: String, weatherForecast: WeatherForecast?, weatherLoading: Boolean, weatherError: String?, onChooseWeatherCity: () -> Unit, stepsPermissionGranted: Boolean, stepSensorAvailable: Boolean, dailySteps: Int, onRequestStepsPermission: () -> Unit, onRequestUsageAccess: () -> Unit, onProfile: (String) -> Unit, onSearch: () -> Unit, onFocus: () -> Unit, onSettings: () -> Unit, onTap: (LaunchableApp) -> Unit, onLong: (LaunchableApp) -> Unit) {
    val now = remember { mutableStateOf(Date()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var profileMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now.value = Date()
                kotlinx.coroutines.delay(30_000)
            }
        }
    }
    val appsById = apps.associateBy { it.id }
    val profileAllowedApps = profileApps[prefs.activityProfile].orEmpty()
    val favs = favoriteIdsInOrder(prefs.favoriteOrder, prefs.favorites, apps.map { it.id })
        .mapNotNull(appsById::get)
        .filter { app ->
            app.id !in prefs.hidden && when {
                focused -> app.id in profileAllowedApps
                profileAllowedApps.isNotEmpty() -> app.id in profileAllowedApps
                else -> true
            }
        }
        .take(6)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ClearSpace", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Postavke") }
        }
        Text(SimpleDateFormat("HH:mm", Locale("bs", "BA")).format(now.value), fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Light)
        Text(SimpleDateFormat("EEEE, d. MMMM", Locale("bs", "BA")).format(now.value).replaceFirstChar { it.uppercase() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        val profileLabel = activityProfileLabel(prefs.activityProfile)
        Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Surface(Modifier.fillMaxWidth().clickable { profileMenuOpen = true }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.height(48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(activityProfileIcon(prefs.activityProfile), contentDescription = null)
                    Text(profileLabel, modifier = Modifier.weight(1f).padding(start = 10.dp), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Promijeni aktivnost")
                }
            }
            DropdownMenu(expanded = profileMenuOpen, onDismissRequest = { profileMenuOpen = false }) {
                DropdownMenuItem(text = { Text("Profil biraš ručno", style = MaterialTheme.typography.labelSmall) }, enabled = false, onClick = {})
                HorizontalDivider()
                listOf("work", "home", "training", "sleep").forEach { profile ->
                    DropdownMenuItem(
                        text = { Text(activityProfileLabel(profile)) },
                        leadingIcon = { Icon(activityProfileIcon(profile), contentDescription = null) },
                        onClick = { onProfile(profile); profileMenuOpen = false }
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Postavi trajanje i aplikacije") }, onClick = { profileMenuOpen = false; onFocus() })
            }
        }
        Text("Važno za ovaj trenutak", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
        if (favs.isEmpty()) {
            Text("Dodaj važne aplikacije", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onSearch() }.padding(vertical = 10.dp))
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                favs.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { AppTile(it, onTap = { onTap(it) }, onLong = { onLong(it) }) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSearch, modifier = Modifier.weight(1f).height(46.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Icon(Icons.Default.Search, contentDescription = null); Spacer(Modifier.width(5.dp)); Text("Aplikacije", maxLines = 1) }
            Button(onClick = onFocus, enabled = focusReady, modifier = Modifier.weight(1f).height(46.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(when { focusRunning -> "Fokus u toku"; focusSessionActive -> "Nastavi fokus"; else -> "Pokreni fokus" }, maxLines = 1)
            }
        }
        Spacer(Modifier.height(4.dp))
        if (showWeatherCard) HomeWeatherCard(city = prefs.weatherCity, forecast = weatherForecast, loading = weatherLoading, error = weatherError, onChooseCity = onChooseWeatherCity)
        if (showStepsCard || showUsageCard) HomeStatsRow(permissionGranted = stepsPermissionGranted, sensorAvailable = stepSensorAvailable, steps = dailySteps, usageAccessGranted = usageAccessGranted, todayUsage = todayUsage, showSteps = showStepsCard, showUsage = showUsageCard, onRequestStepsPermission = onRequestStepsPermission, onRequestUsageAccess = onRequestUsageAccess)
    }
}

@Composable private fun HomeWeatherCard(city: String, forecast: WeatherForecast?, loading: Boolean, error: String?, onChooseCity: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Prognoza", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                    Text(
                        when {
                            forecast != null -> "${forecast.city} · ${forecast.currentCelsius}°"
                            city.isBlank() -> "Odaberi grad za prognozu"
                            loading -> "Učitavam prognozu…"
                            error != null -> error
                            else -> city
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
                TextButton(onClick = onChooseCity, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (city.isBlank()) "Grad" else "Promijeni", maxLines = 1)
                }
            }
            if (forecast != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    forecast.days.forEachIndexed { index, day ->
                        val label = when (index) {
                            0 -> "Danas"
                            1 -> "Sutra"
                            else -> day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("bs-BA")).replaceFirstChar { it.uppercase() }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text("${day.highCelsius}° / ${day.lowCelsius}°", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun HomeStatsRow(
    permissionGranted: Boolean,
    sensorAvailable: Boolean,
    steps: Int,
    usageAccessGranted: Boolean,
    todayUsage: String,
    showSteps: Boolean,
    showUsage: Boolean,
    onRequestStepsPermission: () -> Unit,
    onRequestUsageAccess: () -> Unit
) {
    var explainUsageAccess by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val cardWeight = if (showSteps && showUsage) 1f else 2f
        if (showSteps) {
        Surface(
            Modifier.weight(cardWeight).heightIn(min = 68.dp).clickable { if (!permissionGranted) onRequestStepsPermission() },
            shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                Text("Koraci danas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(when { !permissionGranted -> "Dozvoli"; !sensorAvailable -> "Nema senzora"; else -> java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("bs-BA")).format(steps) }, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
        }
        if (showUsage) {
        Surface(
            Modifier.weight(cardWeight).heightIn(min = 68.dp).clickable { if (!usageAccessGranted) explainUsageAccess = true },
            shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                Text("Izmjereno korištenje", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                Text(if (usageAccessGranted) todayUsage else "Uključi pristup", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
        }
        }
    }
    if (explainUsageAccess) AlertDialog(
        onDismissRequest = { explainUsageAccess = false },
        title = { Text("Pristup vremenu korištenja") },
        text = { Text("ClearSpace traži Androidov pristup statistici korištenja da bi prikazao izmjereno vrijeme u aplikacijama. Podaci se čitaju i prikazuju na ovom uređaju; ClearSpace ne šalje historiju korištenja.") },
        confirmButton = { TextButton(onClick = { explainUsageAccess = false; onRequestUsageAccess() }) { Text("Nastavi") } },
        dismissButton = { TextButton(onClick = { explainUsageAccess = false }) { Text("Odustani") } }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun WeatherCard(city: String, forecast: WeatherForecast?, loading: Boolean, error: String?, onChooseCity: () -> Unit, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Vremenska prognoza", fontWeight = FontWeight.Medium)
                TextButton(onClick = onChooseCity) { Text(if (city.isBlank()) "Odaberi grad" else "Promijeni grad") }
            }
            when {
                forecast != null -> {
                    Text(
                        listOf(forecast.city, forecast.country).filter { it.isNotBlank() }.joinToString(", "),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${forecast.currentCelsius}°", fontSize = 38.sp, fontWeight = FontWeight.Light)
                        Spacer(Modifier.width(12.dp))
                        Text(weatherDescription(forecast.currentWeatherCode), fontSize = 16.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        forecast.days.forEachIndexed { index, day ->
                            val dayName = when (index) {
                                0 -> "Danas"
                                1 -> "Sutra"
                                else -> day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.forLanguageTag("bs-BA")).replaceFirstChar { it.uppercase() }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(dayName, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                                Text(weatherDescription(day.weatherCode), style = MaterialTheme.typography.bodySmall, minLines = 2, maxLines = 2)
                                Text("${day.highCelsius}° / ${day.lowCelsius}°", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                                day.precipitationChance?.let { Text("Kiša $it%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall) }
                            }
                        }
                    }
                    if (loading) Text("Osvježavam prognozu…", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                }
                loading -> Text("Učitavam prognozu…", color = MaterialTheme.colorScheme.primary)
                error != null -> Text(error, color = MaterialTheme.colorScheme.primary)
                city.isBlank() -> Text("Izaberi grad da vidiš današnje i naredne dvije prognoze.", color = MaterialTheme.colorScheme.primary)
                else -> Text("Prognoza će se prikazati kada se učita.", color = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Prognoza: ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text("Open-Meteo.com", modifier = Modifier.clickable { runCatching { uriHandler.openUri("https://open-meteo.com/") } }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text(" · Mjesta: ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text("GeoNames", modifier = Modifier.clickable { runCatching { uriHandler.openUri("https://www.geonames.org/") } }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable private fun WeatherCityDialog(currentCity: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var city by remember(currentCity) { mutableStateOf(currentCity) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Prognoza za grad") },
        text = {
            Column {
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("Grad") },
                    placeholder = { Text("Sarajevo, Bosna i Hercegovina") },
                    singleLine = true
                )
                Text("Naziv grada se šalje servisu Open-Meteo radi pronalaska prognoze.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(city.trim()) }, enabled = city.trim().length >= 2 || (city.isBlank() && currentCity.isNotBlank())) {
                Text(if (city.isBlank() && currentCity.isNotBlank()) "Ukloni grad" else "Sačuvaj")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Odustani") } }
    )
}

@Composable private fun StepCounterCard(permissionGranted: Boolean, sensorAvailable: Boolean, steps: Int, onRequestPermission: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Koraci danas", fontWeight = FontWeight.Medium)
                when {
                    !permissionGranted -> Text("Uključi dozvolu da ClearSpace može čitati senzor koraka.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    !sensorAvailable -> Text("Ovaj uređaj nema dostupan senzor koraka.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    else -> {
                        Text(java.text.NumberFormat.getIntegerInstance(Locale.forLanguageTag("bs-BA")).format(steps), fontSize = 30.sp, fontWeight = FontWeight.Light)
                        Text("Brojanje počinje kada se dozvola uključi.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            if (!permissionGranted) TextButton(onClick = onRequestPermission) { Text("Dozvoli") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun RowScope.AppTile(app: LaunchableApp, onTap: () -> Unit, onLong: () -> Unit) {
    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onTap, onLongClick = onLong).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(app, 38); Spacer(Modifier.height(3.dp)); Text(app.label, textAlign = TextAlign.Center, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2)
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun AppRow(app: LaunchableApp, onClick: () -> Unit, onLong: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).combinedClickable(onClick = onClick, onLongClick = onLong).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app, 40)
        Text(app.label, fontSize = 16.sp, modifier = Modifier.padding(start = 14.dp))
    }
}
@Composable private fun AppIcon(app: LaunchableApp, size: Int) {
    val bitmap = remember(app.id) { runCatching { val d = app.icon; val w = (d.intrinsicWidth.takeIf { it > 0 } ?: 96).coerceAtMost(192); val h = (d.intrinsicHeight.takeIf { it > 0 } ?: 96).coerceAtMost(192); Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, w, h); d.draw(Canvas(b)) }.asImageBitmap() }.getOrNull() }
    if (bitmap != null) Image(bitmap, contentDescription = "Ikona aplikacije ${app.label}", modifier = Modifier.size(size.dp).clip(RoundedCornerShape(14.dp))) else Box(Modifier.size(size.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = .15f), CircleShape), Alignment.Center) { Text(app.label.take(1), color = MaterialTheme.colorScheme.primary) }
}

@Composable private fun AppList(apps: List<LaunchableApp>, query: String, onQuery: (String) -> Unit, prefs: UserPreferences, focused: Boolean, onBack: () -> Unit, onTap: (LaunchableApp) -> Unit, onFavorite: (LaunchableApp) -> Unit, onAllowed: (LaunchableApp) -> Unit, onPause: (LaunchableApp) -> Unit, onHide: (LaunchableApp) -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp)) {
        Header("Aplikacije", onBack)
        Text("Pauza pri otvaranju", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
        Text("Pauza se aktivira samo kada aplikaciju pokreneš iz ClearSpacea. Linkovi, obavijesti i drugi launcheri je mogu zaobići.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth().padding(bottom = 12.dp), placeholder = { Text("Pretraži aplikacije") }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) })
        if (apps.isEmpty()) Text(if (query.isBlank()) "Nema dostupnih aplikacija." else "Nema rezultata pretrage.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
        LazyColumn { items(apps, key = { it.id }) { app ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { onTap(app) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 42)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(app.label)
                        if (app.id in prefs.pauseEnabled) Text("Pauza pri otvaranju", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { if (focused) onAllowed(app) else onFavorite(app) }) { Text(if (focused) { if (app.id in prefs.focusAllowed) "Dozvoljena" else "Dozvoli" } else { if (app.id in prefs.favorites) "Izabrana" else "Izaberi" }) }
                    if (!focused) Row {
                        TextButton(onClick = { onPause(app) }) { Text(if (app.id in prefs.pauseEnabled) "Pauza ✓" else "Pauza") }
                        TextButton(onClick = { onHide(app) }) { Text(if (app.id in prefs.hidden) "Sakrivena" else "Sakrij") }
                    }
                    if (!focused) TextButton(onClick = { onAllowed(app) }) { Text(if (app.id in prefs.focusAllowed) "Fokus ✓" else "Dozvoli u fokusu") }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = .15f))
        } }
    }
}

@Composable private fun PauseScreen(onContinue: (String) -> Unit, onReturn: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var selected by remember { mutableStateOf("Samo provjeriti") }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(190.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Text("Udahni", fontSize = 28.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(34.dp))
        Text("Nastavi?", fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
        Text("Zastani na trenutak. Da li ovo zaista želiš otvoriti sada?", modifier = Modifier.padding(top = 8.dp, bottom = 24.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
        listOf("Odgovoriti na poruku", "Pogledati određeni video", "Samo provjeriti").forEach { choice ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(12.dp)).background(if (selected == choice) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable { selected = choice }.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected == choice, onClick = { selected = choice }); Text(choice, modifier = Modifier.padding(start = 6.dp), fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(onClick = { onContinue(selected) }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("Otvori na 10 min") }
        OutlinedButton(onClick = onReturn, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp)) { Text("Vrati se") }
        Text("Uz dozvolu za obavijesti, nakon oko 10 minuta dobit ćeš podsjetnik za povratak. ClearSpace ne može automatski zatvoriti aplikaciju. Pauza se prikazuje pri otvaranju iz ClearSpacea; linkovi, obavijesti i drugi launcher je mogu zaobići.", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp), textAlign = TextAlign.Center)
    }
}

private fun activityProfileLabel(profile: String) = when (profile) {
    "home" -> "Kuća"
    "training" -> "Trening"
    "sleep" -> "Spavanje"
    else -> "Rad"
}

@Composable private fun activityProfileIcon(profile: String) = when (profile) {
    "home" -> Icons.Default.Home
    "training" -> Icons.Default.FitnessCenter
    "sleep" -> Icons.Default.Bedtime
    else -> Icons.Default.WorkOutline
}

@Composable private fun FocusSetupScreen(
    selectedProfile: String,
    selectedDuration: Int,
    allowedAppsCount: Int,
    onBack: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onChooseApps: () -> Unit,
    onStart: (Int) -> Unit
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Header("Fokus", onBack)
        Text("Vrijeme za sebe", fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        Text("Manje ometanja, više fokusa na ono što ti je važno.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        Text("Profil biraš ručno; ne mijenja se automatski.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(20.dp))
        listOf("work", "home", "training", "sleep").forEach { profile ->
            val selected = profile == selectedProfile
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f))
                .clickable { onSelectProfile(profile) }.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(activityProfileIcon(profile), contentDescription = null)
                Text(activityProfileLabel(profile), modifier = Modifier.weight(1f).padding(start = 12.dp), fontSize = 17.sp)
                if (selected) Text("✓", color = MaterialTheme.colorScheme.primary, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Dozvoljene aplikacije u fokusu", fontWeight = FontWeight.Medium)
        Text("$allowedAppsCount aplikacija", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
        TextButton(onClick = onChooseApps, modifier = Modifier.align(Alignment.Start)) { Text("Izaberi aplikacije") }
        Spacer(Modifier.height(8.dp))
        Text("Trajanje", fontWeight = FontWeight.Medium)
        listOf(15, 25, 45, 60).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { duration ->
                    FilterChip(
                        selected = selectedDuration == duration,
                        onClick = { onSelectDuration(duration) },
                        label = { Text("$duration min") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = { onStart(selectedDuration) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Pokreni fokus · $selectedDuration min")
        }
    }
}

@Composable private fun FocusScreen(
    remaining: Int,
    sessionActive: Boolean,
    isRunning: Boolean,
    apps: List<LaunchableApp>,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onTap: (LaunchableApp) -> Unit
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        Header("Fokus", onBack)
        Spacer(Modifier.height(28.dp))
        Text("Tvoje vrijeme za ono što je važno.", color = MaterialTheme.colorScheme.primary)
        Text("%02d:%02d".format(remaining / 60, remaining % 60), fontSize = 54.sp, fontWeight = FontWeight.Light)
        if (remaining == 0) {
            Text("Sesija je završena. Lijepo je što si odvojio/la ovo vrijeme.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        } else if (sessionActive && !isRunning) {
            Text("Sesija je pauzirana.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text("Dozvoljene aplikacije", fontWeight = FontWeight.Medium)
        if (apps.isEmpty()) {
            Text("Izaberi aplikacije koje želiš koristiti tokom fokusa.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
            Spacer(Modifier.weight(1f))
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(apps, key = { it.id }) { app ->
                    AppRow(app, { onTap(app) }, {})
                    HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = .15f))
                }
            }
        }
        if (sessionActive && remaining > 0) {
            OutlinedButton(
                onClick = if (isRunning) onPause else onResume,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(if (isRunning) "Pauziraj sesiju" else "Nastavi sesiju") }
            TextButton(onClick = onFinish, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Završi sesiju") }
        } else {
            Button(onClick = onFinish, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Gotovo") }
        }
    }
}

@Composable private fun ReflectionScreen(
    savedAnswer: String,
    savedTomorrowIntention: String,
    onBack: () -> Unit,
    onSave: (String, String) -> Unit
) {
    BackHandler(onBack = onBack)
    var answer by remember(savedAnswer) { mutableStateOf(savedAnswer) }
    var tomorrowIntention by remember(savedTomorrowIntention) { mutableStateOf(savedTomorrowIntention) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
    ) {
        Header("Večernji osvrt", onBack)
        Spacer(Modifier.height(24.dp))
        Text("Kako je prošao dan?", fontSize = 26.sp, fontWeight = FontWeight.Medium)
        Text("Jesi li danas uradio/la ono što ti je bilo važno?", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(20.dp))
        listOf("Da", "Djelimično", "Još ne").forEach { choice ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (answer == choice) MaterialTheme.colorScheme.primary.copy(alpha = .16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .4f))
                    .clickable { answer = choice }
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = answer == choice, onClick = { answer = choice })
                Text(choice, modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = tomorrowIntention,
            onValueChange = { tomorrowIntention = it },
            label = { Text("Namjera za sutra") },
            placeholder = { Text("Šta želiš imati na umu?") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            shape = RoundedCornerShape(16.dp)
        )
        Text("Ostat će na ovom uređaju i sutra će postati tvoja dnevna namjera.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { onSave(answer, tomorrowIntention) },
            enabled = answer.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) { Text("Sačuvaj osvrt") }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable private fun FavoriteOrderScreen(apps: List<LaunchableApp>, order: List<String>, onBack: () -> Unit, onMove: (String, Int) -> Unit) {
    BackHandler(onBack = onBack)
    val appsById = apps.associateBy { it.id }
    val orderedApps = favoriteIdsInOrder(order, appsById.keys).mapNotNull(appsById::get)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Header("Redoslijed favorita", onBack)
        Text("Prvih šest favorita prikazuje se na početnom ekranu.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 12.dp))
        if (orderedApps.isEmpty()) {
            Text("Još nema favorita. Dodaj aplikacije iz pretrage.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
        } else {
            LazyColumn {
                items(orderedApps, key = { it.id }) { app ->
                    val index = orderedApps.indexOfFirst { it.id == app.id }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 40)
                        Text(app.label, modifier = Modifier.weight(1f).padding(start = 12.dp), fontSize = 16.sp)
                        IconButton(onClick = { onMove(app.id, -1) }, enabled = index > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Pomjeri ${app.label} gore")
                        }
                        IconButton(onClick = { onMove(app.id, 1) }, enabled = index < orderedApps.lastIndex) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Pomjeri ${app.label} dolje")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = .15f))
                }
            }
        }
    }
}

@Composable private fun SettingsScreen(prefs: UserPreferences, onBack: () -> Unit, onProgress: () -> Unit, onReflection: () -> Unit, showWeatherCard: Boolean, showStepsCard: Boolean, showUsageCard: Boolean, onShowWeatherCard: (Boolean) -> Unit, onShowStepsCard: (Boolean) -> Unit, onShowUsageCard: (Boolean) -> Unit, onRequestUsageAccess: () -> Unit, onLayout: (String) -> Unit, onApps: () -> Unit, onFavoriteOrder: () -> Unit, onTheme: (String) -> Unit, onAppearance: (String) -> Unit, onReminderEnabled: (ReminderType, Boolean) -> Unit, onReminderTime: (ReminderType, Int, Int) -> Unit, onHome: () -> Unit, onReset: () -> Unit) {
    var confirmReset by remember { mutableStateOf(false) }
    BackHandler(enabled = !confirmReset, onBack = onBack)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Header("Postavke", onBack); Spacer(Modifier.height(24.dp)); Text("Prikaz aplikacija", fontWeight = FontWeight.Medium)
        Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(prefs.layout == "icons", { onLayout("icons") }); Text("Ikone"); Spacer(Modifier.width(20.dp)); RadioButton(prefs.layout == "text", { onLayout("text") }); Text("Samo tekst") }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Kartice početnog ekrana", fontWeight = FontWeight.Medium)
        Text("Sakrij podatke koje ne želiš redovno provjeravati.", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        SettingsSwitchRow("Vremenska prognoza", showWeatherCard, onShowWeatherCard)
        SettingsSwitchRow("Koraci", showStepsCard, onShowStepsCard)
        SettingsSwitchRow("Izmjereno korištenje", showUsageCard, onShowUsageCard)
        Text("Privatnost korištenja", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 8.dp))
        Text("Android posebno traži tvoju dozvolu za statistiku korištenja. ClearSpace je koristi samo za prikaz izmjerenog vremena na uređaju i ne šalje historiju korištenja.", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        TextButton(onClick = onRequestUsageAccess) { Text("Postavke pristupa korištenju") }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Izgled", fontWeight = FontWeight.Medium)
        listOf("system" to "Sistem", "light" to "Svijetla", "dark" to "Tamna").forEach { (id, label) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .clickable { onAppearance(id) }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = prefs.appearance == id, onClick = { onAppearance(id) })
                Text(label, modifier = Modifier.padding(start = 8.dp))
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Zemljane teme", fontWeight = FontWeight.Medium)
        Text("Izaberi boje koje ti najviše odgovaraju.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        EarthThemes.forEach { theme ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
                    .clickable { onTheme(theme.id) }.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = prefs.theme == theme.id, onClick = { onTheme(theme.id) })
                Box(Modifier.padding(start = 8.dp).size(24.dp).clip(CircleShape).background(theme.lightPrimary))
                Text(theme.label, modifier = Modifier.padding(start = 12.dp), fontSize = 16.sp)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Podsjetnici", fontWeight = FontWeight.Medium)
        Text("Uključi samo one obavijesti koje želiš primati.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        ReminderSetting(
            title = "Jutarnja namjera",
            description = "Podsjetnik da zapišeš šta ti je danas važno.",
            enabled = prefs.morningReminderEnabled,
            hour = prefs.morningReminderHour,
            minute = prefs.morningReminderMinute,
            onEnabledChange = { onReminderEnabled(ReminderType.MORNING, it) },
            onTimeChange = { hour, minute -> onReminderTime(ReminderType.MORNING, hour, minute) }
        )
        ReminderSetting(
            title = "Večernji osvrt",
            description = "Podsjetnik da na kratko zastaneš i osvrneš se na dan.",
            enabled = prefs.eveningReminderEnabled,
            hour = prefs.eveningReminderHour,
            minute = prefs.eveningReminderMinute,
            onEnabledChange = { onReminderEnabled(ReminderType.EVENING, it) },
            onTimeChange = { hour, minute -> onReminderTime(ReminderType.EVENING, hour, minute) }
        )
        Text("Android može prikazati podsjetnik s manjim kašnjenjem radi uštede baterije.", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        TextButton(onClick = onApps) { Text("Izaberi aplikacije i pauzu") }
        TextButton(onClick = onFavoriteOrder) { Text("Poredaj favorite") }
        TextButton(onClick = onProgress) { Text("Pregled sedmice") }
        TextButton(onClick = onReflection) { Text("Večernji osvrt") }
        Text("Promjena početnog ekrana", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 18.dp))
        Text("Namjeru možeš promijeniti ili ukloniti kao podrazumijevani Home launcher u Android postavkama početnih aplikacija.", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Otvori postavke početnog ekrana") }
        TextButton(onClick = { confirmReset = true }, modifier = Modifier.padding(top = 18.dp)) { Text("Resetuj lokalne postavke") }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("Resetovati postavke?") }, text = { Text("Izbrisaće se lokalne postavke, namjera i podsjetnici sa ovog uređaja.") }, confirmButton = { TextButton(onClick = { onReset(); confirmReset = false }) { Text("Resetuj") } }, dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Odustani") } })
}

@Composable private fun SettingsSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable private fun ReminderSetting(
    title: String,
    description: String,
    enabled: Boolean,
    hour: Int,
    minute: Int,
    onEnabledChange: (Boolean) -> Unit,
    onTimeChange: (Int, Int) -> Unit
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(description, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
            Switch(checked = enabled, onCheckedChange = onEnabledChange)
        }
        TextButton(
            onClick = {
                TimePickerDialog(
                    context,
                    { _, selectedHour, selectedMinute -> onTimeChange(selectedHour, selectedMinute) },
                    hour,
                    minute,
                    android.text.format.DateFormat.is24HourFormat(context)
                ).show()
            }
        ) { Text("Vrijeme: %02d:%02d".format(hour, minute)) }
    }
}

@Composable internal fun Header(title: String, onBack: () -> Unit) { Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Nazad") }; Text(title, fontSize = 22.sp, fontWeight = FontWeight.Medium) } }
