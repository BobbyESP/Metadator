# Usage data

The Play build reports how the app is used, to Google Analytics for Firebase: what people finish,
what fails and what they never find. It never reports what it is used on. The FOSS build has no
Firebase in it and reports nothing.

## How it works

- **`:analytics:api`** is the contract, in plain Kotlin. `Analytics` takes an `AnalyticsEvent` or a
  `UserProperty`, and both are built only from enums (`WireValue`), numbers, booleans and durations.
  There is nowhere to put a title, a path or an error message, and `AnalyticsContractTest` fails if
  an event gets such a place. An extension, a tag key or a provider that is not on a list is
  reported as `other` or `custom`, never as it is.
- **`:analytics:firebase`** sends them. Only the `playstore` flavor depends on it. Each flavor binds
  `Analytics` in its own `AnalyticsModule.kt`. FOSS uses `NoAnalytics`, and so does a Play build
  without `google-services.json`.
- **The values are written out** in each enum (`wire`), so renaming an entry in the code does not
  split its history in two.

| What | Reported from |
|---|---|
| Screens | `TrackScreens` (`:app`), from the top of the back stack. Only a fixed name is sent: keys hold URIs and titles. The player, which is not a destination, counts once it is fully open. Coming back to the app counts again; rotating does not. The SDK's own screen reports, one per activity, are off. |
| The editor | `EditReporter`. It remembers the album of the last song saved, in memory, to say whether the next one is in it. |
| Batches | `BatchReporter`. The end comes from `BatchRunner`, not from the screen, which may be gone. |
| Saves of any kind | `SaveRecorder`, in the application's scope. It keeps a count on the device (`UsageStore`). |
| The library | `LibraryProfiler`, when the library has not changed for 15 seconds: a song's missing tags are known once its file is read. |
| Settings and listening | `UsageTracker`, started in `App`. |
| Everything else | The ViewModel that knows how it ended. |

### The user's choice

It is on by default. *Settings → Share usage data* (`UserSettings.shareUsageData`) turns it off; the
switch only shows in a build that reports. Collection starts off (`firebase_analytics_collection_enabled`
is false in `:analytics:firebase`'s manifest), and `UsageTracker` turns it on from the setting
once the settings are read, so a user who said no is never collected, not even on the first launch
after their settings are restored on a new device.

Turning it off stops the collection and resets the installation's analytics id
(`resetAnalyticsData`), so turning it on again later starts as a new user instead of joining the
old history. It does not delete what was already sent. While it is off, `LibraryProfiler` does not
count its weekly event as sent, so the next one is not held back once it is on again. Crash reports
(Crashlytics) are separate, and the switch does not change them.

The SDK's advertising ID permissions and settings are the defaults.

## Events

Besides these, the SDK reports its own: `first_open`, `session_start`, `user_engagement`,
`app_update`, `app_remove`, `os_update`…

| Event | When | Parameters |
|---|---|---|
| `screen_view` | A screen is shown | `screen_name` |
| `permission_result` | The user answers the audio permission prompt | `outcome` |
| `first_save` | The first save ever, of any kind. Inflated after its first release: see [Reading it with care](#reading-it-with-care) | `kind` |
| `save_complete` | Something was written: a song in the editor, or a batch | `kind`, songs |
| `field_save` | Once per field a save wrote (once per batch, not per song) | `field`, `origin`, `kind` |
| `editor_open` | A song loads in the editor | `entry_point`, `format`, `has_cover`, `has_lyrics` |
| `editor_load_failed` | A song cannot be opened | `outcome`, `entry_point`, `format` |
| `tag_save` | A save in the editor ends, well or not | `outcome`, `entry_point`, `format`, `field_count`, `same_album`, time |
| `edit_discard` | Unsaved changes are thrown away on leaving | `entry_point`, `format`, `field_count`, time |
| `tag_restore` | An undo, or an older version from the history | `kind`, `outcome` |
| `lookup_search` | An online search ends | `kind` (`automatic` on opening it, or `manual`), `outcome`, `result_count`, `failed_count` (providers), time |
| `lookup_apply` | A result is applied to the song | `provider`, `result_rank`, `field_count`, `proposed_count`, `with_cover` |
| `lyrics_search` | A search for one song's lyrics ends | `outcome`, time |
| `lyrics_batch_search` | A search for many songs' lyrics ends or is stopped | `outcome`, `entry_point`, `success_count` (found), `synced_count`, `failed_count`, songs, time |
| `lyrics_view` | The player shows the lyrics, once each time they are opened | `kind`, `layout` |
| `batch_start` | A batch is applied | `kind`, `entry_point`, `operations`, songs |
| `batch_finish` | A batch ends | `outcome`, `kind`, `entry_point`, `operations`, `success_count`, `failed_count`, songs, time |
| `batch_undo` | A whole batch is undone | `kind`, `success_count`, songs |
| `library_profile` | The library is described, at most once a week | `library_size`, `attention_share`, `lossless_share`, `main_format`, `top_missing_field` |
| `library_search` | The user stops typing for two seconds | `outcome` (`found` or `empty`) |
| `library_filter` | A filter is turned on | `kind`, `format` |
| `library_sort` | A sort is chosen | `kind` |
| `playback_start` | A queue starts | `entry_point`, `shuffle`, songs |
| `playback_summary` | Playback has been paused for two minutes, or its queue is emptied | songs, time |
| `setting_change` | A setting changes | `setting`, `setting_value` |

- **songs** is `item_count` and `size_range`; **time** is `duration_ms` and `duration_range`. The
  number is for sums and averages, the range for distributions: GA4 does not give percentiles of a
  custom metric.
- `tag_save`'s time runs from when the song was opened, or last saved, and includes the permission
  prompt. `batch_finish`'s is the writing alone. `playback_summary`'s is the time music really
  played.
- `batch_finish` with `cancelled` may have saved some songs: `success_count` says how many. With
  `access_denied` nothing was written.
- `operations` is a list in a fixed order, such as `fields+numbering`. The batch editor's tools add
  `find_replace`, `change_case`, `copy_field`, `clean_up` and `disc`; a field they write is
  reported by `field_save` with `origin` = `transform`.
- A song that is asked for again after its process died is opened again.
- If the process dies while music plays, or within two minutes of a pause, that `playback_summary`
  is lost. A search for many songs' lyrics that is left halfway is not reported either.
- `library_profile` describes what the app lists: folders left out, and formats that cannot be
  edited, are only in it if the user lists them. What people try to open and cannot is in
  `editor_load_failed`.

## User properties

| Property | Values |
|---|---|
| `library_size` | `0`, `1_100`, `101_500`, `501_1000`, `1001_5000`, `5001_20000`, `20001_plus` |
| `attention_share` | Songs that need attention, in percent: `0`, `1_25`, `26_50`, `51_75`, `76_99`, `100` |
| `main_format` | The format of most songs |
| `save_level` | Saves ever; a batch is one: `1`, `2_5`, `6_20`, `21_100`, `101_plus` |
| `used_batch`, `used_lookup`, `used_lyrics`, `used_player` | `yes` once used, ever |

A property is set from the moment it is known, and does not change earlier events. It is missing
(`(not set)`) until then: whoever has no `used_batch` has not run a batch since this was released.

## Crash report keys

A full heap crashes wherever the next allocation happens, so a crash report alone cannot tell a large
library from a leak. `CrashContext` (`:analytics:api`) adds Crashlytics custom keys, under the same
rule as events: ranges, numbers and booleans, never a `String` from the user's data
(`AnalyticsContractTest` checks it). Each key keeps its latest value until the process ends. Like crash
reports themselves, they do not follow the usage data switch. FOSS sets nothing (`NoCrashContext`).

| Key | Value | Set |
|---|---|---|
| `library_size` | The ranges of the user property | Each time the library is presented |
| `heap_used` | How full the heap is, in percent: `0` … `100`, as `attention_share`. It counts garbage not yet collected, the previous presentation included, so it reads high on a healthy library: only a high value on a crash with an unrelated stack points at a full heap | Each time the library is presented |
| `heap_limit_mb` | The most the heap can grow to, in MB | Once, at launch |
| `low_ram_device` | `true`, `false` | Once, at launch |
| `batch_size` | The songs of the last batch started, as `SizeRange` | When a batch starts |

## Setting up Google Analytics

GA4 only reports on a custom parameter from the day it is registered, so **do this before
publishing the version**. In [Google Analytics](https://analytics.google.com), under *Admin*:

1. **Data retention** (*Data collection and modification*): event data for **14 months**. It starts
   at 2, and [limits Explorations](https://support.google.com/analytics/answer/7667196), not the
   standard reports.
2. **Custom definitions**, event-scoped **dimensions** (24 of 50): `outcome`, `entry_point`, `kind`,
   `format`, `field`, `origin`, `has_cover`, `has_lyrics`, `same_album`, `duration_range`,
   `size_range`, `provider`, `result_rank`, `with_cover`, `layout`, `operations`, `library_size`,
   `attention_share`, `lossless_share`, `main_format`, `top_missing_field`, `shuffle`, `setting`,
   `setting_value`.
3. **Custom definitions**, user-scoped **dimensions** (8 of 25): the user properties above. Three
   share their name with an event parameter, so give them another display name ("User: main
   format").
4. **Custom definitions**, **metrics** (8 of 50): `item_count`, `field_count`, `result_count`,
   `failed_count`, `proposed_count`, `success_count` and `synced_count` (standard unit), and
   `duration_ms` (milliseconds).
5. **Key events**: mark `first_save` and `save_complete`.
6. **Debug builds** send nothing (`BuildConfig.COLLECTS_USAGE_DATA`), though they show the switch,
   so test runs stay out of the reports. To check events on a device, build one that sends, as
   `com.bobbyesp.metadator.debug`, and filter it out of the reports by its stream:
   `./gradlew :app:installPlaystoreDebug -Pmetadator.debugUsageData=true`.

In the **Play Console**, update *Data safety* and the privacy policy to match: app interactions, and
device or other IDs, both collected for analytics. Check Firebase's
[guide to the form](https://firebase.google.com/docs/android/play-data-disclosure) for the rest of
what its SDKs collect.

### Checking it on a device

```powershell
# A debug build sends nothing unless built with -Pmetadator.debugUsageData=true
# Every event, in the log
adb shell setprop log.tag.FA VERBOSE
adb shell setprop log.tag.FA-SVC VERBOSE
adb logcat -s FA FA-SVC

# Live in Google Analytics (Admin, DebugView), and back to normal
adb shell setprop debug.firebase.analytics.app com.bobbyesp.metadator.debug
adb shell setprop debug.firebase.analytics.app .none.
```

## Studying it

The measure to watch is **how many people save something each week**: active users with a
`save_complete`. The one that must not get worse is the **save failure rate**: the share of
`tag_save` that is not `saved` or `partly_stored`, leaving out `access_denied`, which is the user's
answer.

| Question | Where to look |
|---|---|
| Where do new users drop out? | Funnel: `first_open` → `permission_result` = `granted` → `editor_open` → `first_save`. Opening a file from another app needs no permission, so look at it apart (`entry_point` = `external_app`). |
| Who comes back? | Cohorts, from `first_open` to `save_complete`, by week. Compare users by `save_level` and by what they have used. |
| What makes them stay? | Retention by what was used in the first week. It shows what goes together, not what causes it: that takes an experiment. |
| Is online search good enough? | `lookup_apply` over `lookup_search` = `found`; `result_rank` (a good ranking is mostly `1`); `kind` = `manual` (the first search was not enough). |
| Which fields are still typed by hand? | `field_save` by `field` and `origin`. Much of `manual` is something a lookup could fill. |
| Do people find batch editing? | `tag_save` with `same_album` = `yes` among users with no `used_batch`. |
| Does an operation cause regret? | `tag_restore` with `kind` = `undo` and `outcome` = `restored`, over saved songs; `batch_undo` over `batch_finish`. |
| Which formats are missing? | `editor_load_failed` = `unsupported`, by `format`. |
| Is a lyrics sync editor worth it? | `lyrics_view` by `kind`, and `lyrics_search` = `plain` or `not_found`. |
| Is it a player, or a way to check edits? | `playback_start` by `entry_point`; `playback_summary` by `duration_range`. |
| Are the defaults right? | `setting_change` by `setting` and `setting_value`. It counts changes, not how many have each value. |

### On your computer

Events one by one are only available through the BigQuery export, which is not set up. Without it
the data comes out aggregated, and a question not covered by the parameters above cannot be answered
later. There are two ways to get it:

- **By hand**: build the table in *Explore*, with the dimensions you need, and export it as CSV.
- **With a script**: the [Google Analytics Data API](https://developers.google.com/analytics/devguides/reporting/data/v1/quickstart),
  which has a Python client. A custom dimension is `customEvent:outcome` or `customUser:save_level`,
  a metric `customEvent:item_count`, and users are `activeUsers`. Cohorts are a
  [`cohortSpec`](https://developers.google.com/analytics/devguides/reporting/data/v1/advanced). Always
  filter by `eventName`, and by `streamId` to leave debug builds out. Keep the credentials out of
  this repository.

Save the weekly tables from the first week on: they are the series that forecasts are made from.

- **Do not add up unique users** across rows, days or weeks: someone in two rows counts twice. Ask
  for the total in a report of its own.
- **Few users make noisy percentages.** Use a confidence interval (Wilson's, for a share) before
  calling a difference one, and correct for it when comparing many segments. GA4 also withholds rows
  with very few users.
- **Durations are skewed**: use the ranges rather than the average.

### Forecasting growth

Take **installs, uninstalls and active devices from the Play Console**. GA4 leaves out the FOSS build
and whoever turned usage data off, and its `first_open` counts a reinstall as someone new. From GA4
take the **rates**: retention by cohort, and the share of users who save. Together they give a simple
model: next week's active users are this week's new ones, plus what the retention curve keeps of each
earlier cohort.

With under a year of data there is no seasonality to learn, so prefer a plain model (the one above,
or exponential smoothing on the weekly series). Test it on weeks it has not seen, and give a range
rather than one number. Mark releases and mentions in the press, which change the trend.

### Reading it with care

- Whoever updates from a version without these events starts from zero, except in `save_level` and
  `first_save`, which count their earlier saves in the editor (`UserSettings.successfulSaves`).
- **`first_save` is inflated right after the release that adds it.** Versions before it never
  counted batch saves, so someone who had only ever saved through batches looks like someone who
  never saved, and their first save after updating is reported as `first_save` (and `save_level`
  starts at 1 for them). It happens once per such user and fades on its own: anyone who installs
  this version or a later one is counted exactly. For activation, look only at users whose
  `first_open` comes after the release. It is left as is on purpose: the history does not exist to
  correct it, and holding back `first_save` for every updated user would trade it for an
  undercount. Batch saves still do not add to `successfulSaves`, which times the Play review prompt
  (after the 3rd and 25th save).
- Whoever turns usage data off is not there, and may not be like those who leave it on.
- The data shows where people get stuck, not what they wish for: ask them that.

## Adding an event

1. Start from the question it answers. If an event or a parameter already does, use it.
2. Add it to `AnalyticsEvent`, from `WireValue`s, numbers, booleans and durations. Reuse the
   parameters there are (`outcome`, `entry_point`, `kind`…). A name that Google Analytics
   [gives a meaning](https://support.google.com/analytics/answer/9267744), such as `source` or
   `value`, cannot be used.
3. Add it to `AnalyticsContractTest`, which fails without it, and test when it is reported.
4. Add it here, and register any new parameter in GA4 before publishing.

Never rename an event, a parameter or a value that was released, nor give it another meaning: add a
new one. If it collects a new kind of data, update the README, the privacy policy and *Data safety*
too.
