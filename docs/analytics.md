# Usage data

The `playstore` build reports **how** Metadator is used to Google Analytics for Firebase—never
**what** it is used on. The `foss` build contains no Firebase SDK and reports nothing.

## How it works

- **Contract (`:analytics:api`, plain Kotlin):** `Analytics` accepts `AnalyticsEvent` and
  `UserProperty`, built exclusively from `WireValue` enums, numbers, booleans, and durations. No
  free-form `String` is allowed (enforced by `AnalyticsContractTest`); unknown extensions, tag keys,
  or providers map to `other` or `custom`. Enum wire strings are explicit so renaming Kotlin
  identifiers never splits historical data.
- **Wiring (`:analytics:firebase`):** Included only in `playstore`; bound via flavor-specific
  `AnalyticsModule.kt`. Both `foss` and `playstore` without `google-services.json` bind
  `NoAnalytics`.

| Area | Reported from |
|---|---|
| Screens | `TrackScreens` (`:app`) from back-stack top (fixed screen names only; SDK auto screen tracking is off; player counts once fully open; returning to app counts again, rotation does not) |
| Editor | `EditReporter` (tracks last saved album in memory for `same_album`) |
| Batches | `BatchReporter` (driven by `BatchRunner`, survives leaving the screen) |
| Lyrics editor | `LyricsEditorReporter` (one session per opened editor: saves, which also go to `SaveRecorder`, and LRCLIB publishing) |
| All saves | `SaveRecorder` in application scope (tracks total saves in `UsageStore`) |
| Library | `LibraryProfiler` after 15 s of library stability (at most once per week) |
| Settings & playback | `UsageTracker` started in `App` |
| Everything else | The ViewModel that observes the outcome |

### User opt-out

Enabled by default in builds that collect data and controlled by *Settings → Share usage data*
(`UserSettings.shareUsageData`, hidden in non-reporting builds).

- Collection starts disabled (`firebase_analytics_collection_enabled = false` in
  `:analytics:firebase`'s manifest); `UsageTracker` enables it only after reading settings, so
  opt-out is respected from first launch (including after device restore).
- Turning it off stops collection and calls `resetAnalyticsData()` so re-enabling starts fresh
  instead of linking to prior history (already-sent data is not deleted). While off,
  `LibraryProfiler` does not mark its weekly report as sent.
- Crashlytics is separate and unaffected by this switch. Advertising ID permissions/settings use
  SDK defaults.

## Events

In addition to Firebase's automatic events (`first_open`, `session_start`, `user_engagement`,
`app_update`, `app_remove`, `os_update`):

| Event | When | Parameters |
|---|---|---|
| `screen_view` | Screen shown | `screen_name` |
| `permission_result` | Audio permission answered | `outcome` |
| `first_save` | First save ever (any kind) | `kind` |
| `save_complete` | Something written (single song or batch) | `kind`, songs |
| `field_save` | Per field written (once per batch, not per song) | `field`, `origin`, `kind` |
| `editor_open` | Song loads in editor | `entry_point`, `format`, `has_cover`, `has_lyrics` |
| `editor_load_failed` | Song fails to open | `outcome`, `entry_point`, `format` |
| `tag_save` | Editor save finishes | `outcome`, `entry_point`, `format`, `field_count`, `same_album`, time |
| `edit_discard` | Unsaved changes discarded on exit | `entry_point`, `format`, `field_count`, time |
| `tag_restore` | Undo or restore from edit history | `kind`, `outcome` |
| `lookup_search` | Online lookup ends | `kind` (`automatic`/`manual`), `outcome`, `result_count`, `failed_count` (providers), time |
| `lookup_apply` | Lookup result applied | `provider`, `result_rank`, `field_count`, `proposed_count`, `with_cover` |
| `lyrics_search` | Single-song lyrics search ends | `outcome`, time |
| `lyrics_editor_save` | Standalone or draft lyrics editor save finishes | `outcome`, `entry_point`, `kind`, `lyrics_format`, time |
| `lyrics_publish` | LRCLIB publish attempt ends | `outcome`, `kind`, time |
| `lyrics_batch_search` | Batch lyrics search ends or stops | `outcome`, `entry_point`, `success_count`, `synced_count`, `failed_count`, songs, time |
| `lyrics_view` | Lyrics opened in player | `kind`, `layout` |
| `batch_start` | Batch write starts | `kind`, `entry_point`, `operations`, songs |
| `batch_finish` | Batch write ends | `outcome`, `kind`, `entry_point`, `operations`, `success_count`, `failed_count`, songs, time |
| `batch_undo` | Entire batch undone | `kind`, `success_count`, songs |
| `library_profile` | Library snapshot (≤ once/week) | `library_size`, `attention_share`, `lossless_share`, `main_format`, `top_missing_field` |
| `library_search` | User pauses typing for 2 s | `outcome` (`found`/`empty`) |
| `library_filter` | Filter enabled | `kind`, `format` |
| `library_sort` | Sort selected | `kind` |
| `playback_start` | Queue starts | `entry_point`, `shuffle`, songs |
| `playback_summary` | Paused for 2 min or queue cleared | songs, time |
| `setting_change` | Setting changed | `setting`, `setting_value` |

**Parameter notes:**

- **songs** = `item_count` + `size_range`; **time** = `duration_ms` + `duration_range` (exact
  metrics for sums/averages, ranges for GA4 distributions).
- `tag_save` duration runs from open or last save (includes permission prompt); `batch_finish`
  measures writing only; `playback_summary` measures active playback time.
- `batch_finish` with `cancelled` may have partial writes (`success_count`); `access_denied` writes
  nothing.
- `operations` is sorted and `+`-joined (e.g. `fields+numbering`). Batch text tools add
  `find_replace`, `change_case`, `copy_field`, `clean_up`, `disc` and report `field_save` with
  `origin = transform`; returning edited lyrics from `:feature:lyrics` reports `origin = lyrics_editor`
  and `kind = lyrics_editor` on standalone saves.
- `library_profile` reflects what the user chooses to list (exclusions and unsupported formats
  included only if visible). Process death drops an in-flight `playback_summary` or abandoned batch
  lyrics search, and re-opening an editor after process death logs `editor_open` again.
- `first_save` and `save_level` seed from prior editor saves (`UserSettings.successfulSaves`), which
  excludes batch saves (it also gates the Play review prompt at 3 and 25 saves). Users upgrading
  from pre-analytics versions who had only run batches fire `first_save` on their next save; measure
  clean activation on cohorts with `first_open` after the analytics release.

## User properties

| Property | Values |
|---|---|
| `library_size` | `0`, `1_100`, `101_500`, `501_1000`, `1001_5000`, `5001_20000`, `20001_plus` |
| `attention_share` | Incomplete songs %: `0`, `1_25`, `26_50`, `51_75`, `76_99`, `100` |
| `main_format` | Most common format in library |
| `save_level` | Lifetime saves (a batch counts as 1): `1`, `2_5`, `6_20`, `21_100`, `101_plus` |
| `used_batch`, `used_lookup`, `used_lyrics`, `used_player` | `yes` once used (unset otherwise) |

## Crash report keys

`CrashContext` (`:analytics:api`; `NoCrashContext` in `foss`) attaches non-identifying Crashlytics
custom keys under the same no-`String` rule (`AnalyticsContractTest`). Like crash reports, these do
not follow the usage-data switch.

| Key | Value | Updated |
|---|---|---|
| `library_size` | Same ranges as `library_size` user property; songs in hidden folders are left out | Each library presentation |
| `device_library_size` | Number of songs read from the device, hidden folders included | Each MediaStore query, before its rows are read |
| `heap_used` | Heap fill % (`0`…`100`, `ShareRange`); includes uncollected garbage, so only diagnostic alongside an unrelated OOM stack | Each library presentation |
| `heap_limit_mb` | Max heap size in MB | Launch |
| `low_ram_device` | `true` / `false` | Launch |
| `batch_size` | `SizeRange` of last started batch | Batch start |

## Setting up Google Analytics

GA4 only populates custom parameters from the day they are registered—**register new parameters
before shipping**. Under *Admin* in [Google Analytics](https://analytics.google.com):

1. **Data retention** (*Data collection and modification*): set event retention to **14 months**
   (default 2 months limits Explorations).
2. **Event-scoped custom dimensions (25 / 50):** `outcome`, `entry_point`, `kind`, `format`,
   `field`, `origin`, `has_cover`, `has_lyrics`, `same_album`, `duration_range`, `size_range`,
   `provider`, `result_rank`, `with_cover`, `layout`, `operations`, `lyrics_format`, `library_size`,
   `attention_share`, `lossless_share`, `main_format`, `top_missing_field`, `shuffle`, `setting`,
   `setting_value`.
3. **User-scoped custom dimensions (8 / 25):** the 8 user properties above (give `library_size`,
   `attention_share`, and `main_format` distinct display names such as `"User: main format"`).
4. **Custom metrics (8 / 50):** `item_count`, `field_count`, `result_count`, `failed_count`,
   `proposed_count`, `success_count`, `synced_count` (standard), `duration_ms` (milliseconds).
5. **Key events:** mark `first_save` and `save_complete`.
6. **Play Console *Data safety* & privacy policy:** declare *App interactions* and *Device or other
   IDs* collected for analytics (see Firebase's
   [Play Data Safety guide](https://firebase.google.com/docs/android/play-data-disclosure)).

### Checking on a device

Debug builds disable collection (`BuildConfig.COLLECTS_USAGE_DATA`) so test runs stay out of
reports. Opt in explicitly on a debug build (filter out `com.bobbyesp.metadator.debug` by stream):

```powershell
./gradlew :app:installPlaystoreDebug -Pmetadator.debugUsageData=true

# Log every event locally
adb shell setprop log.tag.FA VERBOSE
adb shell setprop log.tag.FA-SVC VERBOSE
adb logcat -s FA FA-SVC

# Stream live to GA4 Admin -> DebugView (and turn back off)
adb shell setprop debug.firebase.analytics.app com.bobbyesp.metadator.debug
adb shell setprop debug.firebase.analytics.app .none.
```

## Common queries

Core health metrics: **weekly saving users** (active users with `save_complete`) and **save failure
rate** (`tag_save` not `saved`/`partly_stored`, excluding `access_denied`).

| Question | GA4 query |
|---|---|
| Where do new users drop out? | Funnel: `first_open` → `permission_result = granted` → `editor_open` → `first_save` (check `entry_point = external_app` separately—needs no permission) |
| Who retains? | Weekly cohorts from `first_open` to `save_complete`, segmented by `save_level` and `used_*` |
| Is online lookup effective? | `lookup_apply` / (`lookup_search = found`); `result_rank` distribution; share of `kind = manual` |
| Which fields are still typed manually? | `field_save` by `field` and `origin` |
| Do users discover batch editing? | `tag_save` with `same_album = yes` where `used_batch` is unset |
| Do operations cause undo regret? | `tag_restore` (`kind = undo`, `outcome = restored`) / saves; `batch_undo` / `batch_finish` |
| Which unsupported formats matter? | `editor_load_failed` (`outcome = unsupported`) by `format` |
| Is a lyrics sync editor worth building? | `lyrics_view` by `kind`; `lyrics_search = plain` or `not_found` |
| Player vs. quick edit preview? | `playback_start` by `entry_point`; `playback_summary` by `duration_range` |
| Are defaults right? | `setting_change` by `setting` and `setting_value` |

## Adding an event

1. Reuse an existing event or parameter if it already answers the question.
2. Add it to `AnalyticsEvent` using only `WireValue`, numbers, booleans, and durations. Avoid
   [GA4 reserved parameter names](https://support.google.com/analytics/answer/9267744) (e.g.
   `source`, `value`).
3. Update `AnalyticsContractTest` and add unit tests verifying when it fires.
4. Document it in this file and register any new parameter in GA4 before releasing.

Never rename, reuse, or repurpose a released event, parameter, or wire value—add a new one. If a
new data category is collected, update `README.md`, the privacy policy, and Play *Data safety*.
