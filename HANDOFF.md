# Pulse: Project Handoff (updated Dec 9, 2026, end of S02)

## UPDATE (end of S02, Dec 9 chat)
- S01 and S02 are done. The S02 build is green (Build tab: BUILD SUCCESSFUL). S02 has **not** been run on the phone: the user chose to skip phone tests until after S04 because testing is slow. The first real phone run (which also checks S02 and S03) happens at S04. `[DECIDED]`
- `s02` commit and tag: the user was told to commit, tag and push. Confirm with `git log --oneline`. `[ASSUMED]`
- Project: ~/AndroidStudioProjects/PulseMusicPlayer. Package `com.example.pulse_music_player`. minSdk 26. Template: AGP 9.5.3, Kotlin 2.2.10, compileSdk/targetSdk 37.
- Versions in libs.versions.toml: Media3 1.10.1, DataStore 1.2.1, WorkManager 2.11.2. The seven S01 permissions are in the manifest.
- Phone Android version: Android 17 `[DECIDED]`. Do not ask again.
- Room and KSP are not added yet. S03 adds them, using versions checked against libs.versions.toml and the template's Kotlin version.
- S02 file map (paths under `app/src/main/java/com/example/pulse_music_player/`):
    - New: `ui/MainScaffold.kt`, `ui/PlaceholderScreen.kt`, `ui/nav/PulseNavHost.kt`.
    - Modified: `MainActivity.kt`, `ui/theme/Theme.kt`.
    - Unchanged: `PulseApp.kt`, manifest, Gradle files. `ui/theme/Color.kt` and `Type.kt` are unused template files.
- S02 public signatures: `enum PulseTab(label: String, glyph: String)` (Library, Playlists, Events, Settings); `PulseNavHost(selected: PulseTab, modifier)`; `PlaceholderScreen(title, hint, modifier)`; `MainScaffold()` with a private `MiniPlayerStub()` that S07 replaces; `PulseTheme(darkTheme, dynamicColor)` (dynamic color on Android 12+, default Material typography). Tab selection is a `rememberSaveable` Int. There is no navigation-compose dependency.
- Known environment quirks:
    - `androidx.compose.material.icons` does not resolve in the template, so tab icons are text glyphs. Real icons need a Gradle dependency: a separate small task, after checking libs.versions.toml.
    - Android Studio's Problems tab shows red `java.io.Serializable` errors even when the build is green (stale IDE analysis, cause not confirmed). Trust the Build tab. `Enum.entries` compiles fine.
    - The user had trouble placing files in the right folders. In every code session, give the full folder path per file and say: right-click the folder, New, Kotlin Class/File, select all, paste.
- Reading the repo: only the repo root could be fetched by the AI; subfolder URLs (`/tree/main/app`) were blocked. Do not count on reading code from GitHub. At the start of S03, ask the user to paste `gradle/libs.versions.toml`, `app/build.gradle.kts`, `PulseApp.kt` and `AndroidManifest.xml`.
- Next session: S03 (database v1, Room and KSP). Do not ask about the Android version again.

---

## 0. Instructions for the AI reading this

1. **Do not restart planning.** The plan is set. Continue from Section 9 (session plan). Start at S03 unless the user says otherwise. S01 and S02 are done (see the UPDATE block at the top).
2. **Respect the tags.** `[DECIDED]` = confirmed by the user. `[ASSUMED]` = assumed and not contradicted; confirm if it matters. `[OPEN]` = unresolved; ask one question at a time.
3. **You cannot build or run the app.** Write code as **complete files** the user pastes into Android Studio, builds, and tests on a real phone. The user reports results back.
4. **Standing rule for code replies:** list every file as **new**, **modified**, or **unchanged**. Max about 5 files and about 600 lines per session. If a task is bigger, split it and say so.
5. **Complete files only.** No diffs, no "rest unchanged" placeholders.
6. **Do not invent library versions or APIs.** Use what the user's template and `libs.versions.toml` contain. If unsure about an API, say so and choose the conservative option.
7. **Be honest about risk.** Flag hard parts early and propose the documented fallback.
8. **Keep the scope.** New ideas go to the post-New-Year list (Section 5.3) unless the user swaps something in.
9. **Never ask more than one question per reply.**
10. **Account and restriction boundaries.** Do not sign in to any account on the user's behalf, do not handle or request passwords or API keys, and do not help get around school or device restrictions. Suggest the user do sign-ins and key creation themselves on a device they are allowed to use.
11. **Keep replies short.** The user has limited AI usage and limited time. Prefer one focused deliverable per reply.
12. **Folder paths and file placement.** For every file, give the full folder path and state whether it is new, modified or unchanged. The user pastes files into Android Studio by hand.

---

## 1. Project snapshot

- **App:** Pulse. Personal project, not published. `[DECIDED]` (Earlier name "Pivot Music" was dropped. "Pulse" is already used by another Android player, which is fine for a personal build.)
- **Platform:** native Android. Kotlin, Jetpack Compose, Media3 (ExoPlayer), Room (KSP), DataStore, WorkManager. minSdk 26. No Hilt; a hand-written `AppContainer`. `[DECIDED]`
- **Package:** `com.example.pulse_music_player` `[DECIDED]` (what Android Studio created; keep it)
- **Music source:** local audio files on the phone only, read through MediaStore. No streaming. `[DECIDED]`
- **Developer:** Oleg. Hands-on, self-directed. Fluent in English and Russian. Based in Cyprus. Works on a school-managed Chromebook (Crostini Linux container, Arch) and may have a personal computer for AI tools.
- **Deadline:** **New Year's Eve, December 31, 2026, is the absolute deadline for everything.** The Pivot feature is last in priority. `[DECIDED]`
- **Core goal:** a reliable local-music player with **events**: timed sessions with a song pool, an energy curve, and an optional **Pivot**, a planned moment when the music turns (example: a drop landing exactly at midnight). `[DECIDED]`

---

## 2. Current status (as of Dec 9, 2026, end of S02)

- S01 and S02 are done and the build is green. See the UPDATE block at the top for the file map and quirks.
- The app has not been run on the phone since S02. The first phone run is planned after S04.
- No database, scanner, playback, or real UI yet. Progress has been slow, so the plan stays deliberately small.

---

## 3. Environment and constraints

- **School Chromebook:** runs Android Studio and Gradle inside Crostini (Arch Linux). Build and run work there. The **AI sign-in is blocked on this device** (the browser sign-in can't complete, and the school restricts it). Do not try to work around this.
- **Gemini CLI (v0.73.0)** is installed in Crostini. It has **no working sign-in** on the school device. Do not depend on it there.
- **Google Antigravity** in Android Studio is stuck on "Signing in" and does not complete on the school device.
- **Google AI Studio** is not accessible to the user right now, for reasons the user has not specified.
- **Budget:** $0. No paid API billing.
- **Personal computer:** may be available for AI tools (Antigravity or Gemini CLI). Unconfirmed. Ask the user before assuming.
- **Memory on the Chromebook:** about 5 GB used of 6.3 GB, no swap. Close other apps before Gradle builds.
- **Phone testing:** USB cable is the safe default. Wireless ADB may be blocked by school network rules; check before relying on it.
- USB sharing from ChromeOS to Linux (Crostini) is unconfirmed on the school-managed device, and the phone has not been connected yet. An emulator is unlikely to fit in the available RAM.
- **Free AI quotas** (Antigravity, Gemini CLI) are weekly or daily and can run out mid-session. Keep each session small.

---

## 4. Decisions, assumptions, open questions

| Item | Status | Detail |
|---|---|---|
| Native Android in Android Studio | `[DECIDED]` | VS Code was rejected for this app. |
| Local files only | `[DECIDED]` | No streaming. |
| Deadline New Year's Eve | `[DECIDED]` | Pivot last. Dec 30 is feature freeze. |
| Feature cut for now | `[DECIDED]` | See Section 5.3. |
| AI features in v1 | `[DECIDED]` as post-New-Year | No AI in the core build. |
| AI workflow (agent loop) | `[OPEN]` | Blocked on the school device. Needs a personal computer, which is unconfirmed. Without it, the user pastes files from chat by hand. |
| Name of the Pivot feature | `[ASSUMED]` | "Pivot". Alternatives discussed: twist point, aura point. |
| Auto DJ meaning | `[OPEN]` | Post-New-Year. Mixing plus synthesized effects, or generated songs? Ask later. |
| Static vs living feeds | `[OPEN]` | Post-New-Year. |
| Energy values | `[DECIDED]` | Manual energy (0 to 100) per track for v1. AI energy is post-New-Year. |
| Phone Android version | `[DECIDED]` | Android 17. |

---

## 5. Scope

### 5.1 In v1 (must ship by Dec 31)

- Library scan (MediaStore) with permission gate.
- Background playback: foreground Media3 service, notification, lock-screen controls, headphone and call handling.
- Library screen: list, search, sort, compact view.
- Mini-player and full Now Playing.
- Track detail editor: manual energy slider, tags, genre, BPM (manual), source labels.
- Manual playlists.
- Filters and bulk tagging.
- **Events:** pool (a playlist), start time, duration, rules-lite, energy curve (simple), a planned tracklist with timestamps.
- Event playback: queue follows the plan, joins at the right point if opened late, skip re-plans the rest.
- Live screen: countdown, current and next track, skip.
- **Pivot (last):** one clock time per event. Backward planning puts the drop track on the exact time. Pivot editor. Pivot timing on a real phone. Bundled audio clips for riser, impact, and countdown ticks.
- Rehearsal mode: starts an event with a Pivot a few minutes away, for testing.
- Basic theme (light and dark only).

### 5.2 Fallbacks (in order)

1. **Level B:** if exact event timing isn't working by Dec 21, the planner orders the tracks and the app plays them with a countdown. No clock-anchored timing.
2. **Pivot off:** if the Pivot isn't reliable by Dec 29, ship without it. The user starts the drop track by hand at midnight.
3. **Level C:** player and playlists only. Last resort.

### 5.3 Post-New-Year (not in v1)

- Dual-player crossfade and tempo nudge (Auto DJ layers)
- BPM detection from audio
- Synthesized sound effects (use bundled clips for v1)
- AI track tagging through OpenRouter or Gemini
- AI Builder (feed building from filters and vibe)
- Recipes and text briefs
- Gap analysis and suggester
- Wishlist suggestions from outside the library
- Deep customization: row fields, tag-group editor, tab order, swipe actions, backup and restore
- Living feeds
- Generated audio

---

## 6. Event and Pivot design (v1)

### 6.1 Feel profile per track (v1)

Each track has **energy** (0 to 100, manual, default 50 when unknown) and **tags** (free-form, e.g. "euphoric", "chill"). Unknown energy counts as 50. Missing metadata is normal.

### 6.2 Playlist and event

A playlist is an ordered list of tracks. An event has a **pool** (a playlist), a start time, a duration, an **energy curve** (a few points over time, default simple ramp), and optionally **one Pivot**.

### 6.3 Planner (forward pass, S15)

- Filter the pool by the event's rules (simple: exclude tracks already used, avoid repeating the same artist back to back).
- Step through the event in slots. At each slot, choose the unused track whose energy is closest to the curve value at that time. Use a fixed random seed so plans are repeatable.
- Output: a list of plan items with start times.

### 6.4 Backward pass for the Pivot (S16)

- Choose the **drop track**: the highest-energy unused track, or the one the user picks.
- Fill the **build-up window** (default 8 minutes before the Pivot) with rising-energy tracks, working backward from the Pivot.
- If the last track before the Pivot doesn't line up, close the gap in order: (a) fade the previous track out early (up to 12 seconds), (b) start the drop track at an offset (for example, its chorus), (c) warn the user that the pool is too small.
- Warnings must be specific: "only 6 tracks above energy 80, need about 12 for the build-up".

### 6.5 Timing (S23, S26 onward)

- Playback runs in the foreground Media3 service. The plan stores wall-clock timestamps.
- Check the player position at T-60, T-30, and T-10 seconds and correct drift with a short fade.
- Prebuffer the next track at least 20 seconds ahead.
- Exact alarm (`SCHEDULE_EXACT_ALARM`) is an optional backup trigger.
- Target: the drop lands within about ±1 second in rehearsal.

### 6.6 Pivot sounds (S29)

- Use **bundled short audio clips**, not synthesis: riser (build-up), impact (drop), countdown ticks (last 10 seconds). Keep clips small, a few seconds each.
- Clips are optional. Pivot works without them.

---

## 7. UI plan (v1)

- **Bottom tabs:** Library, Playlists, Events, Settings. Mini-player above the tabs, tap to open Now Playing.
- **Library:** list view, search, sort by title, artist, energy. Tap a track to play. Long press for multi-select (bulk tag, add to playlist).
- **Track detail (bottom sheet):** energy slider 0 to 100, tags, genre, BPM (manual), drop offset (optional).
- **Playlists:** create, rename, delete, add tracks, drag to reorder, play.
- **Events list:** create and edit events.
- **Event editor:** name, date and time, duration, pool picker (playlist), energy curve (simple points, drag to edit; S18), plan preview button.
- **Plan preview:** tracklist with timestamps and energy values, warnings, "regenerate" with a new seed.
- **Pivot editor (S19):** clock time or offset from start, build-up length, style (Hard drop, Smooth rise, Countdown), drop track (auto or chosen).
- **Live screen (S22):** big countdown to the next Pivot (or next event milestone), current track, next track, skip button (re-plans the rest, current track stays locked), status ("On plan" or "Adjusting").
- **Now Playing:** cover art (if present), seek bar, controls. In an event, show the curve with a "you are here" marker if time allows.
- **Settings:** theme (system, light, dark), rehearsal mode toggle, battery-optimization help text, About.

---

## 8. Architecture and data model

### 8.1 Package map (simplified)

- `app/`: `PulseApp.kt`, `AppContainer.kt`, `MainActivity.kt`
- `data/db/`: `PulseDatabase.kt`, entities, DAOs
- `data/repo/`: `LibraryRepository`, `PlaylistRepository`, `EventRepository`
- `data/scan/`: `MediaScanner.kt`
- `playback/`: `PlaybackService.kt`, `PlayerController.kt`, `EventConductor.kt`
- `engine/` (pure Kotlin, no Android imports, JVM unit tests): `TrackScorer.kt` (or `Planner.kt`), `EventPlanner.kt`, `PivotPlanner.kt`
- `ui/`: `theme/`, `nav/`, `library/`, `playlists/`, `events/`, `nowplaying/`, `settings/`

### 8.2 Entities (defined in S03 and S13, so no schema migration is needed later)

- **Track:** id, mediaStoreId, uri, title, artist, album, genre, year, durationMs, energy (0 to 100, nullable), bpm (nullable), dropOffsetMs (nullable), energySource (FILE, USER), tags (via TrackTag)
- **Tag:** id, name. **TrackTag:** trackId, tagId.
- **Playlist:** id, name, createdAt. **PlaylistItem:** playlistId, trackId, position.
- **Event:** id, name, startAt (epoch millis, nullable), durationMs, poolPlaylistId (nullable), createdAt.
- **CurvePoint:** eventId, offsetMs, energy.
- **Pivot:** eventId, atOffsetMs (or atEpochMs), buildUpMs, style (HARD_DROP, SMOOTH_RISE, COUNTDOWN), dropTrackId (nullable), dropOffsetMs (nullable).
- **PlanItem:** eventId, trackId, startOffsetMs, durationMs, pinned.

### 8.3 Schema discipline

- Destructive migration is allowed **until Dec 15** (checkpoint C1). After that, changes need a real migration and exported schema JSON. Planned schema version: **1** for all tables in S03 and S13. Do not add tables after Dec 16 unless unavoidable.

### 8.4 Dependencies

- Media3 (ExoPlayer, session), DataStore (preferences), WorkManager. Room with KSP, versions matching the user's template Kotlin version. Versions in use (libs.versions.toml): Media3 1.10.1, DataStore 1.2.1, WorkManager 2.11.2. Template: AGP 9.5.3, Kotlin 2.2.10. Room and KSP are not added yet (S03): check versions first.
- No OkHttp or serialization needed in v1.

---

## 9. Session plan

Sessions are one focused deliverable each, paste-and-test. About 2 to 3 per day.

| Date | Sessions | Focus |
|---|---|---|
| Dec 9 | S01 (by hand, the user), S02 | Project, dependencies, permissions, git init, launches on phone |
| Dec 10 | S02, S03 | App shell with four tabs; database with all tables |
| Dec 11 | S04, S05 | Library scanner; background playback service |
| Dec 12 | S06, S07 | Library screen; mini-player and Now Playing |
| Dec 13 | S08, S09 | Playback hardening; track detail editor |
| Dec 14 | S10, S11 | Playlists; filters and bulk tagging |
| Dec 15 | C1 | Checkpoint: 30 minutes of screen-off playback. Fix day. Last day for destructive schema changes |
| Dec 16 | S13, S14 | Event repository; scoring and planning helpers with unit tests |
| Dec 17 | S15, S17 | Forward planner (no Pivot yet); event list and editor |
| Dec 18 | S18, S20 | Energy curve editor; plan preview |
| Dec 19 | S21 | Event playback: queue follows the plan, late join |
| Dec 20 | S22 | Live screen: countdown, skip re-plans |
| Dec 21 | C2 | Checkpoint: a full event plays through with a skip. Decision point for Level B |
| Dec 22 | Buffer | Core app done. Fixes only |
| Dec 23 | S16 | Backward planner: drop track on the exact time, gap closing |
| Dec 24 | S19 | Pivot editor |
| Dec 25 | Off | Christmas |
| Dec 26 | S22b, S23 | Pivot controls on Live screen; timing reliability on a real phone |
| Dec 27 | S29 | Pivot sound clips (riser, impact, ticks) |
| Dec 28 | Rehearsals | Three trials: screen on, screen off, battery saver. Fix the worst |
| Dec 29 | S37, S38 | Device test pass; timing and battery fixes. Pivot-off decision if needed |
| Dec 30 | S40, S41 | **Feature freeze.** Polish, then release APK. Full dress rehearsal |
| Dec 31 | None | No code changes. Run the real event |

---

## 10. Session cards

### S01 · Bootstrap (by hand, the user) · DONE
- Goal: Android project (Empty Activity, Compose, Kotlin, minSdk 26, package `com.example.pulse_music_player`). Add Media3, DataStore, and WorkManager dependencies. Add permissions: READ_MEDIA_AUDIO, READ_EXTERNAL_STORAGE (max SDK 32), POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, WAKE_LOCK, INTERNET. Create `PulseApp.kt`. Add `HANDOFF.md`. `git init`.
- Verify: app launches on the phone. Commit as `s01`.

### S02 · App shell · DONE (build green, not yet run on the phone)
- Goal: four bottom tabs (Library, Playlists, Events, Settings), placeholder screens, mini-player stub, light/dark theme.
- New: `ui/theme/*`, `ui/nav/PulseNavHost.kt`, `ui/MainScaffold.kt`, placeholder screens. Touches: `MainActivity.kt`.
- Verify: tabs switch; state survives rotation.

### S03 · Database v1
- Goal: all entities from Section 8.2 (including Event, CurvePoint, Pivot, PlanItem), DAOs, `PulseDatabase` (version 1), `AppContainer`.
- Touches: `PulseApp.kt`. Verify: instrumented insert-and-query test passes.
- Also in S03: add Room and KSP to `libs.versions.toml` and `app/build.gradle.kts`. The user pastes those files plus `PulseApp.kt` and the manifest first.

### S04 · Library scanner
- Goal: MediaStore query, permission gate (API-aware), insert or update tracks, remove deleted files, read genre.
- New: `MediaScanner.kt`, `LibraryRepository.kt`, permission gate UI.
- Verify: track count matches the phone; a rescan is fast.

### S05 · Playback service (risk: medium)
- Goal: Media3 `MediaSessionService` with ExoPlayer, audio focus, becoming-noisy handling, notification, `PlayerController` with StateFlows.
- New: `PlaybackService.kt`, `PlayerController.kt`. Touches: `AndroidManifest.xml` (service, media-playback foreground type).
- Verify: plays a track; lock-screen controls work; playback survives swiping the app away.

### S06 · Library screen
- Goal: list with search and sort, tap to play (list is the queue), compact and grid toggle.
- New: `ui/library/*`.

### S07 · Mini-player and Now Playing
- Goal: persistent mini-player, full Now Playing (art, seek, play/pause, next/previous), queue sheet.
- New: `ui/nowplaying/*`. Touches: `MainScaffold.kt`.

### S08 · Playback hardening
- Goal: headset buttons, resume after calls, notification permission (API 33+), queue restore after process death, battery-optimization help text in Settings.
- Verify: 30 minutes screen-off playback; unplugging headphones pauses.

### S09 · Track detail editor
- Goal: bottom sheet with energy slider, tags, genre, BPM, source label (FILE or USER). User edits overwrite file values.
- New: `ui/library/TrackSheet.kt`, `TagRepository.kt`.

### S10 · Manual playlists
- Goal: create, rename, delete, add tracks, drag reorder, play.
- New: `ui/playlists/*`, `PlaylistRepository.kt`.

### S11 · Filters and bulk actions
- Goal: filter chips (genre, energy range, tag, untagged), multi-select, bulk tag, bulk add to playlist.
- New: `TrackQuery.kt`, filter components.

### C1 · Checkpoint (no new features)
- Checks: scan on the real library; 30 minutes screen-off playback; notification controls; headphone events. Fix list. Last day for destructive schema changes.

### S13 · Event repository
- Goal: `EventRepository` with CRUD for events, curve points, pivots, plan items. Schema stays version 1 unless unavoidable.
- New: `data/repo/EventRepository.kt`. Touches: `AppContainer.kt`.

### S14 · Planning helpers (pure Kotlin)
- Goal: energy lookup on a curve (linear interpolation), track selection by closest energy, artist spacing, seeded random tie-breaking.
- New: `engine/Curve.kt`, `engine/Selection.kt`, tests (at least 10 cases: empty pool, unknown energy, ties, spacing).
- Verify: `./gradlew testDebugUnitTest` is green.

### S15 · Forward planner
- Goal: `EventPlanner` builds a plan from the pool and curve across the event duration, using S14 helpers.
- New: `engine/EventPlanner.kt` + tests. Verify: plan covers the duration within 5 seconds; no repeated tracks; artist spacing respected.

### S17 · Event list and editor shell
- Goal: event list; create and edit; name, date and time, duration; pool picker (playlist).
- New: `ui/events/*`.

### S18 · Energy curve editor
- Goal: Canvas view with draggable points, add and remove, time axis. Read-only view for reuse later.
- New: `ui/events/CurveEditor.kt`, `CurveView.kt`. Verify: 20 points drag without jank.

### S20 · Plan preview
- Goal: run the planner off the main thread; show tracklist with timestamps and energy; show warnings; regenerate with a new seed.
- New: `ui/events/PlanPreview.kt`.

### S21 · Event playback (risk: high)
- Goal: `EventConductor` inside the service. Loads the plan, anchors it to wall-clock time, queues tracks with start offsets, joins mid-event at the right track and offset, holds the schedule on pause.
- New: `playback/EventConductor.kt`. Touches: `PlaybackService.kt`, `PlayerController.kt`.

### S22 · Live screen
- Goal: countdown to the next milestone, current and next track with energy, status text, skip (re-plans the rest, current track locked).
- New: `ui/events/LiveScreen.kt`.

### C2 · Checkpoint
- Checks: full event plays through; skip mid-event; late join. Decision: Level B if needed. Tag `c2`.

### S16 · Backward Pivot planner (risk: medium)
- Goal: `PivotPlanner` places the drop track so it starts on the Pivot time; fills the build-up window with rising energy; closes the final gap (early fade, then drop offset, then warning).
- New: `engine/PivotPlanner.kt` + tests: 200 random pools; each Pivot lands within ±1 second or returns a warning.

### S19 · Pivot editor
- Goal: bottom sheet for time (clock or offset), build-up length, style, drop track (auto or chosen). Validation: Pivot inside the event window; build-up fits; supply warnings.
- New: `ui/events/PivotSheet.kt`.

### S22b · Pivot controls on Live screen
- Goal: show time to Pivot; buttons to move the Pivot ±1 or ±5 minutes; re-plan after changes.
- Touches: `LiveScreen.kt`.

### S23 · Timing reliability (risk: high)
- Goal: drift checks at T-60, T-30, T-10 with corrective fade; prebuffer next track 20 seconds ahead; optional exact-alarm backup; rehearsal mode (event with a Pivot 3 minutes away).
- New: `playback/PivotTiming.kt`, `ui/settings/RehearsalToggle.kt`. Touches: `EventConductor.kt`, `PlaybackService.kt`.
- Verify on a real phone: three trials, one with screen off and battery saver. Drop within about ±1 second.

### S29 · Pivot sounds
- Goal: play bundled clips (riser during build-up, impact at the Pivot, ticks in the last 10 seconds). Clips are optional.
- New: `audio/PivotSounds.kt`, clips in `res/raw/`. Touches: `EventConductor.kt`, `PivotEditor` style options.

### Rehearsals (Dec 28, no code unless fixing)
- Three Pivot trials, logged in a short table in `HANDOFF.md`: screen on, screen off, battery saver.

### S37 · Device test pass
- Run the scenario list on the phone; log failures; fix the worst.

### S38 · Timing and battery fixes
- Repeat the Pivot trials with screen off, battery saver, and a phone call mid-event.

### S40 · Polish
- Empty states, first-run text (permissions), error messages, app icon, About screen.

### S41 · Release
- Release build (R8 if it's stable; otherwise debug APK), signed build, installed on the phone, final `HANDOFF.md`, tag `v1.0`.

---

## 11. Working agreement

- **One fresh chat per session.** Paste: this handoff, the session card, and only the current contents of files listed under **Touches**.
- **Reply format for code sessions:** (1) file list (new, modified, unchanged); (2) complete files; (3) build and run steps; (4) acceptance checks; (5) an updated `HANDOFF.md` block.
- **User's reply, only on failure:** the first compile error with about 10 lines of context, or the failing acceptance step. One fix round per session.
- **Commit after each session** with tag `sNN`. If a session breaks the build and the fix isn't obvious, roll back and redo it with a smaller change.
- **`HANDOFF.md` lives in the repo root.** Template: project facts; sessions done; file map; public signatures; schema version; known bugs; next session.

---

## 12. Risks

| Risk | Mitigation |
|---|---|
| No progress in the last days | Small sessions. Core app first. Pivot last. Cut list in 5.3 |
| AI tools unavailable on the school device | Build on the Chromebook. Paste files from chat by hand, or use a personal computer |
| Android kills playback near the Pivot | Foreground service; drift checks; prebuffering; real-phone trials |
| Compile errors eat time | One fix round per session; roll back rather than stack fixes |
| Tag data is thin | Manual tagging first; energy defaults to 50 |
| Free AI quotas run out | Keep sessions small; avoid requiring AI for any single step |
| Phone testing blocked by school network | Use USB, not wireless ADB |
| Scope creep | Cut list in 5.3; new ideas go to the post-New-Year list |

---

## 13. New Year's Eve checklist

- Phone fully charged and plugged in during the event.
- App excluded from battery optimization.
- Speaker connected and tested in advance.
- Backup plan: a plain playlist to start by hand, plus a phone alarm set for midnight.

---

## 14. First steps in the new chat

1. Confirm you've read this file. Say which session is next (S03, unless the user says otherwise).
2. Check the repo root as the project instructions say. Subfolders may not load; if so, ask the user to paste the files listed under **Touches** (plus `libs.versions.toml` and `app/build.gradle.kts` for S03).
3. Ask the user whether the `s02` commit and tag exist, one question at a time. Do not ask about the Android version.
4. Deliver the next session in the format from Section 11.