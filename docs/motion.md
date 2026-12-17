# Motion & shared transitions

How Metadator animates screens, surfaces, shared elements, and shapes. Read this before adding or
modifying any `SharedTransitionLayout`, `sharedElement`, `sharedBounds`, navigation transition, or
shape morph.

## Timing model

Default to `MaterialTheme.motionScheme` (`MotionScheme.expressive()`): **spatial** specs for
movement and size changes, **effects** specs for opacity and color. `MetadatorTheme` creates a
single `MotionScheme.expressive()` instance for the app's lifetime because Material keys running
shape morphs by spec identity.

Hand-written tweens are allowed only where a spring physically cannot satisfy the interaction:

| Exception | Where | Why a tween is required |
|---|---|---|
| Predictive back | `NavigationMotion.predictiveBack` | `NavDisplay` seeks the transition by gesture progress; independent springs would drift out of sync under the finger. |
| Player sheet drag | `SheetMotion.timeline()` | `SeekableTransitionState` seeks a linear 0→1 timeline while dragging so edges stay glued to the finger; `SettleSpring` / `OpenSpring` supply the spring physics on release/tap. |
| Focus replacements | `ThroughFocus` (`RolledIn`, track changes) | Outgoing items must start slow and exit at peak velocity (`EmphasizedAccelerate`), which a spring cannot produce. |
| Cover travel arcs | `SongMotion` (`morphSpec`, `coverArcSpec`) | Coordinated emphasized `PathEasing` + `SlightArc` bow with phased leave/arrive/settled delays so text never collides with the travelling cover. |

All animated values that change per frame (blur radius, alpha, corner radius, morph progress, sheet
fraction) must be read in the **draw or placement phase** via lambdas or `State` objects—never in
composition.

## `SharedTransitionLayout` scopes

Metadator has **two** `SharedTransitionLayout` scopes. Never mix keys or modifiers across them.

| Scope | Owner | Purpose |
|---|---|---|
| `LocalNavSharedTransitionScope` | `MetadatorNavDisplay` (`:core:navigation`) | Cross-destination transitions via `Modifier.sharedElementAcrossDestinations(key)` and arrival check `isDestinationSettled()` (`NavigationMotion.kt`). |
| `PlayerSheet` scope | `PlayerSheet` (`:feature:player`) | Bar ↔ full player (`SheetPieces.kt`) and stacked player ↔ lyrics (`LyricsMorph.kt`). |

### Rules for every shared transition

1. **Skip lookahead on inner content of resizing containers.** When a container uses
   `ResizeMode.RemeasureToBounds`, wrap its inner content in `skipToLookaheadSize()` (and
   `skipToLookaheadPosition()` for full-screen content revealed like a window). Without this,
   children relayout every frame inside changing bounds and shared elements jump on frame 1.
2. **Use `sharedElement` for identical pieces, never two cross-fading copies.** During a seeked
   transition, two fading elements animate separate bounds and split into a double image.
   `PlayPauseButton` is one `sharedElement` filling its full 48 dp touch target (not a 40 dp button
   inside a 48 dp target, which jumps on frame 1).
3. **Share the Coil `cacheKey` on shared artwork.** Both ends must request `ArtworkImage` under the
   same `cacheKey` so the arriving composable starts with the decoded bitmap already in memory.
4. **Keep shared elements mutually exclusive—never nest active ties.** Placing a shared element
   inside another active shared element breaks placement. In the player, `LyricsMorph` and
   `SheetPieces` share one scope; `Modifier.sheetPiece()` attaches sheet ties *only* when
   `LyricsMorph.atRest` is true, and detaches them while stacked views swap.
5. **Never frost inside an active shared transition.** Shared elements render in the transition
   overlay, where Haze's `Modifier.frosted` flickers. Render solid until settled, keep
   `Modifier.blurHalo` as a sibling outside `AnimatedContent`, and use `Modifier.dissolved`
   (`Modifier.blur`-based) for unshared chrome (see [blur.md](blur.md)).
6. **Animate corners in the draw phase, not via shared elements.** `AnimatedCornerShape` and
   `MorphingCornerShape` read animated `Dp`/fraction values inside `createOutline`, and the same
   shape is passed to `clipInOverlayDuringTransition` so overlay children inherit the clip.
7. **Know when *not* to use a shared element:**
   - When paths would collide with a larger moving element (e.g. the song title is unshared between
     bar and full player because the growing cover crosses its horizontal slot).
   - When an element already owns a tie to an outer scope (e.g. wide-layout `ImmersiveLyricsInfo.Top`
     moves the cover via explicit layout arithmetic in `WideGeometry.kt` so the cover keeps its
     single `PlayerSheet` tie).

## Navigation transitions (`NavigationMotion`)

All screen transitions live in
`core/navigation/src/main/kotlin/com/bobbyesp/metadator/core/navigation/motion/NavigationMotion.kt`;
screens never define their own transitions.

- **Forward / backward:** Theme springs (`defaultSpatialSpec`, `fastEffectsSpec`,
  `defaultEffectsSpec`) with `IntOffset.VisibilityThreshold` (1 px). Without a 1 px threshold,
  springs settle to sub-pixel precision and keep both screens composed long after motion stops.
- **Predictive back:** Equal-length tweens (`GESTURE_MS = 250`) so `NavDisplay` seeks every
  property uniformly under the finger, paired with `BehindTheGesture` (`Modifier.outOfFocus`,
  draw-phase layer active only during the gesture).
- **Entry identity:** `MetadatorApp` remembers its entry provider; `NavDisplay` completes a
  released back gesture only when the scene's entry identity matches the target stack entry.
- **Collection covers (`CollectionCover.kt`, `:feature:library`):** the cover of an album card is
  tied to the full-width cover in its page header with `sharedElementAcrossDestinations`, and both
  ends request `ArtworkImage` under the same `cacheKey` (`coverKey()`). It is tied only when
  `LocalPaneContext.isSolePane`, because beside another pane both covers can be on screen at once.
  Artist pages are not shared. The shared element shows the destination's version of the picture
  for the whole transition, so on a back gesture the cookie became the list's circle at once; the
  cookie now travels whole with the page.
- **Leaving the page:** the header cover is shared only while the page arrives (`sharedCoverUnlessLeaving`, from `isDestinationLeaving()`), so a back gesture moves it with the page instead of detaching it.
- **Over a shared element:** a shared element is drawn in an overlay above everything, so anything
  that must stay on top of it (the header's fade and title) uses `Modifier.overSharedElements()`. It is drawn in the overlay only while the page arrives or is settled; once the page is leaving, including a back gesture grabbed halfway through the opening, it is drawn in the page so it moves and clips with it.
- **Collection page header:** the page opens with what the key's `CollectionPreview` carries (cover,
  subtitle, song count, accent), so the header is complete on the first frame and only the song list
  loads afterwards. The cover trails the list while it scrolls away (`Modifier.heroParallax`, read
  in the layer so scrolling recomposes nothing) and the back button turns into a bar with the title
  as the header leaves (`CollectionTopBar`, read while drawing). The header image also zooms in
  slightly as it goes, and its title lags behind the list and fades (`Modifier.heroTitle`). The
  action buttons pop in once with the theme's spatial spring after the page has arrived
  (`Modifier.popIn`, held until `isDestinationSettled()` so the accent color is already applied).
  Rows also grow from 94 % as they lift in. The first eight rows lift in one
  after another once per visit (`Modifier.rowEntrance`, theme springs started with `delay`), and
  the window closes 1.2 s after the songs arrive so rows that scroll in later never animate.

## Player transitions (`:feature:player`)

### Bar ↔ full player (`SheetPieces.kt`, `SheetMotion.kt`)

`PlayerSheet` sits in the app shell (not as a `NavKey`) so `PlayerSheetState` can write drag
position frame-synchronously into `SeekableTransitionState` with zero coroutines per touch event.

- **One linear timeline, spring-driven externally:** Container, cover, and play button all use
  `timeline()` (`400 ms`, `LinearEasing`). Keeping every piece on the same linear curve ensures
  none outruns and clips against the container edges during a drag. Release hands off to
  `SettleSpring` (carrying finger velocity); tapping the bar uses softer `OpenSpring`.
- **Overshoot:** `SeekableTransitionState` clamps at `[0, 1]`, so spring overshoot beyond either
  end is drawn on the outer sheet (`EXPANDED_SWELL`, `COLLAPSED_DIP`).
- **Phased unshared chrome:** Bar-only content dissolves out by `BAR_GONE_BY` (`0.2`); screen-only
  content dissolves in between `SCREEN_FROM` (`0.45`) and `SCREEN_BY` (`0.9`) once the container
  covers most of the window.
- **Paused cover scale (`artworkStepBack`):** Both bar and full covers interpolate toward
  `PAUSED_COVER_SCALE` by `sheet.fraction` so the single drawn cover never jumps on frame 1.
- **Surface & halo:** Container uses `ExitTransition.None` (never transparent mid-transition) and
  corners straighten late (`StraightenLate` / `RoundEarly`). `BarHalo` sits as a sibling outside
  `AnimatedContent` and outside `MetadatorAccentTheme`, fading out as soon as `sheet.fraction > 0`.

### Stacked player ↔ lyrics (`LyricsMorph.kt`, `SongMotion.kt`)

- Reuses the sheet's `SharedTransitionScope` with separate keys (`MorphPart.Artwork`,
  `MorphPart.PlayButton`, `MorphLine(slotKey)`).
- Cover travels on `coverArcSpec()` (`SlightArc`, 500 ms Material `Emphasized` `PathEasing`, 10%
  upward bow); play button and active lyric line travel straight (`morphSpec()`).
- **Active lyric line (`morphLine`):** Because preview and list typeset the line differently,
  `sharedBounds` uses `ResizeMode.scaleToBounds(ContentScale.Fit, Alignment.CenterStart)` with a
  rapid 90 ms linear swap (`LINE_SWAP_MS`) so words never double-image. Both views share one
  `PlaybackClock` and pin `travellingLine` at switch start so the tie never changes mid-flight.
- **Phased text:** Leaving chrome exits fast (`morphLeavingSpec`, 120 ms); arriving chrome enters
  late (`morphArrivingSpec`); elements beside the landing cover wait until settled
  (`morphSettledSpec`).

## Focus transitions & shape morphs (`:core:designsystem`)

- **`ThroughFocus` & `RolledIn` (`RolledIn.kt`):** Rolls content in/out vertically while passing
  through `Modifier.dissolved` (`EmphasizedAccelerate` out, `EmphasizedDecelerate` in with stagger).
  Leaves content unclipped; pass `room` (`Modifier.withRoom`) when child effects (like lyric glows)
  draw outside layout bounds.
- **`ExpressiveShapes` & `MorphingShape` (`ExpressiveShapes.kt`):**
  - Material cookie polygons (`ExpressiveShapes.cookie(lobes)`) animate via `MorphPolygonShape`
    (`rememberMorphingShape` / `rememberEntranceMorph`), reading progress in the draw phase.
    `rememberEntranceMorph(enabled = ...)` holds the morph until a screen's own transition has
    finished (`isDestinationSettled()`). Once it has played it is remembered with
    `rememberSaveable`, so it does not replay when a lazy item scrolls back or on rotation.
  - Use **only** on standalone solid fills (empty states, swatches) or one prominent picture
    (artist page header, gated on `ExpressiveShapes.isPictureClipSmooth` / API 33+ for smooth path
    antialiasing). Never use on scrolling list rows or album covers.
  - **Clipping rule:** Clip morphing shapes with `Modifier.clipMorphing(shape)` (wraps progress in
    a per-frame `MorphFrame` inside `graphicsLayer`). Never use `Modifier.clip` or `Surface(shape)`
    for a morphing shape—they cache the outline from the first frame while size stays constant.
