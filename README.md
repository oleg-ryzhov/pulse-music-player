# Pulse

Pulse is a music player for Android that plays the music files on the phone. It can also plan the
music for a whole event, so that one song's big moment lands on a chosen second, such as midnight.

This file explains what the app does and how it is built. Other documents:

- [docs/VERSIONS.txt](docs/VERSIONS.txt): what changed in every version
- [docs/new-year-plan.md](docs/new-year-plan.md): what is planned next
- [HANDOFF.md](HANDOFF.md): detailed working notes for whoever continues the development

Pulse needs Android 8.0 or newer. It has no ads and no account. It uses the internet for one thing
only: if you press "Search online" while cleaning up song names, it sends those names to
[MusicBrainz](https://musicbrainz.org), a free music encyclopedia.

## What it can do

### Music
- Opens on the folders of the phone, laid out exactly as they are there. A folder can be played,
  shuffled, queued or added to a playlist, including the folders inside it.
- The same music can also be seen as songs, albums or artists. Songs come as a list or a grid, and
  can be sorted and filtered by energy, genre and tags.
- Folders can be managed (Android 11 or newer): make a folder, rename it, move it, remove an empty
  one, and move one or several songs to another folder. See [Managing folders](#managing-folders).
- Search looks through all of the music.
- Swipe a song right to play it next. Press and hold to select several songs, then queue them, tag
  them or add them to a playlist.
- The three-dot menu opens the song's details: title, artist, energy, BPM, genre, tags and its energy
  graph.

### Managing folders
- **New folder** makes a folder inside the open one. Android does not tell music players about
  folders without music, so Pulse remembers the folders you make and shows them as "Empty".
- **Move to folder…** is in a song's menu and in the bar for selected songs. A folder's menu has
  **Rename…**, **Move to…** and, for an empty folder made in Pulse, **Remove folder**.
- Songs can only be moved into the Music folder or below it. Android refuses most other places, and
  stops counting a file as music in places such as Podcasts or Ringtones. Songs can be moved out of
  any folder, such as Download.
- A moved song keeps its tags and playlist places. Nothing is copied or deleted. If the folder
  already has a file with the same name, the moved one is called "name (2)".
- Android asks for permission before files change. At most 2,000 songs move at once.
- Not possible: moving between the phone's own storage and an SD card, and moving covers and other
  files that are not songs. Those stay in the old folder.

### Player
- Plays in the background, with controls in the notification and on the lock screen.
- A small player above the tabs shows the current song. Tap it for the full player.
- Swipe the cover to change songs. The queue can be reordered, cleared and saved as a playlist.
- Shuffle, repeat, favorites and a sleep timer.
- Auto volume (in Settings) turns quiet songs up.

### Playlists
- An addition to the folders: create, rename, reorder and delete playlists. Deleting a playlist never deletes music.

### Cleaning up song names (new in 1.4)
- Settings > Clean up song names finds names such as `01. Artist_-_Song [@some_bot].mp3` and suggests
  better ones. Every new name is shown first, and only ticked songs change.
- The files on the phone are renamed to `Artist - Title`. Android asks for permission. Pulse shows the
  title large with the artist below it.
- Unclear names can be typed, searched online, or copied into any AI chat and pasted back.
- The last rename can be undone. The music and the information inside the files never change.
- Renaming files needs Android 11 or newer. On older phones only the names in Pulse change.

### Song energy graphs (new in 1.3)
- Pulse listens to every song once and draws how its energy changes from start to end.
- It suggests up to three **big moments**, best first, for example the start of a solo. The first one is
  used unless another is picked. The moment can also be moved on the graph or typed. A moment the user
  chose is never replaced by a suggestion.
- Measuring happens in the background. Settings shows the progress.

### Events
- An event has a start time, a length, a playlist and an energy curve: calm here, lively there.
- The **Pivot** is the event's most important second. One song starts early, so that its big
  moment is heard exactly then. The user chooses the song, or Pulse finds one.
- The other songs follow the curve by their energy graphs. A song that has to be shortened is cut
  where the music is quiet or falls. A song can also be given a fixed time.
- When the playlist is up to 30 seconds too short, the plan warns and the event starts that much later. The
  Pivot keeps its time.
- With **Relative graph** on, only the shape of the curve counts. It is stretched over the energies the
  playlist really has, and a slider chooses which part of them it uses. This setting is stored on the
  phone only and is not part of the library export.
- Three ready-made curves (Slow burn, Steady climb, Party all night) fit any length, with their peak at
  the Pivot. They can be changed afterwards.
- The plan can be previewed. During the event Pulse can join at the right place, skip, pause and
  return to the schedule, and move the Pivot.

### Final mix (new in 1.6)
- **Create final mix** turns the plan into one file: every song at its planned second, smooth
  transitions, and the same volume throughout. It goes on with the screen off and can be cancelled.
- The event then plays this file by the clock. After a pause it jumps back to the schedule. There is
  no skipping and no moving the Pivot in a mix.
- Tap a song in the plan to hear how it comes in, from 10 seconds before.
- When the plan changes, the mix is marked as out of date, and the event plays song by song until a new
  one is made. It also plays song by song if the file cannot be read.
- Save a copy puts the file anywhere, for example to play it from a computer.

### Mix test
- Settings > Mix test joins 3 songs into one file with smooth transitions. It is a quick way
  to judge the transitions. Both steps, checking and mixing, show their progress.

### Keeping data safe
- Settings > Export library data saves names, tags, playlists and events to a file. It does not
  contain the music.
- Restore from file brings them back. It adds what is missing and never deletes anything.
- Share error log sends crash details to an app the user chooses.
- **Uninstalling Pulse deletes its playlists and tags.** Export first.

## How it is built

Kotlin, Jetpack Compose (screens), Media3 (playback), Room (database), DataStore (small settings)
and WorkManager (background work). The code is in
`app/src/main/java/com/example/pulse_music_player/`:

| Folder | What is in it |
|---|---|
| `engine/` | Planning, energy graphs, mixing and the rules for song names and folders. Plain Kotlin without Android, so it is easy to test |
| `audio/` | Reads songs as raw sound, writes M4A files, measures loudness and energy |
| `playback/` | The playback service, the queue, auto volume and running an event |
| `data/db/` | Database tables, queries and migrations. `AppContainer` creates the app's shared objects |
| `data/scan/`, `data/repo/` | Finding music on the phone; reading and changing the library, playlists and events |
| `data/backup/` | Export and restore |
| `data/names/` | Renaming songs and files, undo, and the MusicBrainz search |
| `data/files/` | Moving songs and folders, remembering new folders, and what renaming and moving share |
| `data/graph/`, `data/mix/` | Measuring the library in the background; making the test mix and the mix of an event |
| `diagnostics/` | The error log |
| `ui/` | All screens, one folder per area. `ui/theme/` has the colours and text sizes, `ui/components/` the titles, rows and buttons that all screens share |

### How a song becomes a graph
1. `SongDecoder` turns the file into raw sound.
2. `GraphMeter` measures loudness, brightness and the amount of new sound over time.
3. The three values are saved in the database. `SongEnergy` combines them into 0 to 100 and looks
   for the big moments: a rise that stays up, or a strong hit inside a part that is already loud. The
   formula can be improved without measuring again.

### How a song gets a better name
1. `NameCleaner` removes links, bot names, track numbers and labels such as "Official Video", and
   finds out which part is the artist. It marks the names it is not sure about.
2. `NameReview` holds the list on the screen, so typed names survive a visit to another tab.
3. `SongRenamer` first writes the old names to a file (`RenameLog`), then changes the database, then
   renames the files one by one. Two files in a folder never get the same name.

### How a mix is made
1. Every song is checked for its loudness and for silence at its start and end. For an event the song
   graphs already have this. `EventClips` turns the plan into clips without changing its times.
2. `Mixer` overlaps the songs, fades between them and evens out their volume. `Limiter` prevents
   distortion.
3. `M4aWriter` saves the result. Reading, mixing and saving run at the same time on separate
   threads to save time.
4. `EventMixStore` keeps the file together with the plan it was made from. `MixService` keeps the
   phone awake while an event is mixed.

## Build and test

```
./gradlew testDebugUnitTest assembleDebug
```

The app is then in `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions runs the same command
on every push. Tests that need Android are in `app/src/androidTest/` and run on an emulator.

Android only installs an update that is signed with the same key as the installed app. That key is
kept out of this repository on purpose.
