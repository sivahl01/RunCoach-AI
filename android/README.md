# RunCoach AI – Android / Health Connect companion

This is the first native Android integration layer for Android phones, including Motorola devices paired with Galaxy Watch.

## What this stage does
- Checks whether Health Connect is available.
- Requests user-approved read access for workout sessions and supported metrics.
- Reads and lists exercise sessions from the last 90 days.
- Keeps the existing Garmin web workflow unchanged.

## Important current limitation
This is an integration scaffold, not the finished sync feature. It currently reads workout-session records locally on the Android device. It does **not yet upload workouts to Firebase**, and it does not yet merge the results into the GitHub Pages dashboard. Firebase account linking and secure per-user upload are the next implementation stage.

## Build
Open the `android/` directory in Android Studio, allow Gradle sync, then run the `app` configuration on an Android device with Health Connect installed.

The app uses Health Connect Jetpack client 1.1.0. Permissions are requested at runtime; users can deny or revoke them.

## Galaxy Watch setup
1. Pair Galaxy Watch with the Motorola phone using Samsung's supported Galaxy Wearable setup.
2. Install/open Samsung Health and allow the watch to finish syncing.
3. In Samsung Health settings, enable its Health Connect data-sharing options.
4. Install/open Health Connect and confirm Samsung Health appears as a data source.
5. Open RunCoach AI Android companion and grant the requested permissions.

Available record types depend on the watch, Samsung Health, Android version, and permissions. Do not assume VO2 max, cadence, or every running-dynamics field will be present for every workout.
