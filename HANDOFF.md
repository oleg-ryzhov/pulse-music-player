# Pulse: Project Handoff (updated Dec 28, 2026, New Year plan)

## CURRENT STATUS (Dec 28)
- **The plan is now `docs/new-year-plan.md`.** `[DECIDED]` The update blocks below are history; where they disagree with it, the plan wins.
- Goal: a surprise for the guests on December 31. No work is planned after New Year. `[DECIDED]`
- **Package A (export and restore) is done** and works on the user's phone, plus "Share error log" in Settings, because the phone has no USB debugging. Code: `data/backup/`, `diagnostics/ErrorLog.kt`, `ui/settings/DataSettings.kt`.
- **Package B (database version 2) is done**, app version 1.1. The user updated and confirmed that everything is still there. `MIGRATION_1_2` in `data/db/Migrations.kt` only adds columns and tables; destructive migration is gone; schemas are saved in `app/schemas/`. `Track.title` and `Track.artist` return the custom name when there is one, else the file's name (`fileTitle`, `fileArtist`). Export and restore cover the new data except song graphs. The new tables have no screens yet, and `track_graphs` and custom names still need DAO functions (packages D and F).
- Restore recognises an event only by its creation time.
- Checked on Dec 27: 156 unit tests and 9 emulator tests, 0 failed. Updating from the exact package A build that is on the phone kept a small made-up library unchanged (emulator, Android 16; done just before the restore fixes from the review, which did not touch the migration).
- **Package C1 (mix test) is done**, app version 1.2: Settings > Mix test joins 3 songs into one M4A. `engine/mix/` has the pure sound code, `audio/SongDecoder.kt` and `M4aWriter.kt` the phone's decoder and encoder, `data/mix/TestMixer.kt` runs it. The user judged the transitions "practically perfect" on real songs, but making the mix was too slow. Mixes are kept in `noBackupFilesDir`, because in `filesDir` they would use up Android's 25 MB backup limit and stop the playlists from being backed up.
- **Package D (song graphs) and a faster mixer are written**, app version 1.3. `engine/graph/` has the measuring and the energy formula, `audio/SongMeter.kt` reads a song, `data/graph/SongGraphs.kt` measures the library with WorkManager, `ui/library/SongGraphSection.kt` shows it. The raw values are stored, so the formula can change without measuring again. The planner does not use the graphs yet (package E).
- `Track.momentByUser` with no moment means the user removed it. A suggestion or a restore must not bring it back.
- D checked on Dec 27: all unit tests and 15 emulator tests passed. Through the screens, with made-up sound: measuring starts by itself after a scan, the moment is found at the right second, and moving, typing, saving and "Play from 5 s before" work. Not tested: real music, so the weights of the energy formula are a guess; a large library; the speed on the phone.
- Mixer speed: songs are read ahead and the file is written on separate threads (`engine/mix/Threads.kt`), and debug builds are not debuggable, so Android optimizes them. On the 2-core emulator a mix is made at about 3 times playing speed. Most of the time there is the emulator's own overhead for every small piece of sound, so only the phone's "made in" line counts. If it is still too slow for a 2 to 3 hour event: make several parts of the mix at once, and keep the results of the check so songs are not decoded twice.
- Emulator on this laptop: start it with `-no-snapshot` (its saved state hangs) and turn off the Google apps in it, or it overloads and Android kills the tests.
- Builds use `pulse-debug.keystore` in the project root when it is there (ignored by Git). The phone accepts updates signed with it, and refuses others.
- Gradle filter trap: `--tests "*settings*"` is expanded to `settings.gradle.kts` by the Windows wrapper and silently matches nothing. Use the class name.
- Not tested: no phone results are recorded for anything since S13, including events, auto volume, the Pivot and the everyday player features.
- Known gaps: the Pivot song starts at the Pivot instead of its big moment landing there; the planner knows one energy number per song.
- **Package F (names) and a folder view**, app version 1.4, branch `package-f-folders-names`. Folders: `ui/library/FolderTree.kt` (pure) and `FoldersView.kt`, a tab on the Playlists screen. Names: `engine/names/` has the rules, `data/names/SongRenamer.kt` renames in Pulse and on the phone, `RenameLog.kt` keeps the old names in `filesDir/old-names.json`, `NameReview.kt` is the state behind `ui/settings/RenameSongs.kt`.
- Renaming files needs Android's permission (`MediaStore.createWriteRequest`, at most 2,000 files at once, Android 11+). A renamed file must keep its MediaStore id, or a scan would delete the song with its tags and playlist places.
- MusicBrainz blocks apps that ask more than once a second. The request names only the app and its version; the user has not agreed to send a contact address.
- Documentation the user asked for: `README.md` explains the app, `docs/VERSIONS.txt` explains every version. Update both with every change.
- **Version 1.5 (folders first, new look, 11 naming fixes) is written but not finished**, same branch. The Music tab opens on the folders, not the Playlists screen; Songs, Albums and Artists sit beside them. Shared rows and buttons: `ui/components/Components.kt`; colours: `ui/theme/`. Held sideways, the tabs move to a rail on the left (`isShortScreen`).
- 1.5 checked on the emulator: all unit tests; folders, search, choosing songs, player, queue, playlists, albums, grid, dark theme, sideways; renaming with Deny, Allow and rotation. **Not checked:** `/code-review high`, the 15 emulator tests, undo of a renaming, large text after its tab fix, Back with an empty search (fixed after the last run), event preview, sleep timer, dragging, SD card, real music.
- **Next for 1.5:** do those checks, fix what they find, take "in progress" out of `docs/VERSIONS.txt`, then send the APK to the phone. Then package E and C2 of the plan. The lines below about 1.4 apply to 1.5.
- **Next:** the user updates to 1.4 (1.3 never reached the phone), tries the folders and renames a few songs before all of them, lets the measuring finish, repeats the 3-song mix to get its "made in" time, and checks the graphs of Dream On, Enter Sandman and For Whom The Bell Tolls. Then E and C2.
- Do not uninstall Pulse from the phone before its data is exported.

## UPDATE (Dec 23, check and polish)
- Fixed: queue drag used an outdated list after an earlier move (`QueueScreen.kt`).
- During an event, Now Playing no longer offers seeking or Previous.
- Playlist screen: one Play button; favorites added to the row menu.
- Known, not changed: after Stop event, queued songs stay shortened; moving the Pivot can leave a very short song before the drop.
- Not compiled. S22b and this are to be pushed together.

## UPDATE (Dec 23, S22b: move the Pivot while an event runs)
- Build: GitHub Actions passed on `499a99f` (import fix). That is the first green Android build. Phone test results not reported.
- S22b: the live panel has -5, -1, +1, +5 min buttons while the Pivot is ahead. The current song keeps playing (cut short only if it would pass the new Pivot); the rest is planned again with the drop on the new time.
- `[ASSUMED]`: a move applies to the running event only and is not saved (Join live again uses the saved time). No move within 10 s of the Pivot or while paused.
- Modified: `engine/PivotPlanner.kt`, `engine/Schedule.kt`, `playback/EventConductor.kt`, `playback/PlayerController.kt`, `ui/events/LivePanel.kt`, `ui/events/PlanPreview.kt`, `engine/ScheduleTest.kt`, `HANDOFF.md`.
- Checked: 36 engine tests pass with Kotlin 2.2.10 (JUnit stand-in). The playback and UI changes are not compiled.
- Next: replaced by `docs/new-year-plan.md`.

## UPDATE (Dec 23)
- User: by Dec 24 the app must work as a very good everyday music player; events are secondary.
- Added: favorites (the tag "favorite"; button in Now Playing, menu item, library chip), sleep timer, "Newest" sort (by MediaStore id, approximate).
- Priority now: get the first Android build and fix its errors. No new features before that.

## UPDATE (Dec 23, code review)
- Fixed: play/queue actions are refused while an event runs (`PlayerController.eventRunning`); events list has Play / Live buttons; buffering no longer shows as paused; shuffle on an empty queue guarded; shuffle flag set with the new queue.
- Still nothing compiled for Android. The user has not pushed since s19.

## UPDATE (Dec 23, controls and UX; the user asked for patterns from real apps, not YouTube Music)
- Swipe a song right = play next (Apple Music). Swipe cover or mini player = change track, swipe cover down = close (Poweramp). Queue screen: drag, swipe, clear, save as playlist (Musicolet). Songs / Albums / Artists tabs. Play and Shuffle buttons. Shuffle and repeat in Now Playing. Cover art in lists (cached).
- Shuffle reorders the real queue (`PlayerController.toggleShuffle`), so "Play next" stays next.
- Shuffle, repeat and queue editing are hidden or locked while an event runs.
- Known limits: queue drag does not auto-scroll; shuffle state is forgotten if the app is killed; albums with the same name are merged.
- Untested: nothing compiled for Android.

## UPDATE (Dec 22, events: S16, S21, basic S22)
- S16: `engine/PivotPlanner.kt`. Drop starts exactly on the Pivot; music before it is chosen backwards, so only the first song is shortened. The curve rises into the Pivot (peaks 75/95/90 by style `[ASSUMED]`). Songs repeat only if the pool is too small before the Pivot.
- S21/S22: `engine/Schedule.kt`, `playback/EventConductor.kt` (app process, no service change), `ui/events/LivePanel.kt`. Join live, Start now, Rehearse (90 s before the Pivot), pause returns to schedule, skip (also from notification) re-plans.
- Known limits: the event is forgotten if Android kills the app (press Join live again); queueing other music ends the event; no automatic start at the start time; no Pivot sounds; no countdown sound.
- Untested: nothing here has run on a phone or been compiled against Android. Risk points: clipped items sent through MediaController, timing with the screen off.

## UPDATE (Dec 22 chat)
- State: `main` was at `687f362` while `s19` was only a tag. This work sits on top of `s19`; push it to `main`.
- `[DECIDED]` by the user: app name "Pulse"; Pivot integrated into the energy curve; long press selects; track details under the three-dot menu; playlist view needs the same actions as the library; by Dec 31 the app must be easy to use, polished, able to replace mainstream players for local music, with events complete.
- Found: S12 bulk tagging was described here but never committed. Restored now.
- Changed: rename; long press selects; row menu (play next, queue, add to playlist, details); playlist select mode (also remove and tag); Pivot edited on the curve graph, also for new events; S20 plan preview (`PlanPreview.kt`, `engine/PlanCheck.kt`, ties within 5 `[ASSUMED]`); `.github/workflows/build.yml`.
- Not done: the plan does NOT time music to the Pivot yet (S16). No event playback yet (S21).
- Checked: 84 pure Kotlin tests pass, no syntax errors. UI and Android code not compiled.
- Known limit: if saving a new event's curve or Pivot fails, saving again could create a duplicate.
- Schema unchanged (version 1).
- Proposed schedule (not confirmed): Dec 23 S16; Dec 24 S21; Dec 26 S22 + S22b; Dec 27 shuffle, repeat, queue editing, artist and album views, cover art in lists; Dec 28 S23 and rehearsal; Dec 29 S29 and fixes; Dec 30 freeze and release. Per-track graphs: propose dropping.

## UPDATE (Bug review and S19 Pivot editor, Dec 19 chat)
- **Nothing has been built or tested on the phone since S13 (Dec 13).** Untested and stacked: S14, S15, S17, auto volume, S18 and now S19 `[OPEN]`. The user confirmed this on Dec 19. The next step should be a build-and-test pass, not new features. If the build breaks, fix in this order: unit tests, events screen (S17), auto volume, S18, S19.
- Pace on Dec 19 against Section 9: written on or ahead of plan: S01 to S15, S17, S18, plus auto volume. Behind plan: **S20 (plan preview, due Dec 18) and S21 (event playback, due Dec 19) are not written**, and C2 (Dec 21) needs S20, S21 and S22. Ahead of plan: S19 (due Dec 24); it only stores settings, and the Pivot does nothing until S16 and S21 exist. Honest summary: writing is about one day behind on the core chain; testing debt (6 sessions) is the real risk. Suggested order: test pass, S20, S21, S22, C2, S16, S22b, S23, S29.
- **Bug review (Dec 19).** Checked by compiling and running all pure Kotlin code with Kotlin 2.2.10: **80 tests, 0 failed** (S14 curve and selection, S15 planner, S17 time helpers, loudness, S18, S19; JUnit replaced by a small stand-in, so still run `./gradlew testDebugUnitTest`). Read line by line, not run: `EventsScreen.kt`, the `PulseNavHost.kt` and `PlaybackService.kt` changes, `AutoVolume.kt`, `AutoVolumeStore.kt`, `Loudness.kt`, the S18 files. Only partly checked: `LoudnessAnalyzer.kt` (threading and cleanup only). Not read: `SettingsScreen.kt`, `EventTimes.kt` UI use, the rest of the app. Found and fixed:
  1. `[FIXED]` (S17 code) Shortening an event left its Pivot where it was, possibly past the new end. The editor now blocks Save with a message until the Pivot is edited or removed. `EventRepository.update` itself still does not check the Pivot `[OPEN]` (not changed; nothing else calls it).
  2. `[FIXED]` (S18 code) Save pressed before the curve had loaded skipped the curve step. Save now waits until the curve and Pivot are loaded, unless loading failed.
  No other definite bug found. This is not proof; the Compose and Android code has never been compiled here.
- **Second verification pass (Dec 19, no code changed).** (1) Fuzz test, 120,000 random curve edits (add, move, remove, nudge, refit to a new length): sorted, first point at 0, last at the end, energy 0 to 100, no point crossing a neighbour, text round trip: 0 failures. Also 20,000 pixel round trips, every default Pivot for every whole minute from 1 to 1440 plus 5,000 odd lengths, 50,000 random `pivotProblem` versus `isValidPivot` comparisons, junk text parsing, 5,000 Pivot text round trips: 0 failures. 30,000 clock conversions across 7 time zones: all in range; 3 differed only because the chosen time does not exist on a clock-change day (it lands an hour later) `[OPEN, harmless]`. (2) Every Compose call the S18 and S19 UI uses that the repo did not already use was checked against the AndroidX source (`androidx-main` on GitHub): `DrawScope.inset(Float)`, `detectDragGestures`, `detectTapGestures` (it consumes only the first touch, so the separate drag handler still works), `drawLine/drawRect/drawPath/drawCircle` argument order, `PointerInputScope.size`. `FilterChip`, `ModalBottomSheet`, `AlertDialog`, `ListItemDefaults.colors(containerColor=...)`, `FlowRow` are already used by code that was built before. (3) `LoudnessAnalyzer.kt` and `SettingsScreen.kt` read in full: no bug found. `AutoVolumeStore` uses a file-level `preferencesDataStore`, so two instances share one store (no "multiple DataStores" crash). Still never compiled: exact Material3 version differences (the checks used the current AndroidX main branch, the project uses the BOM in `libs.versions.toml`) `[OPEN]`.
- **S19 = Pivot editor.** Touches only the event editor. No database, playback or engine change.
- S19 new: `ui/events/PivotEdit.kt` (pure Kotlin rules), `ui/events/PivotSheet.kt` (bottom sheet), test `ui/events/PivotEditTest.kt`. Modified: `ui/events/EventEditor.kt` (also holds the S18 changes), `ui/events/EventsScreen.kt` (one line: passes `playlistRepository` to the editor), `HANDOFF.md`. S18 files `CurveEdit.kt`, `CurveView.kt`, `CurveEditor.kt`, `CurveEditTest.kt` are as delivered on Dec 18. Everything else is unchanged.
- How it works: an existing event shows a Pivot section: summary line, Set or Edit Pivot, Remove. The sheet has: time (After the start, or Clock time when the event has a start), build-up minutes, style (Hard drop, Smooth rise, Countdown), drop track (Automatic, or Choose track from the playlist, sorted by energy). Like the curve, nothing is stored until the event's Save: Save runs `update`, then `saveCurve`, then `savePivot` or `removePivot`. A new event has no Pivot section until it is saved.
- Rules (all in `PivotEdit.kt`, tested, and equal to the repository's `isValidPivot`): the Pivot is inside the event (0 up to, not including, the end); the build-up is whole minutes, 0 to 1440, and not longer than the time before the Pivot. Clock time means the first such time at or after the start (00:30 for a 23:00 start is next day); it counts real elapsed time across clock changes. A default Pivot is 3/4 of the way in with an 8 minute build-up (less if it does not fit).
- Warnings (shown, never block Save): no playlist; empty playlist; chosen drop track not in the playlist; chosen drop track below energy 80 or without energy; too few tracks at energy 80 or more for the build-up; time already passed. `[ASSUMED]` by the AI: the threshold 80 (from the example in 6.4) and the count "build-up length divided by average track length, rounded up, plus 1 for an automatic drop track". It is a heuristic for S16 to replace with the planner's own numbers. Tracks without energy count as 50.
- Drop offset: `Pivot.dropOffsetMs` is kept when the drop track stays the same and cleared when it changes. S19 has no control for it; S16 decides how it is used.
- Known limits: (1) The sheet checks against the length as typed in the editor; the stored length changes only on Save. (2) Build-up is in whole minutes, so a stored build-up with seconds is rounded when edited. (3) Clock time uses 24 hour fields on every phone. (4) The drop-track list is for the chosen playlist only. (5) The warnings use the playlist as it is now.
- S19 acceptance checks: (1) `./gradlew testDebugUnitTest` is green. (2) Open a saved event with a start time and a playlist: Pivot section says No Pivot; Set Pivot opens the sheet with a Pivot at 3/4 of the length. (3) Save the sheet, then Save the event, reopen: the summary is as set. (4) Switch After the start and Clock time: the moment stays the same. (5) Enter a build-up longer than the time before the Pivot: red message, sheet Save disabled. (6) Choose a drop track, then Automatic. (7) With a playlist that has few high-energy tracks, a warning appears. (8) Set a Pivot at 1:30, then shorten the event to 1 hour: the editor shows the message and Save is disabled; Remove the Pivot, Save works. (9) Remove, then Save: the Pivot is gone after reopening. (10) Rotate with the sheet open: the fields stay.
- Next: build and test S14 to S19 (first bullet), then S20.

## UPDATE (S18 energy curve editor, Dec 18 chat)
- State of the code, corrected: GitHub `main` is at `687f362` ("s14, s15, s17, auto volume (untested)"). S14, S15, S17 and auto volume are on GitHub now but have still NOT been built or tested on the phone `[OPEN]`. S18 stacks on top of them, so up to five sessions are untested. The user's own limit was 3 to 4 `[OPEN]`: if the build breaks, test in order S14/S15 (unit tests), S17 (events), auto volume, then S18.
- The user asked for S18 directly (Dec 18). The Dec 13 plan review put S18 after S23; that order is unchanged for the sessions after this one: S16, S20, S21, S19, S22 + S22b, S23, S29.
- **S18 = energy curve editor.** Touches only the event editor. No database, playback or engine change.
- S18 new: `ui/events/CurveEdit.kt` (pure Kotlin rules), `ui/events/CurveView.kt` (read-only view, shared drawing, time axis), `ui/events/CurveEditor.kt` (full-screen editor), test `ui/events/CurveEditTest.kt`. Modified: `ui/events/EventEditor.kt`, `HANDOFF.md`. Everything else is unchanged.
- How it works: `EventEditor` loads the stored curve for an existing event, shows `CurveView` and an Edit curve button. The button opens `CurveEditor` full screen. Done puts the new curve back into the editor screen; nothing is stored until the event's Save. Save calls `update` and then `saveCurve` (the curve is fitted to the new length first). `saveCurve` deletes the stored plan only when the curve really changed.
- Editing rules (all in `CurveEdit.kt`, tested): a curve always has a point at the start and one at the end. Those two keep their time and change only height. Points in between stay in order and at least one step apart. Time step: 5 s for events up to 10 min, otherwise 1 min. At most 24 points. Energy 0 to 100, 100 at the top. Tap empty space adds, tap a point selects, drag moves, Remove point button deletes, buttons nudge time and energy (5).
- Shortening an event: the curve is fitted when the editor opens and on Save (points past the end collapse onto the end), so S19 and S15 no longer meet points past the end from curves saved through the editor. Curves not saved through the editor can still hold such points; `tidyCurve` still clamps on save.
- Verified here: `CurveEdit.kt` compiled with Kotlin 2.2.10 together with `EventRules.kt` and `Curve.kt`, and its 19 unit tests passed (JUnit was replaced by a tiny stand-in, so run `./gradlew testDebugUnitTest` to confirm). NOT verified: `CurveView.kt`, `CurveEditor.kt` and the `EventEditor.kt` edit have never been compiled (no Android libraries available in the chat sandbox). Expect possible compile errors there `[OPEN]`.
- Known limits: (1) A new event has no curve editor until it is saved; reopen it to edit. (2) Dragging on the graph does not scroll the page; scroll from outside the graph. (3) Touching within about 32 dp of a point picks it, so close points can be hard to pick; use the buttons. (4) If `update` succeeds but `saveCurve` fails, the screen says it could not save although the event itself was saved. (5) No undo inside the editor except Cancel.
- S18 acceptance checks: (1) `./gradlew testDebugUnitTest` is green. (2) Open an existing event: its curve shows, with start, middle and end times. (3) Edit curve: tap empty space adds a point; drag moves it and it cannot cross a neighbour; Remove point works; the first and last points move only up and down. (4) Done, then Save the event, close and reopen: the curve is as edited. (5) Edit curve, then Cancel or Back: the change is gone and the event screen stays open. (6) Rotate inside the curve editor: the edits stay. (7) Shorten the event length, Save, reopen: the curve fits the new length. (8) Add 24 points: the next tap shows a message instead of adding one. (9) With 20 points, dragging feels smooth.
- Next: build and test S14 to S18 (see the first bullet), then S16 (backward Pivot planner).

## UPDATE (Plan review, Dec 13 chat; no code changed)
- `[DECIDED]` C1 playback check: the user is fairly sure it passed (19-song playlist, worked fine).
- `[DECIDED]` Auto volume stays in v1.
- `[DECIDED]` Pivot moves earlier. New order after a successful build: S16, S20, S21, S19, S22 + S22b, S23, then S18, S29.
- `[DECIDED]` (left to the AI) Late join starts mid-track, at the point the clock says. Skip starts the next track and re-plans the rest; the Pivot stays on time and the skipped track is not reused.
- `[DECIDED]` Everything wanted must be finished before New Year; the app gets little use afterwards, so the post-New-Year list may never be built.
- `[DECIDED Dec 27: volume graph only, first to be cut; no speed or effects]` Per-track graphs (volume, speed, effects) requested. AI proposal, not confirmed: volume graph only, as an optional extra if a full event with a Pivot works on the phone by Dec 27; drop speed and effects.
- State of the code: GitHub `main` is at `310c522` (S13). S14, S15, S17 and auto volume are only in the zip and are NOT built or tested. Build them before any new session. Then continue in the order above.
- `[OPEN]` "Regenerate": AI proposes treating energies within 5 as ties (S20).
- `[DECIDED Dec 27: dropped]` Pivot sounds: AI proposed generating its own short clips as audio files.
- Event playback is started by the user pressing Start with the app open (Android 17 background audio rule).

## UPDATE (Auto volume and settings cleanup, Dec 13 chat)
- Added at the user's request (swapped into v1). Untested on a phone, like S14, S15 and S17 `[OPEN]`.
- New: `audio/Loudness.kt` (pure Kotlin), `audio/LoudnessAnalyzer.kt`, `audio/AutoVolumeStore.kt`, `playback/AutoVolume.kt`, test `audio/LoudnessTest.kt`. Modified: `playback/PlaybackService.kt`, `ui/settings/SettingsScreen.kt`, `HANDOFF.md`.
- Behavior: Settings > Sound > Auto volume, off by default. Quiet songs are boosted with `LoudnessEnhancer`; loud songs are unchanged. The current and next song are measured in the background and the result is remembered (DataStore, not the database).
- Loudness: 0.4 s windows, silence ignored, quietest 20% and loudest 10% dropped, at most the first 10 minutes. `[ASSUMED]`: target -14 dB RMS, max boost 10 dB.
- The first time a song plays unmeasured (e.g. picked by hand), the boost fades in after a few seconds.
- Events (S21) need no change: the effect follows whatever the player plays. Check the Pivot clips (S29) against the boost.
- Schema unchanged (version 1).
- AI check: 39 tests pass on a plain JVM. The new audio code type-checks against the Android 23 SDK plus stand-ins for Media3 and DataStore (`KEY_PCM_ENCODING`, API 24, is not in that SDK). Settings screen: stand-ins only. `PlaybackService.kt` not checked. No real build.
- Acceptance checks: (1) Switch on, play a quiet song: it gets louder within a few seconds. (2) A loud song sounds the same. (3) Switch off: the quiet song drops back at once. (4) Next/Previous and screen-off playback work as before. (5) The switch stays on after restarting the app. (6) The three settings rows open the right screens.

## Earlier: S14 to S17 review (Dec 13)
- The user cannot test right now and asked for a review and polish. S14, S15 and S17 are untested on the phone `[OPEN]`.
- Modified: `ui/events/EventTimes.kt`, `EventEditor.kt`, `EventsScreen.kt`, `EventTimesTest.kt`, `HANDOFF.md`. No change to `engine/*` or `PulseNavHost.kt`.
- Changes: the date dialog scrolls (landscape); OK is disabled with no date; event times follow the phone's 12/24 hour setting (`formatEventStart(start, zone, is24Hour, locale)`); the name field says it is required.
- AI check: 34 tests pass on a plain JVM. The two screens now type-check against hand-written stand-ins for Compose and Android. That is not a real build.
- Known, not changed: rotating in the instant a new event is being saved could allow a second Save and a duplicate. See also the S15 known limits.

## Earlier: S17 (Dec 13)
- Remote still at `310c522`; S14 and S15 build results not reported. Paste S14 and S15 before S17.
- **S17 = event list and editor.** C1 results still not reported `[OPEN]`.
- S17 new: `ui/events/EventsScreen.kt`, `ui/events/EventEditor.kt`, `ui/events/EventTimes.kt` (pure Kotlin), test `ui/events/EventTimesTest.kt`. Modified: `ui/nav/PulseNavHost.kt`, `HANDOFF.md`. `ui/PlaceholderScreen.kt` is now unused.
- Behavior: create, edit, delete (with confirm); name, start date and time (optional), length in hours and minutes, pool playlist. Nothing is stored until Save. Back or Cancel discards.
- `[ASSUMED]`: a new event is 2 h long; picking a date alone sets 20:00; a past start time is allowed with a note.
- Schema unchanged (version 1). No new queries.
- AI check: `EventTimes.kt` compiled and tested (33 tests in total pass on a plain JVM). The screens were NOT compiled; the date and time picker signatures were checked against androidx sources on GitHub.
- S17 acceptance checks: (1) Create an event for Dec 31 at 23:00, 2 h, with a playlist: the list shows exactly that. (2) Edit name, time and length, Save. (3) Cancel and Back discard. (4) Delete. (5) Rotate and switch tabs while editing: the fields stay. (6) Swipe the app away, reopen: events are still there.
- Next: C1 checkpoint (Dec 15), then S18 (energy curve editor).

## Earlier: S15 (Dec 13)
- S14 was not on GitHub yet (remote at `310c522`), so S15 builds on the S14 files as delivered. Paste S14 first. S14 build result not reported.
- **S15 = forward planner** (pure Kotlin, no Pivot). No app behavior changes; nothing calls it yet.
- S15 new: `engine/EventPlanner.kt`, test `EventPlannerTest.kt`. Modified: `HANDOFF.md`.
- Signatures: `PLAN_TOLERANCE_MS`; `planEvent(pool, curve, durationMs, seed)`; `Plan(tracks, warnings)`; `PlannedTrack(trackId, startOffsetMs, durationMs, energy)`; `PlanWarning`: `NoTracks`, `PoolTooSmall(coveredMs, eventMs)`, `ArtistRepeats(count)`.
- `[ASSUMED]`: the last track is cut at the event end; no track is started for the last 5 seconds or less.
- Known limits: (1) Selection is greedy, so a tight pool can end with an avoidable artist repeat (it is reported). (2) The seed only decides ties, so "regenerate" (S20) changes nothing when no two tracks are equally close. Decide in S20 whether near-equal energies should count as ties.
- S20/S21 notes: map `PlannedTrack` to `PlanItem`; S21 should fade the cut last track.
- Schema unchanged (version 1).
- AI check: compiled with Kotlin 2.2.10 (warnings as errors), all 26 engine tests passed on a plain JVM. Not run through Gradle.
- S15 acceptance checks: (1) `./gradlew testDebugUnitTest` is green. (2) The app still builds and opens.
- Next: C1 checkpoint (Dec 15; C1 results not reported), then S17 (event list and editor).

## Earlier: S14 (Dec 13)
- The user reports **everything works on the phone** (code up to S13, commit `310c522`). Individual acceptance checks, including the C1 checks, were not reported one by one.
- **S14 = planning helpers** (pure Kotlin). No app behavior changes; nothing calls this code yet.
- S14 new: `engine/Curve.kt`, `engine/Selection.kt`, and under `app/src/test/java/.../engine/`: `CurveTest.kt`, `SelectionTest.kt`. Modified: `HANDOFF.md`.
- Signatures: `UNKNOWN_ENERGY`; `energyAt(curve, offsetMs)`; `Candidate(trackId, artist, energy, durationMs)`; `Candidate.effectiveEnergy`; `Selection(candidate, repeatsArtist)`; `sameArtist(first, second)`; `selectClosest(pool, targetEnergy, random, usedIds, previousArtist)`.
- Behavior: the curve is linear between points and flat outside them. Artist spacing (no back to back) wins over energy closeness, and is dropped only when nothing else is left (`repeatsArtist = true`). Tracks with no length are skipped.
- S15 notes: map `Track` to `Candidate`; pass one `Random(seed)` through the whole plan; `engine` uses `EnergyPoint` from `data/repo/EventRules.kt`.
- Schema unchanged (version 1).
- AI check: compiled with Kotlin 2.2.10 (warnings as errors) and all 17 tests passed on a plain JVM with JUnit 4.13.2. Not run through Gradle or Android Studio.
- S14 acceptance checks: (1) `./gradlew testDebugUnitTest` is green. (2) The app still builds and opens.
- Next: C1 checkpoint (Dec 15; checks in Section 10), then S15 (forward planner).

## Earlier: S13 (Dec 12)
- **S13 = event repository**, written ahead of the C1 checkpoint at the user's request. C1 is not done.
- S13 new: `data/repo/EventRepository.kt`, `data/repo/EventRules.kt` (pure Kotlin). Modified: `data/db/AppContainer.kt`, `data/repo/LibraryRepository.kt` (polish), `HANDOFF.md`.
- Signatures: `AppContainer.eventRepository`; `events`, `load(eventId)`, `create(name, durationMs, startAt, poolPlaylistId)`, `update(event)`, `delete(eventId)`, `saveCurve(eventId, points)`, `savePivot(pivot)`, `removePivot(eventId)`, `savePlan(eventId, items)`, `clearPlan(eventId)`; `EventDetails`; `EnergyPoint`; `cleanEventName`, `isValidDuration`, `defaultCurve`, `tidyCurve`, `isValidPivot`.
- Behavior: changing duration, pool, curve or Pivot deletes the stored plan. `[ASSUMED]`: default curve ramps from 40 to 80; duration is 1 minute to 24 hours; the Pivot build-up may not start before the event.
- Shortening an event keeps its curve points and Pivot as they were; S18, S19 and S15 must handle values past the end.
- Polish: rescan now deletes tags left unused by removed tracks.
- Schema unchanged (version 1). No new queries. From a read of the entities against Sections 6 and 8.2, no schema change looks necessary before C1.
- AI check: `EventRules.kt` and `EventRepository.kt` compiled and tested on a plain JVM with stand-in database classes. `AppContainer.kt` and `LibraryRepository.kt` were not compiled. No screen uses the repository yet.
- S13 acceptance checks: (1) The app builds and opens. (2) Playlists, tags and energy are still there. (3) Rescan works. (4) The existing `PulseDatabaseTest` passes (optional).
- Next: C1 checkpoint (Dec 15), then S14.

## UPDATE (S12 written, Dec 12 chat)
- **S12 = bulk tagging**, the rest of S11. The session table has no S12 card; the user said to follow this file, which listed bulk tagging next.
- S12 modified: `data/repo/TagRepository.kt`, `ui/library/BulkActions.kt`, `ui/library/LibraryScreen.kt`, `HANDOFF.md`. No new files.
- Behavior: in select mode, "Tag…" adds typed or existing tags to every selected track. It only adds, it never removes (remove one track at a time in the track sheet). Select mode ends after adding. The selection bar now has two rows.
- New signatures: `TagRepository.addTags(trackIds, tagNames, onDone)`; `BulkTagDialog(count, knownTags, onConfirm, onDismiss)`; `SelectionBar` gained `onTag`.
- Schema unchanged (version 1). No new queries.
- AI check: the `addTags` logic was compiled and tested (Kotlin 2.2.10, stand-in database classes, `Dispatchers.Unconfined` in the test copy). The two UI files got a syntax check only. The app was not built.
- S12 acceptance checks: (1) Select 3 tracks, Tag…, type "chill, night", Add tags: "Tagged 3 of 3". (2) The tag filter shows them. (3) Add the same tags again: "Tagged 0 of 3". (4) Tick an existing tag chip for another track. (5) A track's earlier tags are still there. (6) Rotate with the dialog open: it stays.
- Status of S11 build and tests: not reported to the AI `[OPEN]`.
- Next: C1 checkpoint (Dec 15).

## Earlier: S11b (Dec 12)
- The user reports **S10 worked**. S11a is still untested, so S11a and S11b ship together.
- S11b new file: `ui/library/BulkActions.kt` (`SelectionBar`, `AddToPlaylistDialog`).
- S11b modified: `ui/library/LibraryScreen.kt`, `ui/library/LibraryGate.kt`, `data/repo/PlaylistRepository.kt`, `ui/library/TrackSheet.kt`, `playback/PlayerController.kt`, `HANDOFF.md`.
- S11b behavior: "Select" enters select mode; tap or long-press ticks; "All" adds every track shown; "Add to…" picks a playlist or creates one. Tracks stay in the library. Duplicates are skipped. Cancel or Back leaves select mode.
- Fixes found by code review (not reported by the user): (1) Next/Previous now restart playback after a playback error. (2) A cleared genre stays cleared after rescan (stored as ""; this closes S09 known limit 2).
- New signatures: `PlaylistRepository.createWithTracks(name, trackIds)`; `addTracks(playlistId, trackIds, onDone)`; `LibraryScreen(repository, tagRepository, playlistRepository, player, modifier)`.
- Schema unchanged (version 1).
- AI check: `PlaylistRepository.kt` add/create logic compiled and tested with stand-in database classes. The UI and player changes were not compiled.
- S11b acceptance checks: (1) Select 3 tracks in List, Compact and Grid. (2) Add them to an existing playlist. (3) Create a new playlist from a selection. (4) Add the same tracks again: "Added 0". (5) Change a filter while selecting: ticks are kept. (6) Back leaves select mode. (7) Clear a genre, Save, Rescan: it stays empty.
- Still open from S11: bulk tagging (done in S12).

## Earlier: S11a (Dec 12)
- S11 was split (file and size limit): **S11a = filters** (written), **S11b = multi-select, bulk tag, bulk add to playlist** (next).
- S11a is **not yet built or run**. S10 results have not been reported yet `[OPEN]`.
- S11a new files: `ui/library/TrackQuery.kt` (pure Kotlin), `ui/library/FilterBar.kt`.
- S11a modified: `ui/library/LibraryScreen.kt`, `data/db/Daos.kt` (`TrackTagName`, `TagDao.observeTrackTagNames()`), `data/repo/TagRepository.kt` (`tagsByTrack`), `HANDOFF.md`.
- S11a behavior: chips for Genre, Energy, Tag, Untagged, plus Clear. Different kinds must all match; several genres or several tags match any one. Tags and Untagged exclude each other. Tapping a track queues the filtered list.
- `[ASSUMED]`: energy bands are 0-33, 34-66, 67-100, and unset energy counts as 50 (so it shows under Mid).
- S11a signatures: `EnergyRange`; `TrackFilter(genres, energy, tags, untagged)`; `genreKey`, `genresOf`; `List<Track>.applyFilter(filter, tagsByTrack)`; `FilterBar(filter, genres, tags, onChange)`; `TagRepository.tagsByTrack`.
- S11b plan: a "Select" button enters select mode (long-press stays the track editor) `[ASSUMED]`.
- Schema unchanged (version 1). One query added.
- AI check: only `TrackQuery.kt` was compiled and tested (Kotlin 2.2.10, stand-in Track, 10 cases). The new SQL ran on a stand-in SQLite schema. The rest was not compiled.
- S11a acceptance checks: (1) Genre: pick one, then two. (2) Set a track's energy to 80: it shows under High, not Mid. (3) Tag filter shows only tagged tracks; Untagged shows the rest. (4) Combine two filters with a search word. (5) Tap a filtered track: Next stays inside the filtered list. (6) Clear restores all. (7) Rotate or switch tabs: filters stay.

## Earlier: S10 (Dec 12)
- The user reports "everything works" for the S08+S09 code (commit `c2e7d9d`, now on GitHub). Individual S08 and S09 acceptance checks were not reported one by one.
- S10 is written but **not yet built or run**.
- S10 new files: `data/repo/PlaylistRepository.kt`, `ui/playlists/PlaylistsScreen.kt`, `ui/playlists/PlaylistDetailScreen.kt`.
- S10 modified: `data/db/Daos.kt` (`PlaylistSummary`, new `PlaylistDao` queries), `data/db/AppContainer.kt`, `ui/nav/PulseNavHost.kt`, `HANDOFF.md`.
- S10 behavior: create, rename, delete (with confirm). Add tracks from a search-and-tick picker inside the playlist. Drag the handle to reorder; the row menu also has Move up, Move down, Remove (fallback if drag misbehaves). Tap a track or Play to queue the playlist.
- A track can be in a playlist only once `[ASSUMED]`.
- S10 signatures: `AppContainer.playlistRepository`; `PlaylistRepository.playlists`, `entries(playlistId)`, `create(name)`, `rename`, `delete`, `addTracks(playlistId, trackIds)`, `remove(itemId)`, `reorder(itemIds)`; `PlaylistEntry(itemId, track)`; `PlaylistSummary(id, name, trackCount)`.
- Schema unchanged (version 1). Only queries were added.
- AI check: the new SQL was run on a stand-in SQLite schema. The Kotlin was not compiled. Drag reorder is the riskiest part.
- S10 came to about 750 changed lines, over the 600-line rule.
- S10 acceptance checks: (1) create, rename, delete a playlist. (2) Add 15 or more tracks. (3) Drag a row up and down, including the top row and past the screen edge; leave the tab and return, the order stays. (4) Tap a track: it plays and Next follows the playlist order. (5) Remove a track. (6) Swipe the app away, reopen: playlists are still there.
- Next: build and test S10, then S11 (filters and bulk tagging).

## Earlier: S09 (Dec 11)
- S07 is committed and was tested on the phone (works well). **S08 was not tested by the user's choice** (small change). Remote `main` was still at `s07` when S09 was written, so S08 may not be on GitHub yet. `[OPEN]`
- S09 is written but **not yet built or run**.
- S09 new files: `data/repo/TagNames.kt` (pure Kotlin), `data/repo/TagRepository.kt`, `ui/library/TrackSheet.kt`.
- S09 modified: `ui/library/LibraryScreen.kt`, `ui/library/LibraryGate.kt`, `data/db/AppContainer.kt` (file sits in `data/db/`, package stays `com.example.pulse_music_player`), `data/db/Daos.kt` (added `TagDao.deleteUnused()`), `HANDOFF.md`.
- S09 behavior: **long-press** a track in any library view opens a bottom sheet with an energy slider (0 to 100, "Clear" resets to not set), tags, genre and BPM (30 to 300, or empty). Editing energy sets `energySource = USER`. Tags are stored lowercase with single spaces, max 30 characters. The list view shows "· energy N" once energy is set. Schema unchanged (version 1).
- S09 signatures: `TagRepository.allTags`, `tagsFor(trackId)`, `save(trackId, TrackEdit, tagNames)`; `TrackEdit(energy, energySource, bpm, genre)`; `normalizeTag`, `parseTagInput`, `parseBpm`; `LibraryScreen(repository, tagRepository, player, modifier)`; `AppContainer.tagRepository`.
- Known limits: (1) fixed in the audit: tags with no tracks are deleted on save (`deleteUnused`). (2) Clearing a genre makes the file's genre come back on the next rescan (the scanner keeps `old.genre ?: file.genre`). (3) Long-press is taken by the editor; S11 multi-select must pick another gesture or a select mode button. (4) The sheet is not available from Now Playing yet.
- AI check: only `TagNames.kt` was compiled and tested (plain JVM: 8 tag and 10 BPM cases). The rest was not compiled.
- Audit (Dec 12, no phone access): S07 to S09 code was checked against the real library sources on GitHub (Media3 main 1.11.1, Compose and DataStore from androidx main). These exist with the signatures used: `Player.Events.containsAny`, `setMediaItems(list, index, pos)`, `seekToDefaultPosition(index)`, `MediaSessionService.onTaskRemoved(Intent?)`, `ModalBottomSheet`, `rememberModalBottomSheetState(skipPartiallyExpanded)`, `Slider`, `FilledIconButton`, `combinedClickable`, `HapticFeedbackType.LongPress`, `addPathNodes(String)` with `ImageVector.Builder.addPath`, `preferencesDataStore`, `BackHandler`. `DataStore.edit` and the `*PreferencesKey` helpers (core module) were not in the checked source and are written from memory. Confirmed: a restored, unprepared queue exposes the current item's title (ExoPlayerImpl builds metadata from the current item), so the mini-player should show it. The project pins Media3 1.10.1 and the check used 1.11.1, so a small difference is possible.
- Audit fixes: queue saves run in a scope that outlives the service (`QueueStore.saveAsync`), seeks while paused are saved (`EVENT_POSITION_DISCONTINUITY`), the track sheet no longer adds its own keyboard padding (ModalBottomSheet already does), screen readers announce "Edit track" for the long-press, unused tags are removed on save.
- S09 acceptance checks: (1) long-press opens the sheet in List, Compact and Grid. (2) Set energy to 80, Save: the list row shows "energy 80", and sorting by Energy puts it first. (3) Add tags "chill, night drive": reopen, both are there as chips. (4) Another track's sheet suggests those tags. (5) BPM 20 shows an error and disables Save. (6) Rescan keeps energy, BPM and tags. (7) Rotate with the sheet open: it reopens on the same track.
- Next: build and test S09 (and S08 if the user wants), then S10 (manual playlists).

## Earlier: S08 (Dec 11)
- S07 is committed (`s07`) and was built and run on the phone: the user reports it works well (mini-player, Now Playing, icons, app icon). Lock-screen controls and swipe-away playback not reported. `[OPEN]`
- S08 is written but **not yet built or run**.
- S08 new files: `playback/QueueRestore.kt` (pure Kotlin), `playback/QueueStore.kt` (DataStore, plus the shared `Track.toMediaItem()`), `ui/settings/SettingsScreen.kt`.
- S08 modified: `playback/PlaybackService.kt`, `playback/PlayerController.kt` (private `toMediaItem` moved to `QueueStore.kt`), `ui/nav/PulseNavHost.kt`, `ui/MainScaffold.kt`, `HANDOFF.md`.
- S08 behavior: the service saves the queue (ids, index, position) on queue and track changes, on play or pause, every 10 s while playing, and when the app is swiped away. When the service starts with an empty player it restores the queue **paused**. Deleted tracks are dropped. Notification permission (Android 13+) is asked once, the first time music plays. Settings tab shows battery-optimization help and buttons that open system settings.
- S08 signatures: `SavedQueue`, `RestorePlan`, `planRestore(saved, known)`, `encodeIds`, `decodeIds`; `QueueStore.save(queue)`, `QueueStore.load()`; `Track.toMediaItem()`; `SettingsScreen(modifier)`.
- Already covered by Media3 defaults, so there is no S08 code: headset button handling (MediaSession) and resume after calls (`handleAudioFocus = true`). These still need a real test.
- AI check: only `QueueRestore.kt` was compiled and tested (8 restore cases, plain JVM). The rest was not compiled (no Android libraries available to the AI).
- Unverified assumption: a paused, restored queue shows its title in the mini-player before play is pressed. If it shows "Nothing playing", tell the AI.
- S08 acceptance checks: (1) play a track, swipe the app away, reopen: the track and position come back paused. (2) Force stop the app in system settings, reopen: same. (3) Unplug headphones: pauses. (4) Phone call: pauses, resumes after. (5) Headset play/pause button. (6) 30 minutes screen-off playback. (7) Notification prompt on first play (Android 13+).

## Earlier: S06 (Dec 11)
- S06 files: new `ui/library/LibraryScreen.kt`, `ui/library/LibraryQuery.kt`; modified `ui/library/LibraryGate.kt` (permission gate only), `ui/nav/PulseNavHost.kt` (tabs keep their state), `HANDOFF.md`.
- S06 signatures: `LibraryScreen(repository, player, modifier)`; `List<Track>.search(query, sort)`; `LibrarySort`; `LibraryView`; `formatDuration(ms)`.
- Search, sort and view are not saved across app restarts.
- AI check: only `LibraryQuery.kt` was compiled and tested (plain JVM with a stand-in Track class).
- The S04 commit changed `AppContainer.kt` to package `...data.db`, which broke the reference in `PulseApp.kt`. S05 restored package `com.example.pulse_music_player` (the file still sits in `data/db/`).
- Project: ~/AndroidStudioProjects/PulseMusicPlayer. minSdk 26, compileSdk/targetSdk 37, AGP 9.5.3, Kotlin 2.2.10, Media3 1.10.1, Room 2.8.5, KSP 2.3.10.
- Phone: Android 17 `[DECIDED]`. Do not ask again.
- Database: version 1, 9 tables. `exportSchema = false` and destructive migration stay until C1 (Dec 15).
- S04 files: `data/scan/MediaScanner.kt`, `data/repo/LibraryRepository.kt`, `ui/library/LibraryGate.kt`.
- S05 files: new `playback/PlaybackService.kt`, `playback/PlayerController.kt`; modified `AndroidManifest.xml`, `AppContainer.kt`, `ui/library/LibraryGate.kt` (temporary playback test buttons).
- S05 signatures: `AppContainer.playerController`; `PlayerController.state: StateFlow<PlayerState>`, `connect()`, `play(tracks, startIndex)`, `togglePlayPause()`, `next()`, `previous()`, `seekTo(ms)`, `positionMs()`.
- Android 17 silences background audio without a suitable foreground service. For targetSdk 37 that service must be started while the app is visible or by a user action. Check this in S21 and S23 before relying on a background or alarm-triggered start. See developer.android.com/about/versions/17/changes/bg-audio
- Quirks: material icons do not resolve (text glyphs used). Problems tab may show false `java.io.Serializable` errors; trust the Build tab. Give full folder paths for every file.
- The AI can `git clone` the repo and read all files, when its tools allow it.

---

## 0. Instructions for the AI reading this

1. **Do not restart planning.** The plan is set. Continue from `docs/new-year-plan.md`. The CURRENT STATUS block at the top names the next step.
2. **Respect the tags.** `[DECIDED]` = confirmed by the user. `[ASSUMED]` = assumed and not contradicted; confirm if it matters. `[OPEN]` = unresolved; ask one question at a time.
3. **You cannot build or run the app.** Write code as **complete files** the user pastes into Android Studio, builds, and tests on a real phone. The user reports results back.
4. **Standing rule for code replies:** list every file as **new**, **modified**, or **unchanged**. Max about 5 files and about 600 lines per session. If a task is bigger, split it and say so.
5. **Complete files only.** No diffs, no "rest unchanged" placeholders.
6. **Do not invent library versions or APIs.** Use what the user's template and `libs.versions.toml` contain. If unsure about an API, say so and choose the conservative option.
7. **Be honest about risk.** Flag hard parts early and propose the documented fallback.
8. **Keep the scope.** Nothing is planned after New Year, so a new idea needs the user to swap something out, or it is dropped.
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

## 2. Current status

See the CURRENT STATUS block at the top.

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
| AI features | `[DECIDED]` none built in | Song graphs use an algorithm. Leftover names can be copied to an AI chat by hand. |
| AI workflow (agent loop) | `[DECIDED]` | Claude Code on the personal Windows PC edits, builds and tests. |
| Name of the Pivot feature | `[ASSUMED]` | "Pivot". Alternatives discussed: twist point, aura point. |
| Auto DJ | `[DECIDED]` dropped | The final mix covers what the event needs. |
| Static vs living feeds | `[DECIDED]` dropped | No work after New Year. |
| Energy values | `[DECIDED]` | An automatic graph per song. A manual value can still adjust it. |
| Phone Android version | `[DECIDED]` | Android 17. |

---

## 5. Scope

**Added on Dec 27** `[DECIDED]`: export and restore, song graphs, Pivot alignment to a song's moment, placed songs, final mix, mass rename, editable title and artist, 8 templates. Details in `docs/new-year-plan.md`.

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
- **Pivot (last):** one clock time per event. Backward planning puts the drop track on the exact time. Pivot editor. Pivot timing on a real phone.
- Rehearsal mode: starts an event with a Pivot a few minutes away, for testing.
- Basic theme (light and dark only).

### 5.2 Fallbacks (in order)

1. **Live playback with fades** if the mixer does not work by the end of Dec 28.
2. **Pivot off** if the Pivot isn't reliable by Dec 29. The user starts the Pivot song by hand.
3. **Plain playlist** in the planned order. Last resort.

### 5.3 Not planned

There is no work after New Year `[DECIDED]`. Dropped: several Pivots, speed graph, built-in LLM features, Pivot sound effects, live crossfade, skipping inside the mix, AI Builder, recipes, gap analysis, wishlist suggestions, living feeds, generated audio, deep customization.

---

## 6. Event and Pivot design (v1)

This section describes the code as it was on Dec 27. `docs/new-year-plan.md` packages C, D and E change 6.1, 6.3, 6.4 and 6.5.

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

- Destructive migration is no longer allowed. The code still permits it until package B of `docs/new-year-plan.md` removes it.
- One planned change: version 1 to 2, with a real migration and exported schema JSON. Export the user's data first.

### 8.4 Dependencies

- Media3 (ExoPlayer, session), DataStore (preferences), WorkManager. Room with KSP, versions matching the user's template Kotlin version. Versions in use (libs.versions.toml): Media3 1.10.1, DataStore 1.2.1, WorkManager 2.11.2. Template: AGP 9.5.3, Kotlin 2.2.10. Room 2.8.5 and KSP 2.3.10 were added in S03.
- No OkHttp or serialization needed in v1.

---

## 9. Session plan

Replaced on Dec 27 by `docs/new-year-plan.md`. The old schedule is in the Git history.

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

### S18 · Energy curve editor · WRITTEN Dec 18 (not built or tested)
- Goal: Canvas view with draggable points, add and remove, time axis. Read-only view for reuse later.
- New: `ui/events/CurveEditor.kt`, `CurveView.kt`, plus `CurveEdit.kt` (pure Kotlin rules). Verify: 20 points drag without jank.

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

### S19 · Pivot editor · WRITTEN Dec 19 (not built or tested)
- Goal: bottom sheet for time (clock or offset), build-up length, style, drop track (auto or chosen). Validation: Pivot inside the event window; build-up fits; supply warnings.
- New: `ui/events/PivotSheet.kt`, plus `PivotEdit.kt` (pure Kotlin rules).

### S22b · Pivot controls on Live screen
- Goal: show time to Pivot; buttons to move the Pivot ±1 or ±5 minutes; re-plan after changes.
- Touches: `LiveScreen.kt`.

The unfinished cards S23, S29, S37, S38, S40 and S41 were replaced by `docs/new-year-plan.md`.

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
| Scope creep | Cut order in `docs/new-year-plan.md`; a new idea must replace something |

---

## 13. New Year's Eve checklist

See section 6 of `docs/new-year-plan.md`.

---

## 14. First steps in a new session

1. Read the CURRENT STATUS block above and `docs/new-year-plan.md`.
2. Compare them with `git log` and the code, and report any mismatch.
3. Continue with the next package.
