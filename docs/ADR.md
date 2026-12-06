# Decisions

1. Health Connect only, no Bluetooth. User chose Zepp to Health Connect so Zepp keeps working. Trade: HRV, skin temperature and breathing may not arrive.
2. Health Connect owns raw records; Room owns derived daily rows and status. Each sync recomputes whole days from records and upserts by day, so re-syncing cannot double count.
3. Sync on app open and manual refresh only. Trade: data can be stale until the app opens. Saves battery and avoids background restrictions.
4. Illness check uses median and MAD baselines, skips flagged nights, and stays quiet while learning. Trade: slower to warn, fewer false alarms.
5. Local error log only, no Crashlytics. User asked for no network upload. Trade: bugs reach us only if he shares the log.
6. Single module, MVVM (one ViewModel), Room, plain functions for scores. No extra layers.
