# ClearSpace

ClearSpace is an Android-only minimalist launcher built with Kotlin, Jetpack Compose, Material 3, and Preferences DataStore. It discovers apps through Android's `LauncherApps` API and stores favorites, hidden apps, activity-specific focus choices, pause choices, layout, themes, reminders, and daily intentions on the device. It also includes a homescreen intention widget, a three-day weather forecast, an optional step counter, and a seven-day progress view with voluntary pause returns and estimated time set aside.

## Run

Run `./gradlew installDebug` to build and install on a connected Android device, or open this folder in Android Studio and run the `app` configuration. The project uses Gradle 9.6.0, compile SDK 37.2 and target SDK 36, and supports Android 8.0/API 26 or newer. The first build needs the Gradle distribution and dependencies from Google Maven and Maven Central.

## Choose ClearSpace as Home

On first launch, select **Postavi ClearSpace kao početni ekran** and choose ClearSpace in Android's system Home role prompt. You can continue without changing the default launcher. Later, open **Postavke → Otvori postavke početnog ekrana** to review Android's Home app settings or select another launcher.

## MVP limitations

- The pause screen appears only when an app is tapped from inside ClearSpace. Apps opened through notifications, links, or another launcher do not pass through it. Choosing 10 minutes schedules an optional reminder (notification permission required); Android does not let a regular launcher close the other app on a timer.
- Focus profiles filter apps displayed inside ClearSpace. They do not block apps elsewhere on the phone, notifications, or system navigation.
- App visibility is limited to launcher activities declared through the manifest's narrow `MAIN`/`LAUNCHER` query. Installed apps without a launchable activity are not listed.
- Favorites are capped at six on the home screen. Hidden apps remain available in the full app list.
- Weather needs an internet connection. The city name is sent to Open-Meteo's geocoding service, and coordinates are used to request the forecast. Weather data is attributed to Open-Meteo and location results to GeoNames.
- Step counts use the device's `TYPE_STEP_COUNTER` sensor and require the user's Activity recognition permission on Android 10 or newer. Counts begin when access is enabled, depend on the device having that sensor, and may pause if Android stops ClearSpace.
- The progress view can read daily screen-time totals only after Usage access is enabled. Step, pause, and reflection history begins when ClearSpace records it; older days are not reconstructed.
- Preferences stay on this installation. ClearSpace has no account, backend, analytics, or ads; weather lookup is the only feature that sends data to an external service.

## Android declarations

The manifest declares `MAIN`/`HOME` and `MAIN`/`LAUNCHER` activity filters so Android can use ClearSpace as a launcher and display it in the app list. It declares one package-visibility query for `MAIN`/`LAUNCHER` activities, required to keep the launchable app list narrow. Weather uses `INTERNET`; step counting declares `ACTIVITY_RECOGNITION` and requests it only when the user enables the step counter. For the optional daily wellbeing total, it declares `PACKAGE_USAGE_STATS`; Android requires the user to enable “Usage access” for ClearSpace in Settings. ClearSpace reads the current day's foreground app totals for display only and does not save usage history.
