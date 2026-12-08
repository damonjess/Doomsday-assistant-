# Doomsday Assistant

An Android companion app for the mobile game **Doomsday**. It reads the game screen with on-device OCR, remembers your heroes and Biochemical Beasts, and tells you which two heroes to run in the **Arena of Doom** — and can tap them for you.

Everything happens on the phone: no account, no server, no analytics.

## Features

- **Floating capture button** — a small overlay button; tap it on a game page and it grabs the screen, OCRs it with ML Kit, and saves what it found.
- **Hero capture** — detects hero profile, skills, talents and armaments pages and stores the parsed hero, stats and skill levels.
- **Beast capture** — detects Beast Info pages and stores Biochemical Beasts (type/terrain, rarity, level, tier, ATK/DEF/HP). Capturing the same beast again updates the existing record instead of duplicating it.
- **Arena of Doom pairing** — recommends the best 2-hero pair from the heroes you actually own, weighted by skill levels, and recommends which 2 Biochemical Beasts to pair (Leader/Support, type cycle Water → Fire → Grass → Water, Physical neutral).
- **Auto-select (optional)** — with the accessibility helper enabled, the floating button's **🎯 Auto-Select Best Pair** action taps the recommended heroes in-game. It only taps hero-name labels that are visible on the freshly captured screen; if a recommended hero is not on screen it tells you which one to scroll to. Confirming the formation is still your tap.
- **Auto-Play (optional)** — **▶ Auto-Play** reads the current screen, finds the next sensible button (Skip, Next, Attack, Collect, OK…) and taps it, repeating until you stop it or 30 minutes pass. It never taps a purchase or revive prompt: it stops and tells you what it saw.
- **Collect Everything (optional)** — **🎁 Collect Everything** taps every visible Collect/Claim/Receive button, rescans, and repeats for up to five passes.
- **Gem node finder** — **💎 Find Gem Nodes** scans the world map for gem-like crystal sprites and rings the candidates on screen for 15 seconds. **✖ Clear Map Markers** removes them early.
- **Doomsday Commander (native planner)** — a Compose dashboard, ranked recommendation engine, upgrade planner, hero advisor, resources, events and local-only settings, all stored on the device. No game control or automation.
- **Automation diagnostics** — **🧪 Automation Diagnostics** on the main screen shows the last captured frame's size, non-black percentage, age and whether it was produced after the last tap, the capture-versus-display size/rotation alignment with a safe tap test, the last OCR error/timeout and token list with boxes (first 100 on screen; every token in logcat), the planner's decision reason, the profile-page guard's verdict, the accessibility tap result and the last stop reason. Logs go to the `DoomsdayCapture` tag.
- **Test OCR (no taps)** — captures exactly one frame and lists every OCR token and bounding box. Use **🧪 Test OCR** in the floating menu while the game is visible, or the button in Diagnostics to test the current screen. Auto-Play and Collect Everything must be stopped first.

## Doomsday Commander (native planner)

The app includes a native, read-only planning screen: **🛡️ Doomsday Commander** on the main screen. It is built with Jetpack Compose and stores everything in app-private preferences — no account, no network, no game control.

- **Dashboard** — next best action with a transparent seven-factor score, pinned-plan next step, resource shortfalls against that step, shield/daily-reset/event/queue countdowns.
- **Recommendations** — ranked actions with cost, time, prerequisites, confidence, "save instead" advice and an expandable factor breakdown. Every cost can be replaced with your own value or marked unknown.
- **Planner** — pin Headquarters, PvE, PvP, an Infantry/Rider/Hunter army, or the next event; get an ordered step list with **Mark done**, costs and assumptions.
- **Heroes** — your 1–10 PvE/PvP/utility ratings, levels, skills, stars and fragments; investment advice with an explicit warning naming the hero that receives less, and a three-hero comparison table.
- **Resources** — food, wood, steel, gasoline, gems, stamina, speedups, shield, buildings, research, troops and queues; add, edit and delete each.
- **Events** — manual events with your own dates, scoring tags and notes; spend/save advice only from what you entered.
- **Settings** — profile and goal, editable scoring weights, screenshot import, JSON export/import, reset demo, clear all.
- **Screenshot import** — on-device ML Kit text recognition reads resource labels/numbers from a screenshot, then shows every parsed value for confirmation before applying. Nothing is uploaded.

Scoring and demo costs live in `app/src/main/java/com/damonjess/doomsdayassistant/commander/CommanderRules.kt` and `CommanderModels.kt`. Weights are editable in Settings; each action's cost is editable from its card.

## Install

1. Open the [latest release](https://github.com/damonjess/Doomsday-assistant-/releases/latest) and download `DoomsdayAssistant-<version>-debug.apk`.
2. Allow "install unknown apps" for your browser/file manager, then open the APK.
3. Grant the overlay permission (floating button) and allow screen capture when asked.
4. For auto-select only: **Arena of Doom → 🎯 Auto-Select: set up** and enable *Doomsday Assistant Auto-Select* in Accessibility settings.

The APK is debug-signed. CI creates a fresh debug signing key for each workflow run, so Android may refuse to install a new build over one from an earlier run. If you see "App not installed", uninstall the old version first — that erases hero captures and planner data stored on the phone — then install the new APK.

## Using it

- **Capture a hero:** open the hero's page in game, tap the floating button, wait for the toast. Repeat on the skills/talents/armaments pages.
- **Capture a beast:** open the beast's Beast Info page, tap the floating button. It is saved straight away.
- **Arena:** open **Arena of Doom** in the app to see the recommended pair, then in game open the floating button menu and choose **🎯 Auto-Select Best Pair**.
- **Armaments:** open the hero's Hero Armaments page and tap the button. The page is saved to the hero named on it, not to whichever Profile you reviewed last.
- **Auto-Play:** double-tap the button, choose **▶ Auto-Play**, and leave the game on the screen you want it to drive. Choose **⏹ Stop Auto-Play** (or long-press the button) to end it.
- **Collect Everything:** choose **🎁 Collect Everything** on a rewards screen.
- **Gem nodes:** on the world map choose **💎 Find Gem Nodes**, then check each numbered ring yourself.
- **Diagnose automation:** open **🧪 Automation Diagnostics** in the app. It shows whether frame capture worked (including whether the frame was produced after the last tap), whether the captured frame matches the display size and rotation, the last OCR token list, why the planner did or did not choose a button, whether the profile-page guard allowed the step, and whether the accessibility tap was accepted. For a game frame, use **🧪 Test OCR** from the floating menu (nothing is tapped), then return to Diagnostics. **Run tap alignment test** draws a magenta ring, taps it through the accessibility service and reports the offset between the tap, the ring's position in the captured frame and the targeted screen point; the ring overlay catches the tap, so nothing in the game is touched.
- **Logcat:** `adb logcat -c && adb logcat -s DoomsdayCapture` shows the same pipeline events live: capture attempts, bitmap dimensions/non-black %, OCR success/failure/timeout and tokens, planner reason, and tap result.

## Build from source

Requirements:

- **JetBrains Runtime 21 (JBR)** — `gradle/gradle-daemon-jvm.properties` pins a JetBrains 21 daemon JVM, so Temurin/OpenJDK will fail with *"Cannot find a Java installation ... JetBrains"*. Install a JBR 21 and point `JAVA_HOME` at it.
- **Android SDK** with `platforms;android-35` and `build-tools;35.0.0` (`ANDROID_HOME` or `local.properties`).
- Gradle is provided by the wrapper (8.10.2); no local Gradle install needed.

```bash
export JAVA_HOME=/path/to/jbr-21
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew test               # unit tests
```

App version lives in `app/build.gradle.kts` (`versionCode` / `versionName`).

## CI

`.github/workflows/main.yml` runs on every push/PR to `main`:

1. installs JetBrains Runtime 21 and the Android SDK (API 35),
2. runs the unit tests and builds the debug APK,
3. uploads the APK as a build artifact (30 days),
4. on pushes to `main`, refreshes the [latest release](https://github.com/damonjess/Doomsday-assistant-/releases/latest) with the new APK.

## Notes and limitations

- OCR accuracy depends on the game's UI scale and font; unusual resolutions can misread values.
- Auto-select only taps coordinates of hero names found in the screenshot, so it needs both recommended heroes visible and the game on the same screen/orientation as the capture.
- Auto-Play waits up to 700 ms after each tap for a frame produced by the new screen. If a rotated or resized device stops matching the capture, Diagnostics shows a capture/display mismatch and the tap test fails; restart the assistant to recreate the capture session.
- Game updates that move UI elements may require adjusting the crop regions in `ScreenRegionExtractor.kt`.
- Auto-Play only recognises a short list of button labels (Skip, Next, Attack, Battle, Challenge, Fight, Start, Deploy, March, Rally, Collect, Claim, Receive, OK, Confirm, Close). A screen with different wording stops the loop with a message instead of tapping blindly.
- Gem detection is colour-and-shape based, so the rings are candidates to check by eye. It works best at a medium or close zoom, and needs a rescan after the map is dragged.
- Stars are counted from the gold star row. If a device renders them in another colour they still have to be confirmed in the review form.

## Tech

Kotlin, Android Views + Jetpack Compose, MediaProjection screen capture, ML Kit text recognition, AccessibilityService for taps. `minSdk 26`, `targetSdk 35`.
