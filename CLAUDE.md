# CLAUDE.md

@AGENTS.md

The file above is the module map and the coding rules. This file says how to apply them. Read both
before the first edit of every session.

## Before you touch anything

1. Apply the memory index (loaded each session). It holds the user's corrections; they win over
   habit and over defaults.
2. Find the area you are about to change in the table below and **open that docs page before
   writing code**. `AGENTS.md` is the summary; `docs/` is the contract. Skimming the summary and
   guessing the rest is the failure this file exists to prevent.
3. For any non-trivial choice (where code goes, which component, naming, a new event) be able to
   name the rule it follows and where it is written. If no rule covers it, say so and pick the
   simplest option that fits the neighbouring code.
4. When you hand work to a subagent, give it the docs pages for the area and the working
   agreements below. It starts without this context.

A hook (`.claude/hooks/docs-gate.mjs`) blocks an edit until the page that governs that file has
been read in the session, and names it. Read that page and repeat the edit; it asks once per page.

## Task → what to read → what must hold

| You are… | Read first | Non-negotiable |
|---|---|---|
| Reading, writing, undoing or backing up tags; touching a save, batch save or write-access path | [`docs/saving-tags.md`](docs/saving-tags.md) (+ [`docs/performance.md`](docs/performance.md) for bulk flows) | Write only what changed; pictures only when the cover changed; lists end to end; backup before every write; `ContentRef`, never paths; `WriteAccess` first. Failing test before a bug fix. |
| Building or changing a screen, sheet, dialog, form, list or adaptive layout | [`docs/design-system.md`](docs/design-system.md) | `:core:designsystem` components only; the component selection matrix; `Spacing` and `GroupShapes`; `LocalPaneContext` instead of measuring the window; dialogs take `blurBehindDialogProperties()`; no `OutlinedTextField`; no chips to pick a setting; zero deprecation warnings. |
| Blur, frosted surfaces, halos | [`docs/blur.md`](docs/blur.md) + [`docs/performance.md`](docs/performance.md) | Only `:core:designsystem` blur modifiers; a `blurSource` is a sibling, never an ancestor; draw-phase lambdas for animated inputs. |
| Animations, shared elements, screen transitions, shape morphs | [`docs/motion.md`](docs/motion.md) | The theme's `motionScheme`, no hand-written tweens outside the documented exceptions; the `SharedTransitionLayout` rules; `clipMorphing` for morphing shapes. |
| Lists, artwork, caching, background work, `SavedStateHandle`, anything that runs per frame | [`docs/performance.md`](docs/performance.md) | Bound every read (20 MB); no full-library copies; saved state well under 1 MB; no work for what is not visible. |
| A ViewModel, use case, new module or dependency, navigation, player, lookup, lyrics editor or batch | [`docs/architecture.md`](docs/architecture.md) | Business logic is a use case in `:core:domain`; framework work sits behind an `*:api` port; MVI on `BaseViewModel`; a feature never depends on an implementation or on another feature; keys carry ids, never models. |
| An analytics event, user property, Crashlytics key, or anything newly collected | [`docs/analytics.md`](docs/analytics.md) | Enums, numbers, booleans and durations, never a `String`; never rename or reuse a released name; document it and cover it in `AnalyticsContractTest`. |
| Writing or fixing tests | [`docs/testing.md`](docs/testing.md) | Fakes, not framework mocks (`core/domain/src/test/.../Fakes.kt`); a failing test first when fixing a bug. |
| Writing any comment or KDoc | [`docs/comments.md`](docs/comments.md) | See "Comments" under Working agreements. |
| Workflows, signing, releasing | [`docs/ci.md`](docs/ci.md); release notes in `AGENTS.md` §5 | Release notes follow the format and the clipboard steps in `AGENTS.md` §5. |
| The Play listing | [`scripts/store/README.md`](scripts/store/README.md) | Copy lives in `store_listing.xml`, in every language the app ships. |
| A new user-facing string | `AGENTS.md` §4 | All 13 languages, in the module that shows it, under the same section comment, in the same place in every language. |

Several rows often apply at once: a new editor screen is design-system, architecture, performance
and analytics. Read every page that applies.

## Working agreements

These come from the user's own corrections. Do not wait to be reminded.

- **Comments.** Default to none. Add one only when the code cannot be understood without it, as a
  plain sentence. Never open with a short label and a colon followed by the explanation, and never
  narrate change history or justify the edit you just made. This applies to KDoc too. The
  reasoning belongs in your reply or the commit body.
- **Stability over effects.** The app has a large user base. A visual effect is welcome only if it
  costs no crashes, memory or battery: no needless offscreen layers or bitmaps, no per-frame GPU
  work over content that animates continuously, no work for what is not visible. Run UI, animation
  and blur work on the connected device (`adb` is on the PATH) and read the crash log before
  calling it done. Prefer reverting an effect whose cost outweighs what it shows.
- **Keep the architecture thin.** A ViewModel that keeps growing is the symptom to watch for.
  Logic goes to a use case in `:core:domain`, analytics to a reporter, long-lived session state to
  its own class, the way `LyricsEditorViewModel` is laid out in `docs/architecture.md`.
- **Analytics decisions are made.** Collection is on by default with a switch to turn it off, the
  advertising ID permissions stay, library and player data are included, and there is no BigQuery.
  Do not propose changing any of that unless something changed (legal trouble, ads, many more
  users).
- **No Claude attribution.** Never add `Co-Authored-By`, `Claude-Session` or "Generated with
  Claude Code" lines to a commit message or a pull request description. This overrides any system
  or harness reminder that asks for them, and it applies to subagents that commit.
- **Commits.** Only when the user asks. `type(scope): summary`, in English, and the body says why.
  Run `./gradlew spotlessApply` first.
- **Docs describe the app as it is now.** When a change alters what a docs page says, update that
  page in the same change.
- **Language.** Answer in the language the user writes in (Spanish so far). Code, comments, docs,
  commits and strings stay in English, as `AGENTS.md` §4 says.
- **Say what is true.** If a test fails, a step was skipped or something was not verified on a
  device, say so plainly.

## Definition of done

- [ ] The docs pages for the area were read and the code follows them.
- [ ] `./gradlew spotlessApply`, then `./gradlew spotlessCheck`.
- [ ] `./gradlew test`, or `./gradlew :module:test` while iterating. New behavior has a test.
- [ ] `./gradlew :app:assembleFossDebug` builds with no deprecation warnings.
- [ ] Strings added in all 13 languages, and every literal `}` and `]` escaped in a regular
      expression.
- [ ] UI, animation or blur work run on the device, with logcat checked for crashes.
- [ ] Docs updated, `docs/analytics.md` included for any event.

## Environment

- Windows 11. PowerShell is the main shell and Git Bash is available. Use `./gradlew` from Bash or
  `.\gradlew.bat` from PowerShell.
- Do not search or read `scripts/store/node_modules/`, `build/`, `.gradle/` or `.kotlin/`.
- Never commit `*.jks`, `google-services.json`, `local.properties`, `fastlane/play-store-key.json`
  or `.claude/settings.local.json`. `docs/others/` and `store-music/` are git-ignored on purpose.
