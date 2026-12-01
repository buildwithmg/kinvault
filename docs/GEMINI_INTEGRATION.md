# Kinvault × Gemini / Assistant integration

Your pasted brief was written for a business app (attendance, leave, quotations). Kinvault is a family document, money and vehicle vault,
so every example was mapped to what this app has. Nothing was replaced: the existing screens, ViewModel and Room database are reused.

## Architecture

```
Gemini / Assistant ─┐
Deep link (kinvault://…) ─┤
Launcher shortcut ─┤                      ┌─ NavState (one place that changes screens)
Notification tap ──┼─► MainActivity ─► IntentParser ─► AppIntent ─► IntentDispatcher ─┼─ KinService (queries / actions, no UI)
Widget (future) ───┤   (VIEW intent)                                  │              └─ Auth (biometric / PIN gate)
In-app buttons ────┘                                                  └─ sensitive? ─► authenticate() first
```

* **IntentParser** (`Intents.kt`) – one place that turns a URL into an `AppIntent`.
* **AppIntent** – sealed list of everything the app can be asked to do. Each has a `sensitive` flag.
* **IntentDispatcher** – one small handler per intent. Same handlers serve Gemini, links, notifications, widgets and future AI features.
* **NavState** – the single navigation state (tab, back stack, + panel, search text, answer dialog). The UI only reads it.
* **KinService** (`Services.kt`) – business operations with no UI: `alerts()`, `findPerson()`, `findVehicle()`, `searchDocs()`, `answer()`, `acknowledgeDeposit()`.
* **Auth** (`Auth.kt`) – `FragmentActivity.authenticate()` using AndroidX Biometric (fingerprint/face/PIN).
* **Shortcuts** (`Shortcuts.kt`) – publishes a dynamic shortcut per folder and vehicle so Assistant can resolve names.

Decisions: no Hilt (the project doesn't use it); the ViewModel stays for screens and `KinService` shares the same DAO, so there is no duplicated data logic.
The brief's attendance/leave/quotation/expense/approval items don't exist in Kinvault, so the equivalents are: leave → bills/recurring payments,
quotation/invoice → documents and cheques, customer/project → folders and vehicles, approve → acknowledge a cheque, expense → purchase.

## Folder structure

```
app/src/main/java/com/kinvault/app/
  Intents.kt     AppIntent, IntentParser, NavState, IntentDispatcher
  Services.kt    KinService
  Auth.kt        biometric gate
  Shortcuts.kt   dynamic shortcuts for Assistant
  MainActivity.kt  receives intents, renders NavState
app/src/main/res/xml/shortcuts.xml   static shortcuts + App Actions capabilities
app/src/main/res/values/strings.xml  labels and spoken aliases
```

## Deep links (scheme `kinvault://`)

| Link | Opens | Needs unlock from outside |
|---|---|---|
| `kinvault://home` | Home | no |
| `kinvault://docs` | Docs tab | no |
| `kinvault://person/<id or name>` (or `folder/…`) | a folder | yes |
| `kinvault://search?q=passport` | Docs search | yes |
| `kinvault://money[/accounts\|purchases\|upcoming\|cheques]` | Money tab | yes |
| `kinvault://vehicles`, `kinvault://vehicle/<id or name>` | vehicles / one vehicle | no |
| `kinvault://insights`, `expiring`, `logs`, `settings` | those screens | no |
| `kinvault://add/<fuel\|document\|folder\|bill\|cheque\|account\|purchase\|note\|vehicle\|battery\|tyre\|service\|carwash>` `?vehicle=Patrol` `?person=Me` | opens the + panel on that form, with the vehicle/folder preselected | bill, cheque, account, purchase |
| `kinvault://ask/<next-expiry\|expiring\|next-payment\|score\|mileage\|tyres\|battery>?name=Patrol` | shows a short text answer (no amounts or ID numbers) | no |
| `kinvault://deposit/<title>` | marks a cheque as received | yes |
| `kinvault://feature?feature=<free text>` | used by App Actions (see below) | depends on the target |

**Android App Links (https):** the parser already accepts `https://<your-domain>/<same paths>`. To enable them you need a domain you own:
add an `<intent-filter android:autoVerify="true">` with your host to `MainActivity` and host `/.well-known/assetlinks.json` with the app's SHA-256.
I did not add a placeholder domain because verification would fail.

## Manifest changes

* `MainActivity`: `launchMode="singleTop"`, a VIEW/BROWSABLE intent filter for `kinvault://`, and `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts"/>`.
* Dependencies: `androidx.biometric:biometric:1.1.0`, `androidx.core:core-google-shortcuts:1.1.0`.
* `MainActivity` now extends `FragmentActivity` (required by BiometricPrompt).

## App Actions (`shortcuts.xml`)

Capabilities declared: `OPEN_APP_FEATURE` (open a screen by name), `GET_THING` (search), `CREATE_THING` (start an add form).
Static shortcuts: Expiring, Insights, Upcoming bills, Log fuel. Dynamic shortcuts: one per folder and vehicle.

## Example Gemini commands (what each does)

* "Open Kinvault" → Home
* "Show expiring documents in Kinvault" → Expiring screen
* "Open Kinvault insights" → Insights
* "Show my upcoming bills in Kinvault" → Money › Upcoming (unlock first)
* "Search Kinvault for passport" → Docs search (unlock first)
* "Open the Patrol in Kinvault" → that vehicle
* "Add fuel in Kinvault" → + panel on the fuel form
* "Create a bill in Kinvault" → + panel on the bill form (unlock first)

Answer-style questions ("What's expiring?", "What's my mileage?") work through `kinvault://ask/...`, which App Actions can't trigger by itself yet;
use them from shortcuts, notifications, widgets or a future Gemini extension.

## Security

External requests that show or change private data (`sensitive = true`) call `authenticate()` first. If the user cancels, or the phone has no screen lock,
nothing happens and a message is shown. Internal taps are not re-authenticated. Add `sensitive = true` to any new `AppIntent` that should be gated.

## Testing

1. Install the APK, open once (this publishes shortcuts).
2. Deep links without Assistant:
   `adb shell am start -a android.intent.action.VIEW -d "kinvault://insights"`
   `adb shell am start -a android.intent.action.VIEW -d "kinvault://add/fuel"`
   `adb shell am start -a android.intent.action.VIEW -d "kinvault://ask/expiring"`
   `adb shell am start -a android.intent.action.VIEW -d "kinvault://money/upcoming"` (should prompt for unlock)
3. Long-press the app icon to see the static shortcuts.
4. Gemini/Assistant: App Actions only work for apps installed from Google Play (internal testing track is enough) and need the Google Assistant plugin
   for Android Studio (App Actions Test Tool) or Play Console to validate `shortcuts.xml`. Sideloaded builds can test deep links and shortcuts, but not voice.

## Future extensibility

* New action: add an `AppIntent`, a branch in `IntentParser`, a handler in `IntentDispatcher`, and (if needed) a `KinService` method. Every entry point gets it.
* Widgets / notifications: build a PendingIntent with the deep link; no other code needed.
* Server-backed features later: put them behind `KinService` so handlers don't change.
