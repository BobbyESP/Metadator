# Blur

All blur logic lives in `:core:designsystem`
(`core/designsystem/src/main/kotlin/com/bobbyesp/metadator/core/designsystem/blur/`, tested in
`BlurLevelTest`). [Haze](https://github.com/chrisbanes/haze) is an `implementation` dependency of
`:core:designsystem` only—no Haze type leaks to other modules.

Blur replaces Material shadows for floating surfaces while keeping the surface's translucent
Material color role. `BlurDefaults` holds all radii, spreads, and opacities.

## Modifiers

Full parameter docs live in `Blur.kt` and `Focus.kt`.

| API | Engine | Purpose & key rule |
|---|---|---|
| `rememberBlurSource()` / `Modifier.blurSource(source, zIndex)` | Haze | Records content scrolling beneath floating surfaces. Must be a **sibling** of what blurs it, never an ancestor. Content must pass beneath via padding, not insets. `zIndex` orders overlapping sources. |
| `Modifier.frosted(source, containerColor, shape, amount)` | Haze | Translucent blurred surface over a source. Pass the solid Material color role; make the surface's own container transparent with no shadow. Used on wide-player floating controls and menus. |
| `Modifier.fadingFrost(source, containerColor, clearEdge, fade, amount)` | Haze | Progressive frost fading toward `clearEdge` (used at the bottom of library lists above the nav bar; the library header itself is opaque with a cheap top gradient). Active only when `BlurDefaults.isHaloAvailable` (API 33+ single-pass gradient); no-op elsewhere. |
| `Modifier.blurHalo(source, shape, strength)` | Haze | Softens content around a floating element instead of casting a shadow. Drawn outside layout bounds (`reserveSpace = true` for popups). Used on player bar, floating toolbars, and menus. |
| `Modifier.outOfFocus(bounded) { radius }` / `outOfFocus(fraction, scrim)` | `Modifier.blur` | Blurs content itself: screens behind player/predictive-back (`bounded = true`) or inactive lyric lines (`bounded = false`). Detaches the `RenderEffect` layer completely via `computedStateOf` when `radius == 0.dp`. |
| `Modifier.dissolved { presence }` / `Modifier.defocused { amount }` | `Modifier.blur` | Focus-based transitions between surfaces (e.g. unshared player-sheet chrome). Safe during shared element transitions because it does not use Haze. |
| `Modifier.withRoom(room) { effect }` | Layout | Expands layer bounds for a blur/fade without changing layout size (prevents clipping effects like lyric glows). |
| `blurBehindDialogProperties()` | Platform | Passed as `properties` to every dialog so the system blurs behind the dialog window (`BlurDefaults.BehindOverlayRadius` + `BlurredScrimOpacity`). Falls back to standard Material dialog below `Full`. |

## `BlurLevel` & fallbacks

The theme provides `BlurLevel` once via `ProvideBlurLevel(rememberBlurLevel(preferred))`. Every
modifier adapts automatically, so screens never inspect device capabilities directly.

| Level | Condition | Behavior |
|---|---|---|
| `Off` | Below Android 12, Android Go, battery saver, or thermal *severe* | Nothing blurs. `blurSource` records nothing; `frosted` draws `containerColor` at 96% itself (Haze fallback would be invisible with no recorded source); halos and focus blurs are no-ops. |
| `Reduced` | < 3 GB RAM, thermal *moderate*, or system window blur disabled | Frosted surfaces only, at Haze's lowest input resolution. |
| `Full` | Otherwise | All effects enabled at Haze's balanced resolution. |

- `rememberDeviceBlurLevel()` tracks battery saver, thermal status, and
  `LocalWindowInfo.isCrossWindowBlurEnabled` live.
- `rememberBlurLevel(preferred)` only caps **downward**—user preference can never override battery
  saver or thermal throttling.
- **Solid alternatives:** Check `BlurDefaults.isHaloAvailable` (`Full` + Android 13+) when an
  element needs to keep its Material shadow as a fallback (player bar, floating toolbars, menus).
  Below `Full`, `outOfFocus` uses a darker scrim (`BlurDefaults.SharpScrimOpacity`). The full
  player's backdrop (`rememberArtworkWash`) uses a downsampled cubic-filtered wash and works at
  every level.
- **`LocalBackdropSource`:** Provided by the app shell for window-level overlays (player bar, popup
  menus). The shell records `blurSource(backdrop).background(surface)` so gaps between panes stay
  opaque instead of exposing the blurring surface's fallback color. Screens with their own toolbars
  record their own list source. When `LocalBackdropSource` is `null` (previews, separate windows),
  menus fall back to standard Material containers.

## Performance & animation rules

- **Read animated values in the draw phase:** Always pass lambdas (`amount`, `strength`, `radius`,
  `fraction`) so animations redraw without recomposing.
- **Do not rebuild blur per frame:** Haze rebuilds blur on color or radius changes, but only fades
  on alpha changes. Animate `amount` (never color); to fade frost in/out, paint the resting color in
  `drawBehind { drawRect(surface) }` and animate `amount`. Halo radius steps in whole dps. Multiple
  surfaces sharing a source render it once.
- **Detach when idle:** Remove inactive halos/blurs from the modifier chain via `computedStateOf`
  rather than leaving them at `0` (sources only record while something blurs them).
- **Keep halos out of enter/exit animations:** Scaling/sliding clips the halo with the element;
  animate `strength` instead.
- **Never frost during shared element transitions:** Transition overlays cause Haze surfaces to
  flicker; render solid until settled (see [motion.md](motion.md)).

## Setting

*Settings → Appearance → Blur* (`BlurPreference` / `UserSettings.blur` / key `blur_preference`) maps
*Automatic*, *Light*, and *Off* to `Full`, `Reduced`, and `Off`. The setting is hidden below
Android 12.
