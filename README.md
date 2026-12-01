# Kinvault

<p align="center"><img src="docs/design/kinvault-icon.png" width="120" alt="Kinvault icon"/></p>

**Kinvault** is a private, offline-first Android app that keeps a family's documents, money and vehicles in one place.
Everything is stored on the phone. There is no server and no account. Optional backup goes to a file you choose
(for example in Google Drive), so a second phone can stay in sync.

> Status: personal project, debug-signed APK. Not on the Play Store.

## What it does

### Documents
- Folders for each person (Me, Wife, Child by default; add more).
- Each ID (Emirates ID, passport, visa, driving licence, health insurance, tenancy contract, vaccination card and more) is a horizontal bar:
  **tap the left side to copy the number, tap the pencil on the right to edit.**
- Store issue and expiry dates, extra notes and an attached PDF or photo (copied into the app's private storage).
- Search across everything, an "Expiring documents" screen, and reminders before expiry (you choose how many days).

### Money
- Overview with spending by month (bar chart) and by category (donut), and what is due in the next 30 days.
- Accounts and cards (bank, credit, debit, cash, wallet, investment).
- Purchases, which can be linked to an account or a vehicle.
- **Upcoming:** recurring bills (monthly, every 2, 3 or 6 months, yearly) and one-off upcoming expenses.
  Log each payment with the period it covers; the card shows "paid up to" and "next due", and the payment is added to expenses.
  Example: rent every 3 months on a 12-month contract.
- **To collect:** security cheques and deposits. Tied to a contract's end date, they stay flagged until you press
  *Acknowledge received*, then move to Cleared.

### Vehicles
- Odometer, fuel log (amount and price per litre give litres automatically) and automatic mileage (km/L), full-tank to full-tank.
- Service reminders by odometer (engine oil, gear oil, filters, brake pads, coolant, AC and more) with quick presets.
- **Battery:** date changed, warranty end date and the bill attached for warranty claims; a "test it" reminder at 3 years.
- **Tyres:** date fitted, odometer, expected life (default 40,000 km), a rotation reminder every 10,000 km and an expected change date
  (whichever comes first: wear, from how much you drive, or age, 5 years in UAE heat).
- Car wash and other plans with the period paid and the next due date.
- Vehicle expenses also appear in the Money totals.
- Charts: mileage trend and running costs.

### Logs
A free-form place for anything else (Wi-Fi, memberships, warranties, policy numbers), with optional renewal dates.

### Home and Insights
- A deck of cards that auto-shuffles every 5 seconds: readiness score, needs attention, expired, next expiry, next payment, next service, mileage, overview.
  **No balances, amounts or ID numbers ever appear on Home**, so it is safe to show someone. Edit which cards show and their order.
- **Insights:** a readiness score out of 10 with a segmented ring, a bar per area, spending and mileage charts.
- A **launcher widget** with the same cards (tap to flip).

### Design
Lime and black with soft pastel accents, gradients and glass highlights. Springy animations: a bubble splash, a dark bottom bar with a raised **+** button that opens
a context-aware quick-add panel (what it offers depends on the screen you are on, and forms open inside the same panel).

### Backup and sync (no server)
Settings has a backup that writes one zip file (data plus attachments) to a location you pick with Android's file picker, for example Google Drive.
Install the app on another phone, point it at the same file, and they stay in sync (on app open and close, and every 6 hours).
If both phones changed, you choose which to keep. Drive's file-picker integration can lag a few minutes.

### Assistant and deep links
Deep links (`kinvault://docs`, `kinvault://vehicle/Patrol`, `kinvault://add/fuel` and more), Android App Actions in `shortcuts.xml`,
a central intent layer and a biometric/PIN gate for sensitive requests from outside the app.
See [docs/GEMINI_INTEGRATION.md](docs/GEMINI_INTEGRATION.md).

## Install
Download `Kinvault.apk` from the [latest release](../../releases/latest), copy it to an Android phone (8.0+) and open it.
You may need to allow "Install unknown apps" for your file manager or browser. It is debug-signed, so it will not auto-update;
installing a newer APK over it keeps your data.

## Build from source
Requirements: JDK 17 and the Android SDK (platform 34).

```bash
export JAVA_HOME=/path/to/jdk17
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

## Tech
Kotlin, Jetpack Compose (Material 3), Room (with migrations), WorkManager, AndroidX Biometric, Core Google Shortcuts.
Min SDK 26, target SDK 34. Single `AppViewModel`; alerts are computed in one place and shared by the UI, the daily reminder worker and the widget.

## Project layout
```
app/src/main/java/com/kinvault/app/
  MainActivity.kt   navigation, bottom bar, + panel, quick-add host
  Data.kt           Room entities, DAO, migrations, alert rules, tyre/battery/payment maths
  AppViewModel.kt   state and writes
  Docs/Money/Vehicle/Parts/Finance/Insights screens
  Deck.kt, Charts.kt, Splash.kt, Ui.kt   visuals and animation
  Backup.kt, Settings.kt                 serverless backup and sync
  Intents.kt, Services.kt, Auth.kt       deep links, App Actions, intent layer, biometric gate
  DeckWidget.kt     launcher widget
  Reminders.kt      daily expiry notifications
docs/               integration notes and design assets
```

## Privacy
Data never leaves the phone unless you set up the backup file. No analytics, no ads, no accounts.
The `INTERNET` permission exists only so Android can sync your chosen backup file through Drive.

## License
MIT, see [LICENSE](LICENSE). Bug reports and ideas are welcome in Issues and Discussions.

## Screenshots
Screenshots live in [docs/screenshots](docs/screenshots).
