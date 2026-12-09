# Decisions

1. Health Connect only, no Bluetooth. User chose Zepp to Health Connect so Zepp keeps working. Trade: HRV, skin temperature and breathing may not arrive.
2. Health Connect owns raw records; Room owns derived daily rows and status. Each sync recomputes whole days from records and upserts by day, so re-syncing cannot double count.
3. Sync on app open and manual refresh only. Trade: data can be stale until the app opens. Saves battery and avoids background restrictions.
4. Illness check uses median and MAD baselines, skips flagged nights, and stays quiet while learning. Trade: slower to warn, fewer false alarms.
5. Local error log only, no Crashlytics. User asked for no network upload. Trade: bugs reach us only if he shares the log.
6. Single module, MVVM (one ViewModel), Room, plain functions for scores. No extra layers.
7. First sync reads 30 days back, not 180. Health Connect caps reads before the first permission grant at 30 days unless the app declares READ_HEALTH_DATA_HISTORY, which Aeon does not. Thirty days still covers the 14-night illness baseline and the 21-day resting-HR trend. Trade: no long history on the first sync, and the code no longer claims one it cannot get.
8. Sample mode never invents a metric the app cannot read. Skin temperature stays null in sample rows because Zepp does not write it to Health Connect and the reader does not request the permission, so a seeded value would have been a fabricated health reading.
9. No sample numbers on a real launch. If Health Connect is empty the app shows the empty state with the cause and the fix, not seeded values with a label. Reason: a health number that is not the user's, on the first screen of a health app, does not survive a glance and costs trust at the moment trust is being decided. Sample data stays for the demo and screenshot path only, invoked explicitly. This overrides the original "sample-data mode when Health Connect has nothing yet" behaviour.
