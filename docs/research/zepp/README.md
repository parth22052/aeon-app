# Zepp research for Aeon

This collection combines Instinct’s static review of Zepp 10.11.1-play with [Aeon’s analysis of 10.11.2-play](https://github.com/parth22052/aeon-app/blob/09883ef60ec909c009276fb123b0aba6a13b24f2/docs/WEARABLE_RESEARCH.md). The December 2026 notes were edited for publication to remove private context and operational authentication details, reconcile permission counts and distinguish hypotheses from measured behavior.

Start with [the version comparison](07-version-reconciliation.md) for the movement findings and synthetic tests. Reports describe the reviewed builds only. The schema and symbol lists contain structural metadata, without user records.


| File | What it is |
|---|---|
| `01-rea-report.md` | The main report: anatomy, Health Connect bridge, notifications, diagnostics, algorithms, database, cloud scope, BLE, and what it changes for Aeon. |
| `02-build-spec.md` | What it takes to build a Zepp-class app: UI surface, data model, algorithms, BLE, cloud, and the honest ceiling. |
| `03-database-schema.txt` | 118 tables, 1,341 columns, full DDL as read from the app. |
| `04-native-symbols.txt` | Demangled symbol map of the five algorithm libraries. |
| `05-gadgetbridge-helio-strap.md` | Gadgetbridge against this specific strap: what works, what is broken, why, and considerations for source reuse. |
| `06-capability-inventory.md` | The strap's declared feature bitmap, the per-bit evidence, and why the authoritative list is the device's own runtime bitmap. |
| [07-version-reconciliation.md](07-version-reconciliation.md) | Compares the two versions, their permissions and export paths, and worked examples of late sync and midnight boundaries. |

## Implications for Aeon

- The movement source, observation window and last modification time matter when comparing totals.
- The 26 health write declarations indicate potential capabilities. Three additional write declarations belong to other Android categories.
- The Bluetooth inventory lists services and supported operations. No device key, characteristic values or authenticated feature bitmap are collected.
- Vendor score weights remain unverified. Aeon calculates its own metrics and should explain the inputs behind each result.
