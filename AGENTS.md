# AGENTS.md

Metadator is an Android tag editor for local music: it lists the songs on the device, edits their
tags and covers, finds metadata and lyrics online, edits many songs at once, and plays them. Of the
user's music, searching online sends a song's title, artist, album and length. Because the lyrics
editor can publish to LRCLIB, the song's lyrics also leave the device, together with those four,
when the user confirms a publication, which makes them public. Nothing else of their music is sent.
The Play build also reports how the app is used, never on what (see `:analytics:api`).

This file is the map and the rules. How each part works, and why, is in [`docs/`](docs/README.md).

---

## 1. Modules

| Module | What it is | Rule |
|---|---|---|
| `:app` | Composition root: `App`, `MainActivity`, `ExternalEditorActivity`, the navigation shell, DI wiring, flavors. | The only module that names implementations. |
| `:core:model` | `Track`, `ContentRef`, `UserSettings`… | Plain Kotlin. |
| `:core:common` | Dispatchers, `StringProvider`, text helpers. | Plain Kotlin. |
| `:core:domain` | Use cases: load, save, undo, lookup, lyrics, batch, library queries. | Plain Kotlin. Tested on the JVM with fakes. |
| `:core:data` | DataStore settings, Android strings. | |
| `:core:database` | Room: tag backups for undo. | |
| `:core:network` | Ktor client, cover downloads. | Plain Kotlin. |
| `:core:designsystem` | Theme, tokens, blur, shared components over Material 3 Expressive. | No feature knowledge. |
| `:core:ui` | `BaseViewModel`, messages, artwork and its accent color, track rows, field labels. | |
| `:core:navigation` | Keys, `Navigator`, scenes, motion. | Every `NavKey` lives here. |
| `:tags:api` / `:tags:taglib` | Reading and writing tags. | TagLib is an `implementation` dependency: no TagLib type leaves `:tags:taglib`. |
| `:library:api` / `:library:mediastore` | The device's songs, file access, write permission, rescans. | |
| `:lookup:api` / `:lookup:musicbrainz` / `:lookup:deezer` | Online metadata. | Plain Kotlin. No API keys. |
| `:lyrics:api` / `:lyrics:lrclib` | Lyrics: finding them, and reading LRC and TTML. | Plain Kotlin. |
| `:player:api` / `:player:media3` | The music player. | |
| `:analytics:api` / `:analytics:firebase` | Usage data. | The contract is plain Kotlin. Only the `playstore` flavor depends on the implementation; FOSS uses `NoAnalytics`. |
| `:feature:*` | `library`, `editor`, `lyrics`, `batch`, `player`, `settings`. | Depend on `:core:*` and `*:api` only, never on an implementation or another feature. The `metadator.android.feature` convention fails the build otherwise. |

Build setup: `buildSrc` holds the convention plugins (`metadator.jvm.library`,
`metadator.android.library`, `metadator.android.compose`, `metadator.android.feature`,
`metadator.android.application`) and `ProjectConfig` (minSdk 26, compile 37.1, target 37, Java 17).
Versions are in `gradle/libs.versions.toml`; the app's version in the root `build.gradle.kts`.

## 2. Rules

### Data safety (read [docs/saving-tags.md](docs/saving-tags.md) before touching a write path)

- **Write only what changed.** A save applies `TagChanges` to the file as it is at that moment;
  every key the user did not touch is written back exactly as read. Never build a property map
  from a list of known fields: TagLib removes every key missing from the map.
- **Pictures are written only when the cover changed**, and replacing or removing the cover keeps
  every other picture.
- **Multi-value fields are lists end to end.** Never join and split them on a separator in between.
- **Every write is backed up first** (`TagBackupStore`) and can be undone.
- **Files are `ContentRef`s (`content://` URIs), never paths.** A path is only read to ask the
  media scanner to rescan.
- **Write access is asked for before writing** (`WriteAccess`), for all files of a batch at once.

### Usage data (read [docs/analytics.md](docs/analytics.md) before adding an event)

- **How the app is used, never on what.** An event or a user property takes enums (`WireValue`),
  numbers, booleans and durations, never a `String`. `AnalyticsContractTest` fails otherwise.
- **Names and values are history.** Never rename, reuse or repurpose one that was released; add
  another. A new one goes in `docs/analytics.md`, and a new parameter must be registered in GA4.
- **An event stands on its own.** There are no raw events to join later: it carries its source and
  its outcome, and a number wanted as a distribution is also sent as a range.
- Report what the user finished or could not, not every tap. Nothing per key typed or per song of a
  batch or a queue. What can outlive its screen is reported from the application's scope.
- Reporting never changes how what it reports ends.

### Layers

- `*:api`, `:core:model`, `:core:common` and `:core:domain` are plain Kotlin: no Android, no
  Compose.
- Business logic is a use case in `:core:domain`. Framework work goes behind a port in an `*:api`
  module, implemented next to it.
- What the user can cause is a result, not an exception: `SaveOutcome`, `TagReadResult`,
  `LookupResult`, `AccessResult`.
- Test a port with a fake (see `core/domain/src/test/.../Fakes.kt`), not with a mock of the
  framework.

### ViewModels

- MVI on `BaseViewModel<Intent, State, Effect>`: one immutable `state`; `effects` for whoever is
  on screen now (dropped if nobody listens); `messages` for snackbars (buffered until shown).
- A ViewModel never holds a `Context`. Text comes from `StringProvider`; Android work goes through
  a port (`ImageSource`, `ArtworkAccentSource`, `WriteAccess`).
- What must survive process death goes in the `SavedStateHandle` (the editor's unsaved text
  changes, the library's tab and search). Keep saved state well under the 1 MB Binder limit and
  follow memory/battery rules in [docs/performance.md](docs/performance.md).

### Navigation

- One back stack and one Navigation 3 `NavDisplay` (`MetadatorNavDisplay`). Keys carry ids or URIs,
  never models.
- Features get a `Navigator`; they never touch the stack.
- On wide windows, list-detail puts the editor beside the library. A destination is told whether it
  shares the window (`LocalPaneContext`); it never measures the window itself.
- The player is not a destination: the shell measures the window and passes it a `PlayerLayout`.
- Transitions live in `core/navigation/.../motion/NavigationMotion.kt` (see
  [docs/motion.md](docs/motion.md)).

### UI, theme & adaptivity (read [docs/design-system.md](docs/design-system.md) before building or changing any UI)

- `MetadatorTheme` is Material 3 Expressive with one `MotionScheme.expressive()` instance for the
  app's lifetime; color schemes are built off the main thread and cached. Destinations with artwork
  nest `MetadatorAccentTheme`.
- Use `:core:designsystem` components, `Spacing`, `GroupShapes` (`listItemShapeSet()` in lazy
  lists), and surface-context colors (`sheetColors()` / `dialogColors()`)—never restyle stock
  Material components per screen, never use `OutlinedTextField`, and never use chips to pick a
  setting. Dialogs always take `properties = blurBehindDialogProperties()`. See
  [docs/design-system.md](docs/design-system.md) for the full component selection matrix.
- Adapt to any screen size (phone portrait/landscape, foldable, tablet, desktop): use
  `LocalPaneContext` and `LocalOverlayContext` rather than measuring the window to guess navigation
  layout; measure only a pane's own bounds with `BoxWithConstraints` for internal layouts
  (`Modifier.readableWidth()`, `760.dp` two-column threshold, `480.dp` compact-height threshold).
- Focus leaves a text input on a tap outside it and when a back gesture starts, through
  `Modifier.clearFocusOnTapOutside()` and `keepFocusOnTap()`. The navigation host and
  `MetadatorBottomSheet` apply it; a dialog with a text input applies it itself. Never hand-roll
  `clearFocus` for this.
- Scrolling lists run under the navigation bar: apply top padding + `Modifier.sidesOf(padding)` for
  side cutouts/bars, and carry bottom bar + floating chrome clearance in `contentPadding.bottom`
  (never wrap lists in `Modifier.padding(scaffoldPadding)`). Mark persistent bottom bars with
  `Modifier.bottomControl()` (`:core:ui`) so the snackbar stays above them. See
  [docs/architecture.md](docs/architecture.md).
- Polygon shapes come from `ExpressiveShapes` (only on standalone solid fills or one prominent
  picture, never on list rows or covers); clip morphing shapes with `clipMorphing`, never
  `Modifier.clip` or `Surface`.
- Blur only through `:core:designsystem`'s `blur` modifiers (no other module names Haze). A
  `blurSource` is a sibling, never an ancestor; nothing is frosted during a shared element
  transition; halos stay out of enter/exit animations; animated blur inputs are draw-phase lambdas.
  See [docs/blur.md](docs/blur.md).
- No deprecated API: the build has no deprecation warnings, keep it so. Animate with the theme's
  `motionScheme`, not hand-written tweens. Exceptions (`NavigationMotion`, `PlayerSheet`,
  `ThroughFocus`, `SongMotion`) and `SharedTransitionLayout` rules are documented in
  [docs/motion.md](docs/motion.md).
- A lazy list item whose key is built from data gets it from `ItemKey.of` (`:core:model`), never
  hand-joined strings. External items (network responses) are deduplicated by that key on domain
  entry.
- Regular expressions run on Android's engine (ICU), stricter than the JVM's the tests use: escape
  every literal `}` and `]`.

## 3. Build, test, verify

| What | Command |
|---|---|
| Debug APK (no Google services) | `./gradlew :app:assembleFossDebug` |
| Unit tests, every module | `./gradlew test` |
| Format, then verify | `./gradlew spotlessApply`, then `./gradlew spotlessCheck` |
| Play listing: screens, graphics, text | `node scripts/store/capture.mjs`, `render.mjs`, `listing.mjs` ([scripts/store](scripts/store/README.md)) |

- Spotless formats Kotlin with ktfmt 0.64 (kotlinlang style) and adds the license header from
  `spotless/copyright.txt`. Run it before every commit.
- CI (`.github/workflows/ci.yml`) runs `spotlessCheck`, `test`, `lint` and the debug build of both
  flavors on every pull request and on every push to `master` and `v2`. `release.yml` is started by
  hand and builds the signed release: the FOSS APK and the playstore app bundle. See
  [docs/ci.md](docs/ci.md).
- The `playstore` flavor adds Firebase Crashlytics and Analytics, and Play in-app review. Firebase is only applied
  when `app/google-services.json` exists, so forks and the FOSS flavor build without it.

## 4. Conventions

- Everything is in English: code, comments, docs, commits. The app ships English, Arabic, Chinese
  (Simplified), Dutch, French, German, Hindi, Italian, Japanese, Korean, Portuguese, Russian and
  Spanish strings; a new string needs all of them.
- A string lives in the module that shows it, under the section comment it belongs to, in the same
  place in every language. One that several features show lives in `:core:ui`: a name is defined
  in one module only, since the app merges them all.
- A package matches its folder. When a directory grows past nine Kotlin files, group them by what
  they do in subpackages (`format`, `edit`, `state`…) and keep in the root only what the rest of the
  app imports. A file stays under about 400 lines; tests may run longer when they cover one thing.
- Commits follow `type(scope): summary`; the body explains why.
- Comments and KDoc explain why, not what. Write fluent plain English without choppy mid-sentence
  colons, and skip obvious comments (see [docs/comments.md](docs/comments.md)).
- Docs describe the app as it is now. When code changes, update the doc that describes it.

## 5. Release notes

Asked for a version's notes, write both, from what changed since the previous tag
(`git log <previous tag>..HEAD`, with the bodies, and `git diff --stat`), and from what the user can
notice: one line for a change with no visible effect belongs with the feature it serves. Look at
the last releases (`gh release view v2.0.1`) for the tone: short, concrete, no commit jargon.

Save them in one Markdown file in the Windows temp folder
(`$env:TEMP\metadator-<version>-release-notes.md`): the GitHub notes first, then `---`, then the
Play block in a single `text` fence. Then give PowerShell to copy each part to the clipboard:

```powershell
# The GitHub notes (everything before the first ---)
(Get-Content "$env:TEMP\metadator-<version>-release-notes.md" -Raw -Encoding UTF8) -split '(?m)^---\s*$' | Select-Object -First 1 | Set-Clipboard
# The Play block (the text fence, tags included)
$t = Get-Content "$env:TEMP\metadator-<version>-release-notes.md" -Raw -Encoding UTF8
[regex]::Match($t, '(?s)\x60{3}text\r?\n(.*?)\r?\n\x60{3}').Groups[1].Value | Set-Clipboard
```

### GitHub release

English only. The title is `# Metadator <version>`, then one sentence saying what kind of release
it is. Sections, in this order and only the ones that apply: `## Highlights` (a big release, with
`###` groups), `## New`, `## Improved`, `## Fixed`, `## Breaking changes`. Each item is a bullet that
starts with a bold phrase naming the change, then what the user sees. A bug fix says when it
happened. End with the issues link and the changelog link:

```markdown
# Metadator 2.0.1

A bug fix release.

## Fixed
- **Crash in the library and in online search.** Opening the Albums tab could close the app when a name contained a colon (`:`). …

Found a problem? [Open an issue](https://github.com/BobbyESP/Metadator/issues).

**Full Changelog**: https://github.com/BobbyESP/Metadator/compare/v2.0.0...v2.0.1
```

### Google Play "What's new"

Written in every language the app ships, English included, one tag per language, all in one block
that is pasted as it is into Play Console:

```text
<en-US>
• New: …
• Fixed …
</en-US>
<ar>
…
</ar>
```

- Tags, in this order: `en-US`, `ar`, `zh-CN`, `nl-NL`, `fr-FR`, `de-DE`, `hi-IN`, `it-IT`,
  `ja-JP`, `ko-KR`, `pt-BR`, `ru-RU`, `es-ES`.
- At most **500 characters per language**, tags not counted. Check each one (PowerShell
  `.Length`); French and Spanish run longest.
- Three or four bullets starting with `• `: the main change, the other improvements, the fix. Much
  shorter than the GitHub notes: no sections, no bold, no technical detail.
- Name a screen or an action as the app does: copy it from that language's `strings.xml`
  (`history_title`, `lookup_title`, …), never translate it again.
- Say in the reply that the translations are not reviewed by a native speaker.
