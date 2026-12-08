# Doomsday Commander

A read-only planning assistant for **Doomsday: Last Survivors**. It helps you decide what to upgrade, which heroes to invest in and how to spend resources. It is a standalone, mobile-friendly web app — it is **not** part of the Android APK in the parent folder.

> This is an unofficial planning tool. It does not control the game or guarantee optimal results.

## Run it

No build step and no dependencies. From this folder:

```bash
python3 -m http.server 3000
```

Then open <http://localhost:3000>. On a phone, open the host's LAN address instead.

## What it does

- **Dashboard** — top recommendation, HQ progress, resource shortfalls, shield / daily-reset / event countdowns and queue status.
- **Recommendations** — a ranked “what should I do next?” list. Each card shows the action, estimated cost, expected benefit, prerequisites, time, why it scored where it did, what to save instead and a confidence level.
- **Planner** — pin a long-term goal (next HQ, PvE, PvP defence, an Infantry/Rider/Hunter army, or an event) and get an ordered step list with costs. Mark steps done as you complete them.
- **Heroes** — compare up to three heroes side by side and see where fragments, XP and medals go furthest, with a warning naming the hero that receives less.
- **Resources** — editable resources, speedups, buildings, research, troops, queues and shield expiry.
- **Events** — enter the name, dates and scoring tags yourself; the app advises spend/save from *your* rules and never invents event rules.
- **Settings** — profile, goal, scoring weights, screenshot confirmation flow, export/import/reset/clear.

## Scoring model

`js/rules.js` is the editable rules module. Every candidate is scored on seven factors:

| Factor | Meaning |
|---|---|
| Goal progress | How much the action advances the selected goal |
| Resource efficiency | Cost relative to what you currently hold |
| Game benefit | Base value of the action type |
| Prerequisite value | Whether it unlocks or is blocked by something |
| Event timing | Active or upcoming events that score this action |
| Opportunity cost | What spending now takes away from later |
| Unlocks / blocks | Whether it is on the pinned path |

Weights depend on the goal and can be changed in **Settings → Scoring weights**. The recommendation list updates immediately, and every card exposes its factor breakdown under “Why this score”.

## Data and privacy

- Everything is stored in `localStorage` in your browser. No account, no server, no analytics.
- Screenshots you load are shown from memory only. They are never uploaded or saved.
- **Automatic OCR is not enabled in this MVP.** Screenshot import loads the image for reference, then asks you to type the values and tick a confirmation box. Values stay marked as needing confirmation until you confirm them.
- Export produces a JSON file you control. Import restores it. **Reset demo data** returns the sample profile; **Clear all data** empties everything.

## Honest limitations

- All game values shown are **demo estimates** labelled in the UI. The app does not claim to know Doomsday's real cost curve. Replace them with values from your game using **Edit cost**; your values are stored and used for scoring.
- Planner prerequisites are documented assumptions, not confirmed game rules — see “Planner assumptions” at the bottom of the planner.
- Hero PvE/PvP/utility ratings are user-entered 1–10 scores, not official stats.
- No game automation, taps, macros, emulators, packet inspection or anti-detection features of any kind.

## Files

- `index.html` — shell, navigation, disclaimer
- `styles.css` — dark responsive theme
- `js/data.js` — data model, reference lists, demo state, demo cost curve
- `js/rules.js` — scoring, recommendation, planner, hero and event rules
- `js/app.js` — rendering, forms, timers, import/export, local storage
