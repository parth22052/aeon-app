# Aeon
Zepp -> Health Connect -> Room -> UI/widgets. No BLE, no Zepp internals.
- data/: Room (daily_metrics, sync_status), HealthConnectReader, SampleData
- sync/: SyncWorker (periodic, writes status)
- domain/: Scores (pure Kotlin, unit tested; null/NotEnoughData instead of zeros)
- ui/: Compose shell + floating pill tab bar (icons are placeholders)
Not yet compiled: no Android SDK in the build environment. Open in Android Studio and run `./gradlew test`.
TODO: Glance widgets, permission request flow, skin temp read, 4 real screens, app name.
