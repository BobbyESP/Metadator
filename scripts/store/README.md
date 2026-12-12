# Google Play listing

The listing's text, screenshots, feature graphic and icon, built from the repository and your own
songs.

## Setup

```bash
cd scripts/store && npm install && npx playwright install chromium
```

Uploading also needs Ruby with fastlane (`bundle install` at the repository root) and the key of a
Play Console service account, at `fastlane/play-store-key.json` or wherever `PLAY_STORE_JSON_KEY`
points.

## Songs

The screens show real songs. Put yours in `store-music/` at the repository root, which git ignores.
To use another folder, set `metadator.storeMusic=<folder>` in `~/.gradle/gradle.properties`.

- An album with two songs or more, for batch editing and the album's lyrics. The more the better.
- A song with a title, a cover and synced lyrics, for the editor and the player.
- Lyrics are read from a `.lrc` file of the same name, or else from the song's tags.

The album with the most songs is the one edited together. The featured song is one with a large,
colorful cover and the fullest tags. To choose them yourself, add `store-music/store.json`:

```json
{ "song": "file name.flac", "album": "Album name" }
```

Only these songs appear on the screens. So that the library has something to fix, up to three of
those outside that album are shown without tags, under their file names.

The files themselves are never changed: the test works on copies inside the emulator.

## Build

From `scripts/store`:

| Command | What it does |
|---|---|
| `node capture.mjs` | Takes the app's screens into `captures/<language>/<phone\|tablet>/`. |
| `node render.mjs` | Draws the graphics around the captures. `--preview` also puts each series side by side in `build/store-preview/`. |
| `node listing.mjs` | Writes the title and descriptions. `--check` only checks Play's limits. |

All three take `--locale es,fr` and default to every language of the app. A language without
captures of its own (after `capture.mjs --locale en`, say) shows the English screens. The results land in `fastlane/metadata/android/<play locale>/`. The one tablet series
fills both the 7-inch and the 10-inch slots.

`capture.mjs` takes the screens on two
[Gradle managed devices](https://developer.android.com/studio/test/gradle-managed-devices), a phone
and then a tablet (API 36). Gradle downloads their system image the first time and starts them by
itself. They draw with the computer's GPU (see `gradle.properties`), because the software renderers
crash on the player's backdrop. Online search and lyrics are answered from your songs' own tags, so
nothing is sent anywhere.

## Upload

From the repository root. None of these uploads or changes a build.

| Command | What it does |
|---|---|
| `bundle exec fastlane captures` | Same as `capture.mjs`. |
| `bundle exec fastlane store_text` | Uploads the title and descriptions. |
| `bundle exec fastlane store` | Captures, draws and uploads everything. `captures:false` reuses the last captures. |

## Changing it

- **Copy:** `store_listing.xml` in each `app/src/main/res/values*` folder. A `\n` in a headline is
  a line break; a text too long for its place shrinks, and `render.mjs` fails if it still does not
  fit.
- **Design:** the "01 · Google Play" page of the Figma file. Positions, sizes and colors are in
  `layout.json`; `template.html` draws them. Arabic is mirrored.
- **Screens:** `app/src/androidTest/kotlin/com/bobbyesp/metadator/store/`.
