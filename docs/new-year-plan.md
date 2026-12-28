# Pulse: New Year's Eve plan

Agreed with the user on December 27, 2026. This is the current plan. It replaces the old session plan in `HANDOFF.md`.

Tags: `[DECIDED]` the user confirmed it. `[ASSUMED]` the AI filled it in; change it if it turns out wrong.

## 1. Goal

On December 31, 2026 the guests hear a planned set of songs that fits the mood all evening, with one song's big moment (for example the solo in Dream On) landing exactly on midnight. It is a surprise for them. `[DECIDED]`

There is no work after New Year. Whatever is not finished by December 30 is dropped, not postponed. When two things compete, choose what the guests will hear. `[DECIDED]`

## 2. Decisions

| Decision | Why |
|---|---|
| `[DECIDED]` Export and restore of all library data comes first | It protects names and playlists before the database changes |
| `[DECIDED]` The event plays as one prepared audio file, the **final mix** | Exact timing, real overlaps, and every transition can be heard beforehand. A live crossfade needs two players in sync all night |
| `[DECIDED]` No skipping or requests inside the mix; pausing and rejoining on schedule must work | The mix is fixed. A request can be played separately, then the user rejoins |
| `[DECIDED]` Energy graphs come from an algorithm on the phone | A text model can't hear a song. Pulse already decodes songs to measure loudness |
| `[DECIDED]` Mass rename is a must-have | Many files came from a VK music bot in Telegram and have very bad names |
| `[DECIDED]` Mass rename also renames the files on the phone, to `Artist - Title` (Dec 28; replaces "only inside Pulse") | The user wants the real files to have good names. Android asks for permission first, and Pulse keeps the old names for undo |
| `[DECIDED]` Pulse shows the title large with the artist below it | The user's choice |
| `[DECIDED]` A folder view next to the playlists, with the same folders as on the phone (Dec 28) | The user's request |
| `[DECIDED]` One Pivot per event | One midnight |

**Not planned:** several Pivots, speed graph, built-in LLM features, Pivot sound effects, live crossfade, skipping inside the mix.

## 3. Schedule

| Day | Work, in order | Done when |
|---|---|---|
| Dec 27 | A. Export and restore. B. Database version 2. First phone test. C1. Mix test with 3 songs. D. Song graphs | The export file is saved outside the app, and the test mix sounds smooth on the phone |
| Dec 28 | E. Pivot alignment, song choice, placed songs. C2. Full mix | A chosen moment lands within 1 second of its Pivot |
| Dec 29 | F. Mass rename and details. G. Templates and event editor. H. Polish. First full rehearsal | An event runs correctly with the screen off |
| Dec 30 | Fixes only. Create and listen to the final mix. Feature freeze | The user approves the mix and copies it to a second device |
| Dec 31 | No code changes | Midnight |

**Cut order if time runs short:** volume graph, then graph zooming, then templates from 8 to 3. Never cut export and restore, Pivot alignment, the mix (or its fallback) or mass rename.

**Fallback:** if the mixer does not work by the end of December 28, play the plan live with fades at quiet points. The live player already fades shortened songs out over 3 seconds; it must also start the Pivot song early so that its moment hits the Pivot.

## 4. Work packages

### A. Export and restore (first, on the unchanged database)

**Export.** Settings gets "Export library data". It saves one JSON file through Android's file picker, so the file survives uninstalling Pulse. It never contains music. `[DECIDED]`

- Every track: file name, folder, size, length, MediaStore id, title, artist, album, genre, year, energy and its source, BPM, big moment, tags (favorites are a tag).
- Every playlist: name, creation date and its songs in order. Repeated songs stay repeated.
- Every event: name, start, length, playlist, energy curve and Pivot. `[ASSUMED]`
- A format version, the app version and the export date. Later versions also save custom names, placed songs and manual moments. Song graphs are left out because they can be calculated again.

**Restore.** `[ASSUMED]` Settings gets "Restore from file". An export is of no use without it.

- Match songs by folder, file name and size; then by file name and length; then by title, artist and length. Never by MediaStore id alone, because it can change. If two songs match equally well, report them instead of guessing.
- Show a summary before changing anything: songs matched, songs not found, playlists and events to restore.
- Merge, never wipe. A playlist with the same name and the same songs is not added twice. One database transaction: all or nothing.
- Refuse a file from a newer format version, or a damaged one, with a clear message.

**Order on the phone matters:**

1. Check which computer's debug key signed the Pulse that is on the phone. Android refuses an update signed with another key. **Do not uninstall it to get past this: that deletes everything.** If it is a debug build, copy its database out first with `adb` and `run-as`.
2. Install the build with export, still on database version 1.
3. The user exports and keeps the file outside the phone too.
4. Only then install a build with database version 2.

**Done when:** export, clear the data on an emulator or spare install, rescan and restore gives back the same names, tags, playlists in order, and events. Unit tests cover the file format, the matching, Cyrillic text and a damaged file.

### B. Database version 2

- Before changing any entity, turn on `exportSchema`, set a schema folder and save the version 1 schema.
- Write `MIGRATION_1_2` and remove `fallbackToDestructiveMigration()`. Test the migration with real version 1 data.
- Make all changes in this one step, including tables whose feature may be cut. `[ASSUMED]` design:

| Change | Purpose |
|---|---|
| `tracks.customTitle`, `tracks.customArtist` (nullable) | Names set by the user or mass rename. Null means use the file's name. Rescans never touch them |
| `tracks.dropOffsetMs` (exists, unused) | The song's big moment |
| `tracks.momentByUser` | The analysis must not overwrite a moment the user set |
| New `track_graphs`: trackId, algorithm version, step, and separate loudness, brightness and activity values | The energy graph |
| New `placed_songs`: eventId, trackId, atOffsetMs | Songs the user puts at a fixed time |
| New `volume_points`: eventId, offsetMs, gainDb | Volume graph |
| `plan_items`: `songStartMs`, `overlapMs` | Where in the song playback starts, and the overlap with the song before |

**Done when:** version 1 data survives the update, and a rescan keeps custom names.

### C. Final mix

**C1, test with 3 songs.** This is the riskiest part, so it comes before anything that depends on it. Media3's export tool does not support crossfades, so Pulse has its own mixer:

decode each song, convert to 44.1 kHz stereo, apply gain and fades, add the overlapping parts, limit peaks, encode to AAC, write an M4A file.

- Work in small blocks. Hours of uncompressed audio do not fit in memory.
- Use equal-power fades and a peak limiter, so overlaps neither dip nor distort.
- The mixing maths is pure Kotlin with unit tests. Only decoding and encoding use Android.
- Measure how long it takes and how large the file is, and estimate a full event from that. At 256 kbps an hour is about 115 MB.
- The test must include an MP3, a second format or sample rate if the library has one, and a mono file if there is one.

**C2, full mix.**

- "Create final mix" shows progress, can be cancelled, and continues with the screen off. It checks free space first.
- Songs are cut only at quiet points or natural drops in energy, found from the graphs. Overlaps are a few seconds. The Pivot song is never cut shortly before or during its moment.
- Loudness is evened out for the whole mix with one fixed gain per song. Auto volume must be off for the mix, or it would be applied twice.
- Playback starts the file at the point the clock says, corrects drift, and rejoins on schedule after a pause.
- Listening check: a list of all transitions. Tapping one plays from 10 seconds before it.
- "Save a copy" exports the mix for another device or player.
- If the plan changes, the old mix is marked out of date and is never played without a warning.

**Done when:** the user can't point out a bad transition, and the Pivot moment is within 1 second.

### D. Song graphs

- One pass through each song, sharing the decoder with the loudness measurement. Per second: loudness, brightness, and how much new sound starts (beat activity). Smooth them and combine them into 0 to 100.
- Values must be comparable between songs as well as inside one song.
- Suggest the big moment: the strongest lasting rise into a high-energy part. It is only a suggestion; the user can correct it to the second.
- Runs in the background for the whole library, shows progress, resumes after a stop, and starts with the songs of the current event.
- A manual energy value moves the song's whole graph up or down; its shape stays. `[ASSUMED]`

**Done when:** Dream On shows a quiet start and a clear late rise, and the graphs of Enter Sandman and For Whom The Bell Tolls look right to the user. Adjust the weights with songs the user knows.

### E. Planner

- The Pivot song starts early, so that its moment hits the Pivot. Today it starts at the Pivot and `dropOffsetMs` is ignored.
- Songs are chosen by comparing their graph with the event's curve over the time they play, not by one number.
- If no Pivot song is chosen, prefer one whose start fits the mood before it and whose moment is strong. High average energy is not required.
- Today `curveWithPivot` forces energy up during the whole build-up. That contradicts the user's main template, where the music stays low until the Pivot song rises by itself. The curve the user drew must win.
- Placed songs keep their time. The planner fills around them, and warns if two overlap.
- Keep: no repeats while there are enough songs, no same artist twice in a row, the same seed gives the same plan.

**Done when:** unit tests with random pools put every moment within 1 second of the Pivot or return a clear warning.

### F. Mass rename and track details

1. **Clean:** remove bot names, links, underscores, track numbers and labels like "(Official Video)"; repair broken Cyrillic; split "Artist - Song".
2. **Check:** look up names in MusicBrainz, at most one request per second. This sends song names to MusicBrainz, so say so and let the user skip it. Never put the user's personal details in the request.
3. **Review:** old and new names side by side, with a checkbox each. Uncertain ones start unticked. Apply all together, with undo.
4. **Leftovers:** copy the remaining names as numbered text, paste them into any AI chat, and paste the answer back. Check the pasted numbers and show the same review.

- **Files on the phone:** the file becomes `Artist - Title` with its old extension. `[DECIDED]` Characters that Android does not allow in file names are replaced, and two files never get the same name. The names inside the music files (tags) are not rewritten. `[ASSUMED]`
- Android 11 and newer ask once for a whole group of files. If the user refuses, nothing changes.
- The old file names are kept, so undo also works for the files. Export the library again after renaming, because restore looks for songs by file name first.
- The details sheet gets editable title and artist, and "Use the file's name".
- Two layouts for lists: large title with small artist below it (default) `[DECIDED]`, or "Artist - Song" (only if time allows).
- Search, sorting, the notification and the artist-spacing rule use the custom names.
- The user's worst names (Dec 27), to be turned into tests. The right-hand columns are `[ASSUMED]` from the user's notes:

| Now (title; artist line if known) | Title | Artist |
|---|---|---|
| `Bon Jovi - Always (Official Music Video)` | Always | Bon Jovi |
| `Aerosmith - I don't wanna miss a thing`; `Niche Films` | I Don't Wanna Miss a Thing | Aerosmith |
| `Chop Suey!, Chop Suey!`; `System of a Down, System of a Down` | Chop Suey! | System of a Down |
| `Come Out And Play (Keep 'Em Separated)` | Come Out and Play | The Offspring |
| `Do I Wanna Know  Arctic Monkeys`; `Unknown Artist` | Do I Wanna Know? | Arctic Monkeys |
| `Dream - Adrenaline [ft. PmBata] (Official Music Video)` | Adrenaline (ft. PmBata) | Dream |
| `NEONI - Darkside (Lyrics)` | Darkside | NEONI |
| `The_Offspring_Your'e_Gonna_go` | You're Gonna Go Far, Kid | The Offspring |
| `VIHODA NET` | Выхода нет (not critical) | from the lookup |
| `What I ve Done (Cover  RADIO TAPOK)  Linking Park` | What I've Done (RADIO TAPOK cover) | RADIO TAPOK or Linkin Park: ask in the review |

- Some titles are only random digits. Nothing can be read from those, so they go to the leftovers.
- The artist in the title beats the artist line when they differ, because the line can hold an uploader ("Niche Films"). `[DECIDED]`
- Text in parentheses goes unless it belongs to the real name: "Good Riddance (Time of Your Life)" keeps it. `[DECIDED]` Rules alone can't tell these apart, so unknown parentheses are decided by the MusicBrainz check or start unticked.

**Done when:** the user's 10 names come out right or are listed as leftovers, and a rescan and an export with restore both keep the result.

### G. Templates and event editor

- An event can be made from a playlist or from selected songs. Selected songs become a playlist with the event's name. `[ASSUMED]`
- Suggest a length from the total length of the songs. The user can change it.
- Curve points can be dragged, or time and energy typed. The Pivot time can be typed to the second.
- Zoom and pan the graph. Placed songs can be moved on it.
- Volume graph (first to be cut): a separate view with small changes only, built into the mix.
- Templates fit any length. Times before and after the Pivot are stretched separately, so the peak always sits on the Pivot. All can be edited, or the user starts empty.

Shapes `[ASSUMED]`, except the first, which the user described. Numbers are energy.

| Template | Before the Pivot | Pivot | After |
|---|---|---|---|
| Slow burn | Steady 70, small rise to 75 at one third, long fall to 35 | 100 | 90, slow fall to 25 |
| Steady climb | 35 rising evenly to 85 | 100 | 85, falls to 50 |
| Two waves | 50, up to 80, down to 40, up to 85 | 100 | 75, falls to 40 |
| Late night | 60 falling to 40, short rise to 70 | 100 | 60, falls to 20 |
| Party all night | 75 to 85 throughout | 100 | 90, stays above 75 |
| Calm evening | 30 to 40 throughout | 80 | 50, falls to 25 |
| Rollercoaster | 70, 40, 80, 45 | 100 | 60, 85, 40 |
| Warm-up and stay | 40 rising to 70 by half, steady 70 | 100 | Steady 80, short fall to 50 |

If only 3 fit in the time: Slow burn, Steady climb, Party all night.

### H. Polish

Use the polish skill on the screens in this order: event editor, final mix and live screen, Now Playing, library, playlists. Loading, empty and error states first, then spacing and wording. No new features.

## 5. Rehearsals

Log each one in `HANDOFF.md`: date, screen on or off, battery saver, seconds off at the Pivot, what went wrong.

1. Dec 29: a short event with a Pivot a few minutes away, screen off.
2. Dec 29 or 30: the same with battery saver on, and a pause in the middle.
3. Dec 30: the real mix on the real speaker, with the real phone. Listen to every transition. A Bluetooth speaker adds a delay, so check midnight against a clock.

## 6. New Year's Eve checklist

- The final mix is approved, on the phone, and copied to a second device.
- Phone charged and plugged in, Do Not Disturb on, Pulse excluded from battery optimization.
- Speaker connected and tested at party volume.
- The clock is set automatically. The mix is started with the app open.
- A phone alarm shortly before midnight, as a reminder to check.
- Backup: the copied mix in another player, started by hand at the time noted for it.
