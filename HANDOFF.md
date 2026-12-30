# Pulse: Project Handoff (updated Dec 29, 2026)

## CURRENT STATUS (Dec 30)

**The plan is `docs/new-year-plan.md`.** `[DECIDED]` Where this file disagrees with it, the plan wins.
The goal is a surprise for the guests on December 31. No work is planned after New Year. `[DECIDED]`

**Version 1.6.2 (versionCode 9), on `main`.** It holds every package below; the older `package-*` branches are parts of it.

| Package | State |
|---|---|
| A. Export and restore, B. Database version 2 | Done; the user confirmed both on the phone |
| C1. Mix test | Done; on the phone 3 songs took 0:54 to mix and 0:19 to check, "the actual transition is also good" |
| C2. Final mix of an event | Written, checked on the emulator only |
| D. Song graphs, up to 3 ranked moments | Graphs work on the phone; the ranking is new |
| E. Pivot alignment, song choice, placed songs | Written, checked on the emulator only |
| F. Mass rename, folders first, new look | The user likes the look; renaming checked on the emulator only |
| Folder management (new, rename, move, remove) | Written, checked on the emulator only |
| G. Templates and event editor | Three templates only: Slow burn, Steady climb, Party all night |
| Relative graph and late start (1.6.1, asked for by the user on Dec 30) | Written, unit tested, tried on the emulator |

**1.6.2 (Dec 30)** raises the longest late start from 30 s to 5 minutes. Unit tests passed; not tried on the emulator or phone, not reviewed.

**Last checks of 1.6.1 (Dec 30):** 276 unit tests passed, 0 failed. The 21 emulator tests were not run again for 1.6.1. By hand on the emulator with made-up songs: the Relative graph switch is saved with the event; an event 12 s short warned, stayed silent for 12 s and started from the beginning of the song at full volume; resuming after a pause; playing a mix of the same plan. `/code-review high` covered the relative graph, but not the late start, which was only read again by hand.

**Last checks of 1.6 (Dec 29):** 267 unit tests and 21 emulator tests passed, 0 failed. The emulator tests ran on the APK signed for the phone.
Walked through on the emulator with made-up songs: moving songs and folders (Deny, Allow, rotation, while playing), a taken folder name, empty folders, mass rename of 12 songs and its undo, curve editor, Pivot settings, plan preview, placed songs, making the final mix, an out-of-date mix, rehearsing the Pivot with a pause, search and Back, large text, dragging in the queue, the sleep timer. `/code-review high` found 7 problems; all are fixed.

**Not tested:** final mix, Pivot timing, folder changes and mass rename on the real phone; the relative graph with real music; the late start with a Pivot, only covered by unit tests, and with the screen off; an SD card; the look of the progress notification; a mix of several hours.

**Next step**
1. The user has tried 1.6 with real songs (no details given). Now 1.6.2 is installed over it, and the relative graph tried in the real event.
2. Rehearsals from section 5 of the plan; log them in the table below.
3. Dec 30: fixes only, make and approve the final mix, feature freeze. Dec 31: no code changes.
4. Not built from package G, only if the user asks before the freeze: an event from selected songs, a suggested length, typed curve points, a Pivot time typed to the second, moving placed songs on the graph, the other 5 templates. The volume graph and graph zooming were first in the cut order.

### Rehearsal log

| Date | Screen | Battery saver | Seconds off at the Pivot | Problems |
|---|---|---|---|---|
| none yet | | | | |

---

## 0. Instructions for the AI reading this

Numbers 3, 4, 5 and 12 were removed; `CLAUDE.md` refers to the numbers, so they stay free.

1. **Do not restart planning.** Continue from the status above and the plan.
2. **Respect the tags.** `[DECIDED]` = confirmed by the user. `[ASSUMED]` = chosen by the AI and not contradicted. `[OPEN]` = unresolved.
6. **Do not invent library versions or APIs.** Use `gradle/libs.versions.toml` and the current docs.
7. **Be honest about risk.** Flag hard parts early and propose the documented fallback.
8. **Keep the scope.** A new idea has to replace something, or it is dropped.
9. **Ask at most one question per reply.**
10. **Accounts and restrictions.** Do not sign in for the user, do not handle passwords or keys, and do not help get around school or device restrictions.
11. **Keep replies short.**

---

## 1. Project snapshot

- **App:** Pulse, a personal project, not published. `[DECIDED]` Native Android: Kotlin, Compose, Media3, Room, DataStore, WorkManager. minSdk 26, targetSdk 37. No Hilt.
- **Package:** `com.example.pulse_music_player` `[DECIDED]`
- **Music:** audio files on the phone, read through MediaStore. No streaming. `[DECIDED]`
- **User:** Oleg. Fluent in English and Russian, based in Cyprus.
- **Core goal:** a reliable local player with **events**: a playlist, an energy curve and a **Pivot**, the second at which one song's big moment is heard, for example midnight. `[DECIDED]`
- **Deadline:** December 31, 2026. `[DECIDED]`

## 2. Documents

`README.md` explains the app, `docs/VERSIONS.txt` explains every version in plain words. The user asked for both; update them with every change. `[DECIDED]`

## 3. Environment

- Built on the user's Windows PC (16 GB RAM, 4 threads) with Claude Code. Do not run a heavy build and the emulator tests together.
- **Phone:** Samsung Galaxy A16, Android 17. No USB debugging, so no adb: copy the APK over USB file transfer (MTP) and let the user install it. Problems are seen through Settings > Share error log.
- **Signing:** builds use `pulse-debug.keystore` in the project root when it is there. Git ignores it. The phone accepts only updates signed with it, so a git worktree needs a copy before building for the phone.
- **Do not uninstall Pulse from the phone before its data is exported.**
- **Emulator:** start it with `-no-snapshot` (its saved state hangs) and turn off its Google apps, or it overloads and Android kills the tests. After starting the app, wait about 6 seconds.
- **Gradle filter trap:** `--tests "*settings*"` is expanded to `settings.gradle.kts` by the Windows wrapper and silently matches nothing. Use the class name.
- Debug builds are set not debuggable, so that Android optimizes them; the mixer is much slower otherwise.

## 4. Decisions

| Item | Status | Detail |
|---|---|---|
| AI features | `[DECIDED]` | None built in. Leftover names can be copied to an AI chat by hand |
| Song energy | `[DECIDED]` | A measured graph per song; a value set by hand shifts it |
| The drawn curve wins | `[DECIDED]` | No forced build-up before the Pivot, so "Build-up" and "Style" left the Pivot settings. The database still has the columns |
| Files renamed on the phone | `[DECIDED]` | `Artist - Title` with the old extension; tags inside the files are not rewritten `[ASSUMED]` |
| Online name search | `[DECIDED]` | MusicBrainz, at most once a second, only when the user presses it. The request names only the app and its version; no contact address |
| Relative graph | `[DECIDED]` | A switch per event with a range slider. Kept out of the database and the export `[ASSUMED]`, to keep a change this late small |
| Big moments | `[DECIDED]` | Up to 3 ranked suggestions. The rule was tuned on three songs `[ASSUMED]` |
| Folder management | `[ASSUMED]` | Android 11+ only. Targets only inside `Music`, because Android refuses most other places. Folders are never merged, a rename that changes only upper or lower case is refused, at most 2,000 songs at once, nothing is copied or deleted |
| Final mix | `[DECIDED]` | No skipping and no moving the Pivot inside it. An out-of-date mix never plays without a warning |
| Dropped | `[DECIDED]` | Auto DJ, living feeds, several Pivots, speed graph, Pivot sounds, live crossfade, AI Builder, recipes, wishlist, deep customization |

## 5. Fallbacks for the evening, in order

1. The saved copy of the final mix in another player or on a second device, started by hand at the noted time.
2. The event played song by song, with fades. This happens by itself when there is no usable mix.
3. The plain playlist, and the Pivot song started by hand.

## 6. How events work

- **Plan:** `engine/EventPlanner.kt` puts the Pivot song so that its moment is exactly at the Pivot, keeps placed songs at their time, and fills the gaps with songs whose graph fits the curve. Shortened songs are cut where they are quiet. The same seed gives the same plan. Warnings are `PlanWarning`.
- **Late start:** with up to 5 minutes (`LATEST_START_MS`) of music missing, the first song starts that much later (`PlanWarning.StartsLate`). Songs at fixed times and the Pivot never move, so only the music before them can wait. Without a mix, `EventConductor` plays the first song silently meanwhile (from the beginning again when it gets halfway), so that Android does not refuse to start it.
- **Relative graph:** `relativeCurve` in `engine/Curve.kt` stretches the drawn curve over the range the user chose, measured against the usual energies of the playlist. `EventMusic` does this just before planning, so the stored curve never changes and the planner knows nothing of it. The setting is in `RelativeGraphStore` (DataStore), and changing it deletes the plan.
- **Energy per part:** `SongShape` holds the graph of a song. Only the first part of a very long song is measured (`GRAPH_LIMIT_MS`).
- **Final mix:** `EventMixer` turns a plan into one M4A through `EventClips`, `Mixer`, `Limiter` and `M4aWriter`, and `EventMixStore` keeps it with the plan it was made from. `MixService` keeps the phone awake meanwhile.
- **Playing:** `EventConductor` follows the clock, joins late at the right place and returns to the schedule after a pause. Without a mix it can also skip and move the Pivot, and plans the rest again.
- **Templates:** `ui/events/CurveTemplate.kt`. Times before and after the Pivot stretch separately, so the peak is always at the Pivot.

## 7. Screens

Tabs: Music (folders first, then songs, albums, artists), Playlists, Events, Settings. Held sideways, the tabs are a rail on the left (`isShortScreen`). Shared rows and buttons are in `ui/components/Components.kt`, colours in `ui/theme/`.

## 8. Architecture and data

| Folder | Job |
|---|---|
| `engine/` | Planning, graphs, mixing, name and folder rules. Pure Kotlin, unit tested |
| `audio/` | Android's decoder and encoder, loudness, measuring a song |
| `playback/` | `PlaybackService`, `PlayerController` (the queue), `EventConductor`, auto volume |
| `data/db/`, `data/repo/`, `data/scan/` | Room (version 2) and `AppContainer`, repositories, MediaStore scan |
| `data/graph/`, `data/mix/` | Measuring the library with WorkManager; the test mix and event mixes |
| `data/files/`, `data/names/` | Moving files and folders; renaming songs, undo and the online search |
| `data/backup/`, `diagnostics/` | Export and restore; the error log |
| `ui/` | One folder per area |

Tables: `tracks`, `track_graphs`, `tags`, `track_tags`, `playlists`, `playlist_items`, `events`, `curve_points`, `pivots`, `plan_items`, `placed_songs`, `volume_points` (unused). Schemas are saved in `app/schemas/`. Changes need a real migration; destructive migration would wipe the user's data.

**Traps in the code**
- `Track.momentByUser` with no moment means the user removed it. A suggestion or a restore must not bring it back.
- `Track.title` and `Track.artist` return the custom name when there is one, else the file's (`fileTitle`, `fileArtist`).
- A renamed or moved file must keep its MediaStore id, or a scan deletes the song with its tags and playlist places.
- Mixes are in `noBackupFilesDir`. In `filesDir` they would use up Android's 25 MB backup limit and stop the playlists from being backed up.
- `EventMixer.start` takes the plan as a parameter, because the stored plan in `EventMusic` is old right after a new one is saved.
- Raw values are stored in `track_graphs`, so the energy formula can change without measuring again.

## 9. Known issues and limits

- Moment suggestions are often good, not always. A song with several strong places can get another order than a person would choose; any moment can be set by hand.
- Restore recognises an event only by its creation time and looks for songs by folder, file name and size first. After moving or renaming many files, export again.
- After a mass rename the mini player shows the old title until another song plays or the app restarts.
- Songs without an album tag keep their old folder name as album after a move. That name comes from Android.
- The export does not contain the relative graph setting; after a restore it is off.
- Covers and other files that are not songs stay in the old folder. No moves between the phone and an SD card.
- An event is forgotten if Android kills the app; press Join live again. Events do not start by themselves at the start time.
- A Bluetooth speaker adds a delay. Check midnight against a clock.

## 10. Risks

| Risk | Mitigation |
|---|---|
| Android stops playback before the Pivot | Foreground service; leave Pulse out of battery optimization; rehearse with the screen off and battery saver |
| The mix has a bad transition | Listen to each on Dec 30: tap a song in the plan |
| Late changes break something | Feature freeze on Dec 30 |

The checklist for the evening is section 6 of `docs/new-year-plan.md`.

## 11. First steps in a new session

1. Read the status above and `docs/new-year-plan.md`.
2. Compare them with `git log` and the code, and report any mismatch.
3. Continue with the next step.
