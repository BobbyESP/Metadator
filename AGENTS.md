# AGENTS.md

Metadator is an Android tag editor for local music: it lists the songs on the device, edits their
tags and covers, finds metadata and lyrics online, edits many songs at once, and plays them. Of the
user's music, nothing leaves the device but a song's title, artist, album and length, when they
search online. The Play build also reports how the app is used, never on what (see `:analytics:api`).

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
| `:feature:*` | `library`, `editor`, `batch`, `player`, `settings`. | Depend on `:core:*` and `*:api` only, never on an implementation or another feature. The `metadator.android.feature` convention fails the build otherwise. |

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
  changes, the library's tab and search).

### Navigation

- One back stack and one Navigation 3 `NavDisplay` (`MetadatorNavDisplay`). Keys carry ids or URIs,
  never models.
- Features get a `Navigator`; they never touch the stack.
- On wide windows, list-detail puts the editor beside the library. A destination is told whether it
  shares the window (`LocalPaneContext`); it never measures the window itself.
- The player is not a destination: the shell measures the window and passes it a `PlayerLayout`.
- Transitions live in `core/navigation/.../motion/NavigationMotion.kt`.

### Theme

- `MetadatorTheme` is Material 3 Expressive with one `MotionScheme.expressive()` instance for the
  app's lifetime. Color schemes are built off the main thread and cached.
- A destination with its own color nests `MetadatorAccentTheme` (the editor, an album's or an artist's
  page, from the cover).
- Use Material components through the design system; don't restyle them per screen. Spacing comes
  from `Spacing`, grouped-list shapes from `GroupShapes`. Menus are `ActionMenu`/`PopupMenu`,
  exclusive options are `ConnectedChoices`, text fields are `TonalTextField` (no outlined fields),
  chips are `ToggleChip`/`ActionChip`/`LabelChip`, a floating toolbar is `FloatingActionToolbar`,
  a dialog takes `properties = blurBehindDialogProperties()`.
- Chips filter a list or state a fact; they never choose a setting. On or off is a `SwitchItem`;
  one of a few short options is `ConnectedChoices`, or `RadioItem`s that say what each does; one or
  several of many is a `SelectorItem` that opens the list (`RadioItem`s, `CheckItem`s) as a page of
  the same sheet or screen; ready-made values for a field are a menu on its trailing icon. Rows and
  fields on a sheet take the `sheetColors()` of `GroupedItemDefaults` and `TonalFieldDefaults`.
  Settings that only apply while a switch is on unfold under it with the theme's motion.
- Polygon shapes come from `ExpressiveShapes` (Compose's `PolygonShape`), only on a solid fill or one
  prominent picture, and they morph with `MorphPolygonShape`, its progress read while drawing; clip to
  one with `clipMorphing`, never `Modifier.clip` or a `Surface`'s shape, which freeze it.
  Never on rows of a scrolling list or on covers: see its KDoc.
- Blur only through `core/designsystem`'s `blur` modifiers; no other module names Haze. It stands
  in for shadows: `Modifier.frosted` for a surface floating over content, `Modifier.blurHalo` to
  lift what floats (it keeps its shadow only where `BlurDefaults.isHaloAvailable` is false),
  `Modifier.outOfFocus` for what something opens over, `Modifier.dissolved` for what comes and goes
  as one surface turns into another. A `blurSource` is a sibling of what it blurs, never an
  ancestor, and nothing is frosted while a shared element transition runs. A halo stays out of its
  element's enter and exit animation. What animates is a lambda read while drawing, never in
  composition. Every modifier follows `BlurLevel` on its own: a screen never checks the device. See
  [docs/blur.md](docs/blur.md).
- No deprecated API: the build has no deprecation warnings, keep it so. Animate with the theme's
  `motionScheme`, not hand-written tweens. The player sheet and predictive back are the
  exceptions, and say why.
- A lazy list item whose key is built from data gets it from `ItemKey.of` (`:core:model`), from
  the same values the item is told apart by (for a collection, what it is grouped by). Never join
  names into a key by hand: two items with the same key crash the list. Items that come from
  outside the app (a network response) are made distinct by that key where they enter the domain:
  services repeat items (MusicBrainz lists a release once per disc a recording is on).
- A scrolling list runs under the navigation bar: its bottom `contentPadding` carries the bar's
  inset plus what floats over its end, and the Scaffold's padding never wraps it as a
  `Modifier.padding` (that stops the list above the bar).
- A control a screen keeps at the bottom (toolbar, action bar) is marked `Modifier.bottomControl()`
  (`:core:ui`): the snackbar stays above everything marked. See [docs/architecture.md](docs/architecture.md).
- Regular expressions run on Android's engine (ICU), stricter than the JVM's the tests use: escape
  every literal `}` and `]`.

## 3. Build, test, verify

| What | Command |
|---|---|
| Debug APK (no Google services) | `./gradlew :app:assembleFossDebug` |
| Unit tests, every module | `./gradlew test` |
| Format, then verify | `./gradlew spotlessApply`, then `./gradlew spotlessCheck` |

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
- Commits follow `type(scope): summary`; the body explains why.
- Comments and KDoc say why, not what.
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
