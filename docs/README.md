# Metadator documentation

How each subsystem works and why it is built that way. Project map and coding rules live in
[`AGENTS.md`](../AGENTS.md).

| Document | Covers | Read when |
|---|---|---|
| [architecture.md](architecture.md) | Module boundaries, library pipeline, lookup, navigation, snackbars, theme, player, batch flows | Changing cross-module wiring, library queries, navigation, player, or batch features |
| [design-system.md](design-system.md) | Tokens, component selection matrix, surface colors, adaptive breakpoints, edge-to-edge & insets | Creating or modifying any screen, sheet, dialog, form, or adaptive layout |
| [saving-tags.md](saving-tags.md) | Diff-only writes, backups and edit history, ID3v2 lyrics, write access, process death | Touching any tag read/write, backup, undo, or scoped-storage path |
| [performance.md](performance.md) | Memory caps, battery/thermal rules, draw-phase GPU discipline, Binder 1 MB budget & process death | Touching large lists, artwork, caching, background work, or `SavedStateHandle` |
| [blur.md](blur.md) | Design-system blur modifiers, `BlurLevel` fallbacks, draw-phase constraints | Adding or modifying frosted surfaces, halos, or focus blurs |
| [motion.md](motion.md) | `SharedTransitionLayout` scopes and rules, `NavigationMotion`, player/lyrics morphs, shape morphing | Adding or editing shared elements, screen transitions, or morph animations |
| [analytics.md](analytics.md) | Event/property/crash-key catalog, GA4 setup, debugging, adding events | Adding or changing analytics, Crashlytics keys, or Play Data Safety |
| [testing.md](testing.md) | Test pyramid, fake conventions, hardware verification checklist | Writing tests or verifying a release on a device |
| [comments.md](comments.md) | Inline comment and KDoc style rules, fluency, and what to keep vs. omit | Writing or reviewing Kotlin comments and KDoc |
| [ci.md](ci.md) | PR checks, release workflow, signing secrets | Editing workflows or cutting a signed release |
