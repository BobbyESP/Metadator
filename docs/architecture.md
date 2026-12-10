# Architecture

## Modules

Metadator is split by responsibility, not by kind. Each engine has a contract module (`*:api`,
plain Kotlin) and one or more implementations; features see the contracts only.

```
app ──────────────► every module (the only place implementations are named)
feature:* ────────► core:*, *:api
core:domain ──────► core:model, core:common, tags:api, library:api, lookup:api, lyrics:api,
                    player:api, analytics:api
tags:taglib ──────► tags:api, library:api (opens files through AudioFileOpener)
lookup:* , lyrics:lrclib ─► their api, core:network
```

Why more modules than a single app module: the engines are interchangeable (TagLib today, maybe
another tag library tomorrow; several metadata sources), and the API/implementation split is what
lets one be swapped in one line of DI (`app/.../di/AppModules.kt`) without touching features. It
also keeps the domain plain Kotlin, so the logic that protects users' files is tested on the JVM
in seconds.

`AndroidFeatureConventionPlugin` enforces the rule: a feature that depends on an implementation
or on another feature fails the build.

## Layers

- **Domain** (`core:domain`): use cases and pure logic. `SaveTagChangesUseCase`,
  `RestoreBackupUseCase`, `LoadEditHistoryUseCase`, `LoadTrackUseCase`, `LookupService`, `BatchRunner`, `FindBatchLyricsUseCase`, `TrackPositions`,
  `FileNamePattern`, library filtering and grouping.
- **Ports** (`*:api`): `TagReader`, `TagWriter`, `TagBackupStore`, `AudioLibrary`, `TrackTagCache`,
  `AudioFileOpener`, `AudioFileInfo`, `WriteAccess`, `MediaIndexer`, `MetadataProvider`,
  `ArtworkDownloader`, `LyricsProvider`, `PlayerController`, `Analytics`. A few ports only the
  domain needs live there instead, like `LyricsDrafts`, implemented in `:core:data`.
- **Implementations**: TagLib, MediaStore, Room, DataStore, cache files, Ktor, Media3, Firebase Analytics (Play
  only, see [analytics.md](analytics.md)).
- **Presentation** (`feature:*`): screens and ViewModels.

The library is MediaStore's, completed from the files (`TagCompletedAudioLibrary`). Android's
scanner does not index every tag of every format: a FLAC's `DATE` never becomes a year, and before
Android 11 there is no album artist or genre at all. A song with a field MediaStore has no value
for has its tags read once, and what was read is cached in Room (`track_tags`) against the file's
modification date and size. MediaStore's values always win; the file only fills the gaps, so
"Needs attention" means the file itself lacks the field. The first scan of a large library reads
thousands of files: the list is shown at once, then emitted again at most once a second while
files are read and once when the pass ends, since every emission re-runs the library's filtering,
sorting and grouping. A change to MediaStore's list cancels the pass and starts a new one. A song
completed once is the same object in every later list until its tags, its file or MediaStore's row
for it change, so two lists alive at once do not hold two copies of the library.

What the library lists is the user's to narrow or widen (Settings, Library), in two separate
places. `AudioQuery` (`library:api`) says which audio counts as a song: music always, plus, each
on its own option, recordings, podcasts, audiobooks and any other audio that is not a ringtone,
alarm or notification sound (`includeNonMusic`), and ringtones, alarms and notification sounds
(`includeSystemSounds`, off by default). `MediaStoreAudioLibrary` follows it as a flow, so flipping
an option re-queries without waiting for MediaStore to change; the `WHERE` it becomes is built in
one place, `audioSelection`, a pure function tested on the JVM, so another way to narrow or widen
the query is a field of `AudioQuery` and a clause there. Excluded folders are not part of
the query: `ScopedAudioLibrary` (`core:domain`) wraps the library and filters its lists
by `UserSettings.excludedFolders`, so every tab, the search, "Needs attention" and the batch
selection lose a folder together and get it back with no new query. Excluding a folder excludes
its subfolders.

Files the app cannot edit (MIDI, AMR, tracker modules…) are left out the same way, unless the user
turns on "Files Metadator can't edit" (`UserSettings.showUnsupportedFormats`). The formats it can
edit are one list, `EditableFormats` (`tags:api`): the formats TagLib opens, by extension and by
MIME type, and a file counts when either is on the list, because MediaStore derives the MIME type
from the extension and is wrong for some files (a generic `application/octet-stream`). It is a
filter in `ScopedAudioLibrary` and not a clause of the query so that it is one Kotlin predicate,
tested on the JVM, instead of a second spelling of the list in SQL that only a device exercises,
and so that turning it on needs no new query. The cost is that MediaStore still returns the rows
of those files. `observeFolders()` leaves them out of its counts too (a folder of MIDI files is not
a folder of songs) unless they are shown: `AudioFolder` carries both counts, all the files and
the ones the app can edit, and `MediaStoreAudioLibrary` counts them with a query of its own that
reads only the folder, the file name and the MIME type, deciding by the same
`EditableFormats.canEditFile`. Counting folders never lists the songs, so it starts no second
pass of tag reading. A file that is shown anyway says "Can't be edited" with
its format in its row, and never counts under "Needs attention" (`Track.needsFixing`), since
nothing could be done about it. Only lists are filtered: a song asked for by id or by file (opened from another
app, or reached through a batch) is still found. The settings page lists folders from
`AudioLibrary.observeFolders()`, which counts before the exclusions so a folder left out can be
put back; folders are keyed by their path relative to the volume, as MediaStore spells it, which
is only a way to tell them apart and never opens a file. The order of the wrappers is
`ScopedAudioLibrary(TagCompletedAudioLibrary(MediaStoreAudioLibrary))`, set in one place,
`deviceLibrary` (`core:domain`). The completing library forgets what it read from a file only
when the song leaves its source, so it must see every song on the device: were it above the
narrowing, leaving a folder out would delete its rows from `track_tags`, and putting it back would
read every file again while "Needs attention" jumped up and down. The cost is that files in
excluded folders are read once too, in the background. A file in a format the app cannot edit is
never opened: `EditableFormats` lists what TagLib can read, so there would be nothing to fill.

When every folder with songs is left out, the library is empty by the user's choice, not because
there is nothing to list, and says so instead of "No songs yet": `ObserveAllFoldersHiddenUseCase`
(`core:domain`) compares the folders before the exclusions with `excludedFolders`, and the
library's empty state then offers a way to Settings, Library (`LibrarySettings`) to put one back.

Songs are found and ordered by what the tags say, which for a file with no tags is a guess from its
name, so the file name is a first-class handle (`LibraryQueries.kt`): the search matches it, the
extension included (`.flac` finds FLAC files), next to the tags; sorting by it (`TrackSort.FileName`)
reads the numbers in a name as numbers and ignores case and accents, so `2 - B` comes before
`10 - A`; and "Show file names" (Settings, Library) adds it to every song row (`TrackListItem`) as
a line of its own, cut in the middle so the extension stays visible. It is a line and not a
replacement of the title: the title is what the song is called, the name is what the file is.
The library's sort and search survive process death in the `SavedStateHandle`.

What the library screen shows is computed off the main thread in two tiers, so a keystroke does
not redo what only a new library changes (`LibraryPresentation.kt`, `core:domain`). When
`observeTracks()` emits, the view model builds a `LibrarySnapshot`: the formats, the "Needs
attention" count and, the first time something is searched, a `LibrarySearchIndex` with each song's
normalized search text (normalizing a song's fields is what makes a search expensive, and it does
not change between keystrokes). Then `LibraryPresenter` turns a snapshot, a filter and a sort into
the lists. It filters with the index and builds the albums, artists and folders once per filter and
snapshot; they depend on which songs are visible and never on their order, so a change of sort only
reorders the songs. `filtered(filter)` without an index gives the same result and stays for
callers that filter once. The view model runs the presenter in `mapLatest`, and the presenter
checks for cancellation between steps, so fast typing drops the work for the older text instead of
queuing it. A finished presentation waiting for the main thread is replaced by a newer one
(`conflate`): each holds the whole library, and a queue of them filled the heap on large libraries
in 2.2.1. The state keeps the presented lists in one `LibraryView`, compared by identity, since the
state is compared on every change on the main thread.

On screen, the library's lists run under the navigation bar: the Scaffold's content takes only the
top bar and the sides, and each list leaves room at its end for the bar and for what floats there
(the player's bar, the selection toolbar), so its last item scrolls clear of them. Each tab keeps
its own scroll state, hoisted above the tabs, so switching tabs keeps the place in each. The search
bar stays; the tabs and the filters under it are a header over the list (`QuickReturnHeader`) that
leaves as the list scrolls down and comes back as soon as it scrolls up. It moves only by what the
list scrolled, through nested scroll, so a list too short to scroll never hides it, and it is moved
while placing: scrolling recomposes nothing. A header left half hidden settles to the nearer end,
but hides only once the list has scrolled past it, never leaving a gap above the first item. It
shows again when the tab, the filters or the sort change, and when focus reaches it. The header
keeps the screen's surface color when the list is scrolled: Material's scrolled tone
(`surfaceContainer`) is the color of the tabs and the search field, which would melt into it. It is
frosted over the list, and the list goes out of focus gradually at both ends (`fadingFrost`): under
the header once it has left its top, so its first row is sharp there, and toward the navigation bar
until its end shows. The list is a blur source of its own, a sibling of the header and the strips.
Measured on a phone, the blur adds about 3 ms of GPU to a frame while the list moves and nothing
while it is still.

Albums and artists tell names apart by one rule, `groupingKey` (`core:common`): trimmed, in one
Unicode form and in lower case, so "The Beatles" and "The beatles" are one artist and one album
artist, and "Café" and "Cafe" stay apart. A collection shows the spelling most of its songs use,
the smallest one when they tie. Orders never depend on the order of the input: every sort ends on
the song id, a missing value goes last in both directions, equal album titles are told apart by
the album artist and then the key, and equal artist and folder titles by the key. Sorting songs by album goes album,
album artist, year, disc, track, so two albums with one title are not interleaved; by artist it
adds the year after the album for the same reason.

`LookupService` asks every enabled provider at once and merges their candidates into one ranked
list, each candidate once by provider and id: the results sheet keys its rows by them, and a
provider can repeat one (MusicBrainz lists a release once per disc the recording is on).

Ranking (`rank`, `lookup:api`) only weighs what every provider can tell, so none is favoured:
title, artist and album compared without their decorations ("(Remastered)", "(Deluxe Edition)",
"feat. …"), every credited artist, duration, the version a title names (live, remix, karaoke,
cover… against a song that is not one), compilations against the original release, and other
providers listing the same recording (same ISRC, or same title, artist and duration). A query with
no artist is also read as "Artist - Title", and a leading track number is ignored. Ties go to the
candidate with more metadata, then to the earliest release.

The version is read from the title and from the candidate's `version`, which a provider fills when
the title does not say it: MusicBrainz gives every recording of a song the same title and tells
them apart in `disambiguation` ("live, 2024-10: Radio City Music Hall", "Dolby Atmos mix"). Its
release types count too (`Spokenword`, `DJ-mix`, `Compilation`), and `Live`, `Remix` and `Demo`
only for a recording that does not describe itself. When the query names a performance, its words
are looked for in the candidate's version and album, so "(Live From Radio City Music Hall)" finds
that concert before any other live recording. The results sheet shows `version` under the title.

Results, not exceptions: everything the user can cause or fix (no permission, file gone, format
not supported, offline) is a sealed result the UI can explain.

## ViewModels

`BaseViewModel<Intent, State, Effect>` (`core:ui`):
- `state`: one immutable `StateFlow`.
- `effects`: commands for whoever is on screen now; dropped if nobody listens, since a command
  carried out later would act on whatever the user is doing by then.
- `messages`: snackbars; buffered until shown, since losing one is a silent failure.

ViewModels never hold a `Context`. `StringProvider` gives them text; ports give them Android work.
System prompts (permissions, MediaStore's write request) are shown by `ActivityResultHost`, to
which each activity lends its launchers in `onCreate`; the one on screen shows them, and a use case
suspends until the user answers.

## Navigation

One back stack, one Navigation 3 `NavDisplay` (`MetadatorNavDisplay`), keys in
`core:navigation/Keys.kt`. Scene strategies decide the layout: overlays first, then
list-detail, which puts the editor beside the library on wide windows. Destinations are told
whether they share the window (`LocalPaneContext`), never measure it. The list-detail scaffold is
told not to move the focus to the pane it shows (`paneDirective` in `MetadatorApp`): it would give
it to the library's search field, and open the keyboard, on every rotation to a wide window.

The back stack is saved instance state, which crosses a Binder transaction of at most 1 MB. The
batch keys can hold the whole library, so they keep it as a `FileList`: each shared prefix once and
8 bytes per file. Its `toString` is a digest, because Navigation 3 names an entry's saved state
after its key's text. A key that carries a list must do the same.

The editor's and the batch keys also say where they were opened from (`Source`, for usage data). The
editor's leaves it out of `equals`, `hashCode` and `toString`: the same file is the same destination.

Every transition between screens is in `NavigationMotion`:

- **Forward**: the new screen springs in from the end, over the old one, which moves a quarter of
  the way, shrinks a little and fades. **Backward** is the reverse. Both run on the theme's motion
  scheme: the default spatial spring for what moves and the effects springs for the fades. Not the
  slow spring Material suggests for a full screen: a screen is changed too often to wait for it.
  The springs are given a threshold of one pixel, or the transition, with both screens composed,
  would outlast the motion.
- **Predictive back**: the screen shrinks under the finger and shows the one behind, then leaves
  the way the finger goes. `NavDisplay` seeks this transition by the gesture's progress and plays
  what is left of it once released, so it is tweens of one length: each spring would run through
  its own time under the same finger. With gesture navigation every back goes through it.
  Meanwhile the screen behind is out of focus (`BehindTheGesture`, an entry decorator over
  `Modifier.outOfFocus`): most at the start, sharp once uncovered. The blur is a layer that exists
  only during the gesture, and is driven while drawing.

`androidx.navigationevent` must stay at 1.2.0 or later. A popup (a menu, say) is a window with
its own back input, which Compose removes when the window goes. A menu that is closing still takes
a back swipe, and the system's progress animation can report one more frame of it after the
removal. Older versions threw ("This input is not added to any dispatcher"); 1.2.0 ignores it.
Libraries here ask for older versions, so `:core:navigation` declares it.

The entry provider is remembered in `MetadatorApp`. Entries are equal only while their content is
the same instance, and `NavDisplay` finishes a back gesture that was let go only if the scene it
was showing equals the one the stack ends on: otherwise the leaving screen is gone at once.

"Open with Metadator" runs `ExternalEditorActivity` in its own task with only the editor, so
closing it returns to the app that opened the file.

## Snackbars

One `SnackbarHost` (`MetadatorSnackbarHost`, `:core:ui`) serves the whole window, so a message
outlives the screen that raised it. It stays at the bottom, where Material puts it, and gets out of
the way of what is there instead of the other way round:

- **Controls report themselves.** A destination marks what it keeps at the bottom (the editor's
  toolbar, the library's selection toolbar, the batch editor's toolbar) with `Modifier.bottomControl()`,
  after the paddings that position it. The modifier reports the control's top edge in the window to
  the `BottomControls` registry the shell provides (`LocalBottomControls`), and removes it when the
  control leaves the composition. Anything new that floats at the bottom of a screen gets the same
  modifier; nothing else is needed.
- **The host lifts itself** over the highest control, the navigation bar, the player bar (the shell
  passes `PlayerSheetDefaults.CollapsedClearance` while it shows) and the keyboard. A top edge in
  the window already includes the insets, the padding and the slide of an animation, and does not
  care which pane the control is in: in list-detail, the library's toolbar and the editor's both
  count, so a message from either pane covers neither. The host cannot tell which pane a message is
  about, since messages go through one host, and a window-wide lift keeps it clear of both.
- **No recomposition per frame.** The registry is snapshot state read in a `snapshotFlow`: it feeds
  an `Animatable` run with the theme's default spatial spring, and the host's `Modifier.offset` reads
  that while placing. The keyboard's inset is read in the same lambda, so it is followed as it
  animates and not smoothed twice.
- **A message can be swiped away**, either way (`SwipeToDismissBox`), or dismissed with the
  accessibility action every snackbar carries. The action of a message (Undo, Retry) stays a tap,
  and a message that has one lasts long.

A modal sheet or dialog is a window of its own and covers the host.

## Theme

`MetadatorTheme` is `MaterialExpressiveTheme` with `MotionScheme.expressive()` (one instance:
Material keys running shape morphs by their spec) and a color scheme from the wallpaper or a seed
(MaterialKolor). Schemes are cached and built off the main thread. The editor, the player and an
album's or an artist's page nest `MetadatorAccentTheme`, seeded from the cover's dominant color and
harmonized with the app's. That color comes from `ArtworkAccentSource` (`:core:ui`), which keeps
bitmaps out of ViewModels. The editor and the collection pages follow the same setting
(`colorEditorFromArtwork`, *Color from the cover*); a folder has no cover and keeps the app's
colors. The collection pages keep the last accents they found, so going back to one shows its
colors at once. The editor finds its cover's color before the song shows, and holds the song behind
its loading screen (`MetadatorAccentTheme`'s `pending`) for the moment the scheme takes to build:
composing every field in the app's colors and then again in the cover's cost a long frame on every
opening.

A new scheme costs one recomposition of what is under its theme, and nothing else does: what the
theme provides keeps its instance until the scheme changes, so saving an unrelated setting
recomposes nothing. Schemes are swapped, not faded: `ColorScheme` is immutable and its local is
static, so a fade would recompose everything under the theme on every frame. Both activities wait
for the settings before composing, so the default theme is never shown in place of the user's.

Settings keep the 1.x DataStore file name and theme keys, so an update keeps the user's theme.

The type is Instrument Sans, the brand's typeface, bundled as two variable fonts (upright and
italic, weights 400 to 700). `MetadatorTypography` sets every role in it; the display roles and the
two largest headlines are italic, as the brand sets its headlines, and everything read at length
stays upright. `LogotypeStyle` is the wordmark's style, for the app's name where it stands as a
brand (the About page).

The brand's colors are in `BrandColors`: violet, lavender and an acid accent. The app does not use
them directly: it is colored by its theme. Violet is the default seed, and it and lavender color what
the system draws before the app does (the launcher icon and the splash screen, in `:app`'s
resources). The brand guide, logo and exports live in the Figma file *Metadator — Branding*.

### Shared components

`:core:designsystem` holds what more than one screen uses, so the expressive vocabulary is the
same everywhere:

- `ConnectedChoices`: a few exclusive options as a connected button group (the library's tabs, the
  theme mode). Used instead of a tab row or a short radio list.
- `ActionMenu`, `PopupMenu`, `PopupMenuGroup`: menus as floating groups. `ActionMenu` takes a list
  of `MenuAction`s and closes itself before running one. Over a screen they are frosted and lifted
  by a blur halo (see Blur).
- `TonalTextField`: the app's text field, a rounded block of tone with its label inside and neither
  an outline nor an indicator line. Stacked outlines turn a form into a grid of boxes; tone keeps
  the fields apart quietly. Focus raises the tone, `emphasized` tints it with the primary color (the
  editor: what will be written on saving), and `TonalFieldDefaults` has the tones for a field in a
  dialog or a sheet. Stacked fields are a group like the app's lists: each takes its `shape` from
  `GroupShapes` (`itemShape`, or `cellShape` where the group has columns too), and
  `GroupShapes.focusedShape` rounds off the one with the focus, on the theme's spring.
- `ToggleChip`, `ActionChip`: a filter on a list, and a chip that does something. The first is
  Material's filter chip with its expressive shapes, a tick under the finger, and a check once
  chosen; the second never looks selected, so it is not read as a filter that is on. Chips filter
  what a list shows or state a fact (`LabelChip`); they are not how a setting is chosen. A wall of
  pills hides which one is on and leaves no room to say what an option does.
- `FloatingActionToolbar`: the vibrant toolbar with the screen's main action beside it (the editor,
  the library's selection).
- `ActionButtonGroup`: what to do with everything a screen shows, as an expressive button group of
  medium buttons across the width (an album, an artist, a folder: play, edit all, shuffle). The
  primary action keeps its label; the others fall back to their icon where their labels do not all
  fit, which is measured from the text (language and font size change it), and the labeled buttons
  share the row by the length of their labels. The primary one is filled unless the screen's main action is elsewhere (`prominent = false`: the
  editor's cover, on a screen that saves from its toolbar).
- `ShapedIcon`: an icon on a Material cookie that grows out of a circle as it shows, then stays
  still, for empty states, notices and the About page (there, the brand glyph, `MetadatorGlyph`).
- `ExpressiveShapes` (`theme`): the cookies, as Compose's `PolygonShape`, and
  `rememberEntranceMorph`, a `MorphPolygonShape` that settles once. A morph is filled with
  `background`, which follows it, or clipped with `clipMorphing`: `Modifier.clip` and a `Surface`
  keep the outline of their first frames while the size stays the same. They go on solid fills and on
  one prominent picture (an artist on their page, a cookie from the list's circle; a circle below
  Android 13, where a clipped path is not smooth). Never on rows of a scrolling list or on covers.
- `PlayingBars`: the three bars on the row of the song that is playing; still while paused.
- `SectionHeader`, `NavigationItem`, `SwitchItem`, `RadioItem`, `CheckItem`, `SelectorItem`,
  `PlaceholderCard`: grouped lists and what a screen shows instead of content. On a bottom sheet,
  which is the tone of a list row, rows take `GroupedItemDefaults.sheetColors()` and fields
  `TonalFieldDefaults.sheetColors()`, or they lose their shape.

How a setting is chosen:

- on or off: a `SwitchItem`;
- one of a few short options: `ConnectedChoices` when each is a word, otherwise `RadioItem`s, each
  with a line saying what it does;
- one of many, or several of many: a `SelectorItem` showing the current value, which opens the list
  (`RadioItem`s or `CheckItem`s) as a page of the same sheet or screen, sliding in and back;
- a few ready-made values for a text field: a menu on the field's trailing icon.

Settings that only apply while a switch is on unfold under it and fold away with it.

- `RolledIn`: something that turns up by rolling into its place through focus, and leaves the same
  way, at the pace of `ThroughFocus`: the line in the player's lyrics preview, the pills of the editor's
  "needs attention" notice.

Animations use the theme's motion scheme (`MaterialTheme.motionScheme`): spatial specs for what
moves or changes size, effects specs for fades. They are kept for changes of state the user caused
or should notice: a selection, a song starting or pausing, a tab switching.

### Blur

Material has no blur tokens; the `blur` package of `:core:designsystem` is where the app decides
where it blurs, and by how much. Blur stands in for elevation: where Material would cast a shadow
under something that floats over content, the app blurs instead. There are three kinds of blur, for
three jobs. How the package works, what each device gets and what the setting does is in
[blur.md](blur.md); the part that matters here is where each is used.

**A surface floating over content that moves beneath it is frosted, not shadowed.** What is behind
it shows through, blurred, under its Material container color made translucent. The content is
recorded with `Modifier.blurSource`, and the surface applies `Modifier.frosted(source,
containerRole)`. The surface's own container becomes transparent and loses its shadow. That is the
wide player's floating controls, and the menus.

- **The source is a sibling of what frosts it, never an ancestor.** A surface inside its own source
  would blur itself.
- **Content passes beneath the surface padded, not inset**, or there is nothing there to frost.
- **Not while a shared element transition runs.** What travels is drawn in the transition's
  overlay, where a frosted surface flickers: it is its solid color until the transition settles.

**What floats is lifted by a halo, not a shadow** (`Modifier.blurHalo`): the content around the
element goes out of focus, most at its edge, and is sharp again a little further out. Where a
shadow darkens, this softens. The halo follows the element's shape, reaches a little further below
it than above, as Material's light does, and is drawn outside the element without changing its
layout. It takes Android 13 and the full blur level; elsewhere `BlurDefaults.isHaloAvailable` is
false and the element keeps its shadow. The player's bar, the floating toolbars and the menus have
one.

- **Out of the element's own enter and exit animation**, which would scale, slide and clip the halo
  with the element. Animate its `strength` instead.
- **Only while there is one to draw.** A source records its content only while something blurs it,
  so a halo that is not showing is taken off the chain rather than left at strength zero.

Two things are recorded. The shell records every screen (`LocalBackdropSource`) for what floats over
all of them: the player's bar, which is its sibling there, and the menus, which are windows of
their own. A screen with a toolbar of its own records its lists itself, since the toolbar is inside
what the shell records.

**What something opens over goes out of focus** (`Modifier.outOfFocus`): blurred with
`Modifier.blur` and dimmed, by a fraction read while drawing so a gesture can drive it. The shell
does it to everything behind the player as it opens. Below the full blur level it stays sharp, and
only the dim, darker, sets it back.

**What comes and goes as one surface turns into another does so through focus**
(`Modifier.dissolved`): as faint and as blurred as it is absent, sharpening as it shows. It is
`Modifier.blur` too, so unlike a frosted surface it can run during a shared element transition.
The player's sheet does it to what its bar and its full screen do not share.

Below Android 12 nothing blurs: a frosted surface falls back to its container color, nearly opaque,
and what would go out of focus is only dimmed, and more. The same holds wherever the blur level is
`Off` (battery saver, a hot phone), and at `Reduced` only frosted surfaces blur.

## The player

`PlaybackService` is a Media3 `MediaSessionService` with ExoPlayer: background playback, the
system's media notification and lock-screen controls. Its player is built with the audio renderer
and the audio containers only (FLAC, WAV, MP4, AMR, Ogg, Matroska, ADTS, AC-3, AC-4, MP3), so R8
drops the rest of Media3; a new container is one more line there. `Media3PlayerController`
connects to it on first use and exposes a `StateFlow<PlaybackState>`. It is driven from the main
thread, as Media3 requires.

The queue is not kept once the process dies, but what can start the service outlives it: the play
button of a paused notification, and up to Android 11 a headset's. Such a start finds nothing to
play, so Media3 would never call `startForeground`, which Android punishes with a crash. The service
refuses it a session instead, and Media3 then goes to the foreground and stops it at once. Playback
resumption (`onPlaybackResumption`) is not implemented, so the button does nothing.

Shuffle is an order of the queue. ExoPlayer's shuffle mode keeps its random order to itself, so
the queue shown would not be the one played; `QueueShuffler`, in the service, gives the player an
order that shuffles nothing and, when the mode turns on, puts the items themselves in one random
order (`PlayQueue`) around the song that plays. Turning it off puts them back in the order they
came in. The mode is the player's own, so every controller turns it on and sees the same queue:
`Media3PlayerController` reads the queue from the player rather than keeping its own.

The notification carries the app's icon (`ic_metadator_notification`, the launcher's glyph) and,
beside the transport controls, a shuffle and a repeat button. They are custom session commands
the service answers, and their icons follow the player's state.

Both players show the position as a wave that lies flat while paused;
in the full player it is the slider's track.

### One surface, two sizes

The player is not a destination. `PlayerSheet` sits in the app shell over the navigation display
and has two states: a bar over the library and collections, and the full screen. Tapping the bar
opens it, and so does dragging it up: the bar's edges follow the finger out to the edges of the
screen while its corners straighten. Pulling the full player down, or back, closes it.

- It is a shared element transition (`SharedTransitionLayout`) between the two contents of an
  `AnimatedContent`: the bar and the full player.
- The bar's surface and the screen's are one `sharedBounds`, the container, in
  `RemeasureToBounds` mode: its bounds are what animates. What is inside is told to ignore that,
  as the library's own clip-reveal sample does: `skipToLookaheadSize()` so it is laid out once, as
  it will be at rest, and for the full player `skipToLookaheadPosition()` too, so it stays where
  it will be and the container opens over it like a window. Without them everything inside is
  laid out again every frame in bounds that are changing, and the shared elements in it start the
  transition by jumping.
- The cover is a `sharedElement`: the same picture in both, so only the arriving one is drawn.
  Both ask Coil for it under one cache key (`ArtworkImage`'s `cacheKey`), so the one arriving
  starts from the picture already loaded.
- The play button is tied too, and of the two **only the one the sheet is going to is ever
  drawn**, from the first frame. It is a `sharedElement`, laid out again in the changing bounds:
  the two are the same button in the same bounds, so that swap does not show, and it reads as one
  button moving and growing. Never both at once with one fading into the other: each has a bounds
  animation of its own, and seeked as this transition is the two are not in step, so they show
  apart, as a double image. `PlayPauseButton` fills the size it is given and draws its icon at half
  its height, and the bar gives it the whole 48 dp touch target: left to Material's 40 dp container
  inside that target, it jumped to fill it on the first frame of the transition.
- **The song's name is not tied.** In the bar it is beside the cover and in the full player under
  it, so on the way the growing cover passes over where it is: no path keeps a line of text clear
  of a cover that grows over it while staying inside the container. The bar's goes with the rest
  of the bar's own content, and the screen's arrives with the screen's. Both say the same in the
  same style at two sizes (`TrackNameDefaults`, `TextStyle.resizedTo`), and a title too long for
  its line scrolls in the full player instead of wrapping.
  - A new song replaces the old one's pieces through focus, in both players. Its title and artist
    come in a short way from the side (`TrackLine`), the artist a moment after the title; what
    leaves starts slowly and is quickest as it goes, what arrives is quick and slows to a stop.
    Those are tweens on Material's emphasized accelerate and decelerate curves, since a spring
    cannot end at its quickest. Its cover melts into the old one (`TrackArtwork`): the old
    one goes out of focus beneath while the new one shows through it and sharpens, and stays solid
    until covered. The change waits until the new cover is loaded. Nothing is clipped on the way
    but the cover, to its own shape: a blur or a slide cut to a rectangle shows the rectangle.
  - Between two songs the stacked player holds still. The next one's lyrics are unknown while its
    file is read, so what depends on there being synced ones (the preview's place under the name,
    the full screen) stays as it was until then, and the preview then opens or closes if need be.
    `PlaybackState.isPlaying` stays true while the next song buffers, so neither the play button nor
    the cover steps through a pause.
  - While the music plays the full player's cover has a soft glow in a pale shade of its color,
    mostly below it. `TrackArtwork` draws it as part of the cover, so it follows the cover through
    every move and size; `LocalCoverGlow` gives it as much as the sheet is open, which leaves the
    bar's cover without. It is drawn as rings, not as a blur, whose spread differs between
    platforms: a layout that clips leaves `CoverGlowTop` above the cover.
  - The cover steps back while paused, in the full player only. Both covers scale by as much as
    the sheet is open, since a shared element draws only one of the two.
- **One pace for everything.** The container and the two pieces it carries all move on the same
  linear timeline (`timeline()`), which the spring that drives the sheet gives its rhythm. Each
  piece goes from where it is in the bar to where it is in the screen while the container does,
  so it stays where it is in the surface, in proportion: none gets ahead of an edge and is cut by
  it, and the surface reads as one thing growing rather than pieces flying over it. Pieces on arcs
  and curves of their own did get ahead, and were cut by the container's edge.
- What only one of the two has (the bar's name, next button and progress; everything else on the
  screen) is not shared. It goes through focus (`Modifier.dissolved`), by how far open the sheet
  is: the bar's is gone a fifth of the way up, the screen's sharpens into place between 0.45 and
  0.9, and in between there is only the surface, the cover and the play button. The screen's comes
  late on purpose: it is laid out where it will be at rest and the container opens over it like a
  window, and before the surface covers most of the window that window cuts it at every edge.
- Shapes are not animated by shared elements. The container's corner and the cover's are values
  of the same transition (`animateDp`), given to the shape and to the container's overlay clip,
  which shared elements inside inherit.
- `PlayerSheetState` holds a `position` (0 the bar, 1 the screen) and a `SeekableTransitionState`
  that follows it. A drag writes the position in the same frame, with no coroutine per touch
  event, so everything that reads it (the transition, the halo, the blur behind) is never a frame
  behind the finger; a release hands it to a spring with the finger's velocity, and a new touch or
  a new settle cancels the one running. A tap on the bar opens it with a softer spring, since it
  starts from rest and has the whole way to cover. A navigation transition cannot be held halfway
  like this, which is why the full player stopped being a `NavKey`.
- The files: `PlayerSheet.kt` (the module's root package, with the rest of its public API) wires
  the state, the effects and the two contents. The rest is in sub-packages of
  `com.bobbyesp.metadator.feature.player`:
  - `sheet`: the state (`PlayerSheetState`), what the two contents tie together (`SheetPieces`),
    the specs and constants (`SheetMotion.kt`), where the bar rests and its halo (`BarHalo.kt`),
    and the effects that keep the sheet in step with the shell and Back (`SheetEffects.kt`).
  - `bar`: the bar, and the notification permission asked for on the first play.
  - `stacked` and `wide`: the full player's layouts (below).
  - `components`: what several of them show (cover, name, seek bar, controls, queue), and how the
    cover moves between two places.
  - `lyrics`, with `lyrics/motion` (pure timing and motion, unit tested) and `lyrics/render`
    (drawing a sung line); `backdrop`; `immersive` (hiding the controls for the lyrics);
    `preview`.
- The bar's halo is **not inside the bar**: it is a sibling behind the transition, at the place
  the bar rests (`barPlace`, shared by the two so that they cannot disagree), as tall as the bar
  is at rest. The bar is part of an `AnimatedContent` whose contents the shared element transition
  keeps around and draws in an overlay, and Haze lays its effect out against the window: a halo
  inside them could be left behind, or drawn twice when the sheet is let go halfway and turned
  back. The halo is there while the bar is at rest and fades as soon as the sheet moves. It is
  outside the sheet's `MetadatorAccentTheme`: its veil is the color of what it blurs, the screens
  under the player, not the cover's.
- The bounce is the spring running past either end. The transition cannot go past its ends, so
  that excess (`overshoot`) is drawn on the whole sheet: the screen swells slightly, the bar dips.
- The container moves linearly, so its edge stays under the finger. The corners stay round most
  of the way and straighten late.
- The surface is never see-through: the surface leaving keeps its place while the one arriving
  fades in over it.
- The full player's list shares its gesture through nested scroll: at its top, pulling further
  down pulls the player down. The back gesture previews the collapse through `NavigationEvent`.
- The whole sheet, bar included, is inside one `MetadatorAccentTheme` seeded from the cover. It is
  one surface: a color that differed between its two sizes would change halfway through.
- `PlayerSheetExpansion` tells the shell how far open the sheet is, which is what takes everything
  behind it out of focus (see Blur) and sets it back: the screens shrink by up to 6 % as the sheet
  opens. Once the sheet covers the screen the shell stops: the sheet is
  opaque, and what is behind it would be blurred on every frame for nobody to see.

### Layouts

The full player has three layouts (`PlayerLayout`). It is not a destination, so nothing tells it
how much room it has: the shell measures the window and passes the layout that fits.

- `Stacked`: one column with the cover, the name, the line being sung, the controls and the queue,
  or the lyrics over the whole screen (`stacked/NowPlayingContent`).
- `SideBySide`, when the window is at least 600 dp wide and wider than tall: the song and its
  controls on the left, and on the right the lyrics or the queue, chosen with `ConnectedChoices`
  (`wide/NowPlayingWideContent`). Switching slides the new pane in from its chip's side through
  focus.
- `SideBySideCompact`, the same under 600 dp of height (a phone on its side): there is no room for
  the controls under the cover, so they float over the lyrics in a frosted bar.

In the stacked layout, synced lyrics show under the name as a preview (`LyricsPreview`): the line
being sung, drawn as the lyrics draw it but smaller, in a slot two rows tall that draws a longer
line smaller still so the controls never move, with an arrow at its end. A new line rolls in as the
last one leaves. Tapping it, or the lyrics button, opens the lyrics, and the two views are tied in
the sheet's `SharedTransitionScope` under keys of their own (`LyricsMorph.kt`): the cover moves up
into the bar, the play button down into the floating controls, and the line being sung from the
preview to its place in the list. The small cover and name are drawn by the lyrics view under the
bar (`LyricsHeader`), so the cover travels within one view; the name stays where it is and comes in
once the cover has landed, as the bar's "Now playing" does on the way back. The list starts at the
line being sung, and its padding, a share of its own height, is set while it is measured, so the
line's place is right from the first frame, at the end of a song too. The cover travels along a
slight arc (`SlightArc`), everything at Material's emphasized pace (`morphSpec`), and its corners
tighten on the way to the bar's (`MorphingCornerShape`). The line is set differently in each view,
so both are drawn and the arriving one takes over in the first moments. The line that travels is
the one being sung as the switch begins, kept for all of it, and the preview moves on to the next
only once it has landed: the next line, tied once the move is under way, would only appear where
it lands. Both views read the song's position from one `PlaybackClock`, so that they agree on that
line; the player reports the position only twice a second. The play button travels only if the
floating controls were showing: hidden, they are still laid out, slid down, and it would rise from
there. The view leaving fades out
quickly and the arriving one fades in late, with no blur, so only what travels is seen moving.
Back closes the lyrics, without a preview. The sheet's own ties are only on the view at rest, so
that none is inside a tie that moves, and nothing is frosted while the views swap.

Each modifier the sheet ties the bar's pieces with (cover, play button, drag handle) goes on
exactly one element in every layout, or on none while the stacked player's views swap. Every layout is drawn on `PlayerBackdrop`: the cover averaged
down to a few pixels and stretched with a cubic filter into a smooth wash of its colors, under a
veil of the surface color. It is part of the surface, so the surface has the song's colors from the
first frame of the transition, and being smooth it does not show where the growing container cuts
it. In the stacked layout the app bar is see-through over it, and the list is kept below the bar.

### Lyrics

The player shows the lyrics a file has in its `LYRICS` tag and nothing else: `LoadLyricsUseCase`
reads them, and nothing is looked up online from the player. Looking them up is the editor's, and
the batch's for a selection of songs (below).

- `SongLyrics.parse` (`:lyrics:api`) reads three things into one model: TTML (`Ttml`), LRC and its
  enhanced form with a mark per word (`Lrc`), and plain text. In `SongLyrics.Synced` every line and
  word has an end: its own, or where the next one starts. A timed line with no text is not shown
  but ends the one before it, which is how files mark an instrumental break.
- TTML is XML from a tag, so it is parsed with document types and external entities refused.
- `NowPlayingViewModel` loads the lyrics and the cover's color on every new song, and again each
  time the player is opened: the tags may have been edited in between.
- `PlaybackClock`: the player reports the position twice a second, too coarse to follow a word.
  The clock counts frames between reports and blends each report in rather than jumping to it. It
  is read only while drawing, and only by the line being sung, so nothing recomposes per frame;
  which line is being sung is a `derivedStateOf` that changes once per line.
- `LyricsPane`: the line being sung comes forward (opacity, scale and the primary color, with an
  effects spec) and the list scrolls it to a third of the way down, also with an effects spec so it
  never bounces. Scrolling by hand stops that until the user asks to go back or leaves the list
  alone for a while. Tapping a line plays from it while controls are visible. In full screen a tap
  anywhere brings the controls back without seeking, as do Back, a mouse moving, the exit button
  and the header. Scrolling does not: the lyrics stay full screen, and while they are away from the
  line being sung a tap goes to them, so that the way back to the line works at once.
- The controls hide by themselves after a while without a touch, only while the song plays and the
  lyrics follow it (`HideWhenIdle`'s `canHide`). Hidden by hand they stay hidden, paused or not, for
  as long as full screen is possible at all (`allowed`: synced lyrics showing, the sheet at rest).
- Full-screen lyrics (`ImmersiveLyricsInfo`, persisted in `UserSettings.immersiveLyricsInfo`,
  switchable from the player's top bar and *Settings → Appearance*) say what stays of the song in
  the wide layouts: the cover and the name, in the middle beside the lyrics (`Side`), in a header
  above centered lyrics (`Top`), or nothing (`Hidden`). In `Top` the song column's own cover and
  name travel into the room the header keeps for them: `WideTwoPaneLayout` tells the column where
  that room is as it measures, and where everything goes on the way is plain arithmetic
  (`WideGeometry.kt`, unit tested). It is laid out on every frame rather than tied, so the cover
  stays the one element the sheet ties. It moves as the stacked player's cover does on the way to
  the lyrics (`components/SongMotion.kt`): at Material's emphasized pace, along a slight arc, its
  corners tightening as it shrinks. The column's name goes as soon as the cover moves and the
  header's comes once it has landed, since a name that travelled with it would pass over it. Every
  full-screen layout moves at that pace.
- Where words are timed, the line is drawn by hand from its `TextLayoutResult`, a word at a time:
  in the primary color up to the word being sung and through it in step with it, with a soft edge.
  Each word rises a little as it is sung and stays up, and glows while it is sung and shortly
  after, more on a note that is held: the line shines only where the voice is. Words move apart
  from each other, so each row is split between its words and each part is the whole layout,
  clipped and moved. The glow is the word drawn again with a blurred shadow, which falls behind its
  letters, from a layout of its own: a shadow on the whole line would light every word at once,
  and one cut to a word shows the cut. Left to right is assumed.

### Editing a selection

"Edit" in the library's selection toolbar and "Edit all" in a collection's header open
`BatchEditor` in `:feature:batch`. Like every batch screen it fills the window it is in, and it is
built for selections of thousands of songs:

- **Reading.** Files are read four at a time, with a progress bar for large selections. A file
  that cannot be read is left out and counted on screen. `BatchFile` keeps a file's tags without
  `LYRICS` and without any long value: the write reads the whole file again, so nothing left out
  is lost, and a few thousand lyrics do not sit in memory.
- **Editing.** A header with up to three covers (`CoverStack`, `:core:ui`), the formats and how
  many albums; the first three songs; the fields grouped as the editor groups them, only those that
  make sense for many songs at once (no title, track or lyrics), and any other tag the user adds.
  A field the songs disagree on says how many values they have, and its menu lists the most common
  ones with their counts, to pick one for all, or clears it on every song. The cover is kept,
  replaced or removed for all. When every song is of one album the screen takes its cover's color.
- **Tools**, each in a sheet with a preview of the first songs, its settings unfolding under its
  switch, and its lists (fields, the numbering order, where to copy from and to) opening as a page
  of the sheet: track numbers (start, total, order:
  as listed, by file name, by current number or by title) and one disc for all; tags from file
  names; find and replace (plain or a regular expression); capitalization; copying a field into
  another; tidying spaces. The text tools are `FieldTransform`s (`:core:domain`), computed from each
  file's own values when it is written, value by value, so lists stay lists.
- **Review.** A summary of what changes (how many songs, which fields, on how many), worked out off
  the main thread a moment after the edit settles, then every song in a lazy list: a row works out
  its own before and after when it is shown, so a long list costs nothing until scrolled. Songs can
  be left out here. Once written, the same stage reports the result: how many were saved, why the
  others were not, grouped, and *Undo all*.
- **Room.** From 760 dp of its own width, the same threshold as the editor's (`BatchLayout`), the
  screen puts the selection, its cover and the tools in a side column, about 40% of the width,
  beside the fields; in the review, the summary and the filter beside the songs; once written, the
  result beside the songs that failed. Each column scrolls on its own, and on a very wide window the
  two stay together, centered. On one column the fields come right after the first songs. Below
  480 dp of height (a phone on its side) the title keeps to one row instead of the large one. The
  tool sheets keep the bottom sheet's maximum width.

`BatchEdit.changesFor` applies, in order: tags read from the file name, the fields set, the tools,
then track and disc numbers. Only keys whose values end up different are written.

What is set up survives process death: the fields typed and the custom ones added, the tools (as
JSON, through `BatchToolsCodec`, written by hand so the domain's types stay free of serialization and
a tool an older version wrote and this one cannot read is dropped alone), the songs left out (as
their places in the selection, which stay small for thousands of songs), and the stage. A picked
cover is too large for the `SavedStateHandle`: `CoverReader.keep` copies it to a file in the cache,
named by the screen's session id, and it is read back when the screen is restored. The file goes
when the cover is reset, the edit is written or dismissed, or the screen is gone; a file nobody came
back to is deleted after three days.

### Finding lyrics for a selection

"Find lyrics" is in the library's selection toolbar and in a collection's header (an album, an
artist or a folder is a whole selection already), and opens `BatchLyrics` in `:feature:batch`. Like
the batch editor it fills the window it is in, takes the cover's color when the songs are one
album, and shares its layout (`BatchLayout`): the covers, the lyrics the songs have now, and a card
for the stage (the options, the search's progress, or what it found and a filter) sit above the
songs, or beside them from 760 dp. The next step is one floating button, labeled with what it does
and to how many songs. The songs are a lazy list with each song's cover; the counts the screen reads
on every frame (`LyricsSearchProgress`, the plan) are worked out once per state, and reading the
files shows its progress for large selections. The screen has five stages, and only the last one
touches a file:

1. **Setup.** `LoadLyricsTargetsUseCase` reads each file for what the editor's "Find lyrics" would
   send: its own title, first artist, album and duration (a `LyricsTarget`, with what the file already
   has: `ExistingLyrics.None`, `Plain` or `Synced`, told apart by `SongLyrics.parse`). The screen
   says what is sent and to whom, and which songs to look up (a `LyricsScope`, as `RadioItem`s that
   say what each does): songs without lyrics (the default), also songs with only plain lyrics, to
   find synced ones, or every song, to check them again. With every song, *Replace synced lyrics
   with plain ones* unfolds under it, off by default. The file's own lyrics are kept as a digest
   (`lyricsDigest`, over their lines with line endings and surrounding spaces left out), never as
   text, so that a selection of thousands of songs holds no lyrics in memory. Nothing is asked until
   the user starts.
2. **Search.** `FindBatchLyricsUseCase` returns a `Flow` of `LyricsSearchEvent`s that
   `LyricsSearchProgress` folds into a status per song: waiting, searching, or done with a
   `LyricsOutcome` (`FoundSynced`, `FoundPlain`, `Unchanged`, `KeptSynced`, `Instrumental`,
   `NotFound`, `Offline`, `Failed`, and the ones never asked: `HasLyrics`, `MissingInfo`,
   `NotSearched`). Lyrics found whose digest is the song's own are `Unchanged`: shown as "Same
   lyrics as it has" and not offered for writing. Plain lyrics
   never replace synced ones unless the user chose so: when only plain lyrics are found for a song
   that has synced ones, the outcome is `KeptSynced`, which is not written. Synced lyrics found
   still replace whatever the song has, once songs with lyrics are looked up. Songs are asked about two at
   a time, since LRCLIB is a free public service and a long list would otherwise be a burst of
   requests. Once the service cannot be reached the rest is not asked, only marked. It runs in the
   screen's scope: leaving or stopping cancels the flow and writes nothing. Stopping keeps what was
   found. The lyrics found are not kept in the state: each answer goes to `LyricsDrafts` (below),
   and the state keeps only its outcome.
3. **Review.** A summary of what was found (synced, plain, same as now, not found, no answer) and a
   filter: all, found, or nothing new (looked up, and nothing to write). Every song with lyrics
   found is a checkbox row, ticked, that opens to show the first lines of those lyrics, read from
   the drafts only then and with the timing left out; the others show what
   happened (a `KeptSynced` song says that only plain lyrics were found and its synced lyrics stay).
   A song that already had lyrics and is replaced says so. Leaving (system back, the predictive
   back gesture or the close button) while lyrics found are not saved asks for confirmation, with
   the same dialog and `NavigationBackHandler` the editor uses for unsaved changes; that holds
   while the search is still running too, if it has found something. With nothing found, or once
   saving has started, it leaves without asking.
4. **Save.** Write access is asked for the ticked files at once, then `BatchRunner` writes them,
   each song's lyrics read from the drafts just before its file (`start`'s `prepare`), so
   a batch of lyrics is saved, backed up, cancelled and undone like any batch edit (see
   [saving-tags.md](saving-tags.md)). The batch editor's writing dialog shows the progress.
5. **Done.** The batch editor's result: what was saved, why the others were not, and *Undo all*.

Found lyrics become tag fields in one place, `lyricsTagFields`, which the editor and the batch both
use.

**Drafts and process death.** `LyricsDrafts` (a port in `:core:domain`, `FileLyricsDrafts` in
`:core:data`) keeps a search's session on disk, in the cache: a journal with a line per answer (the
song, its `LyricsOutcome.code`, a stable name) and per choice the user made in the review, and the
lyrics themselves one after the other in a second file, each read by where it starts and how long
it is. Records are written in order, off the main thread, from a queue in the ViewModel. The
session id, the scope, the replace option and the stage are in the `SavedStateHandle`. When the
screen comes back after the process was stopped, it reads the songs again, then
`LyricsSearchProgress.replay` rebuilds the answers and the ticks from the journal: a search that was
running goes on with the songs not answered yet (`resumable`), and a review, or a save the process
did not finish, comes back as the review (what was written is in the history, and writing the same
lyrics again changes nothing). An answer whose lyrics did not reach the disk is asked again; a line
cut short is skipped. The session is deleted when the screen is gone for good, after the lyrics
being written are; one nobody came back to is deleted after three days.
