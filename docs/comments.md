# Code comments & KDoc

How to write comments in Metadator so both humans and coding agents can scan the code quickly
without fighting cryptic notes or redundant noise.

## Core rule: explain *why*, never *what*

If reading the next line of Kotlin already tells you what the code does, **do not write a
comment**. Reserve comments for constraints the code alone cannot express:

- Android API or OEM quirks (MediaStore disc-number packing, Android 10 write refusals, ICU regex
  escaping).
- Library limitations or workarounds (TagLib `setProperties` deleting omitted keys, ID3v2 `LYRICS:`
  USLT description, Haze overlay flicker, `androidx.navigationevent >= 1.2.0`).
- Performance, memory, or Compose-phase invariants (draw-phase reads, `conflate()` preventing heap
  growth, `clipMorphing` vs `Modifier.clip`).
- Intentional omissions or non-obvious ordering (why `TagCompletedAudioLibrary` must sit below
  `ScopedAudioLibrary`, why `onPlaybackResumption` is unimplemented).

## Writing style

- **Write fluent, plain English.** Use complete sentences with clear subjects and verbs so a reader
  understands the comment on the first pass—avoid telegraphic fragments.
- **Avoid mid-sentence colons (`:`).** Instead of splicing clauses with `:`, connect them with
  natural conjunctions (`because`, `so`, `since`, `when`) or use two short sentences. Keep colons
  only for literal syntax/identifiers/URLs (`"LYRICS:"`, `` `:feature:editor` ``, `https://…`) or
  introducing a bulleted/numbered list.
- **Keep comments short and present-tense.** Describe how the code works *now*, not when it was
  written—avoid version-history labels (`// New in 2.0`, `// Added in 2.2.2`) unless explaining an
  active compatibility constraint (such as legacy 1.x DataStore key names that must not be renamed).
- **Point to `docs/` instead of repeating essays.** When a subsystem has a dedicated guide
  (`docs/saving-tags.md`, `docs/blur.md`, `docs/motion.md`, `docs/analytics.md`), keep the code
  comment brief and link to the doc.

## Choosing the right form

| Kind | Use when | Avoid when |
|---|---|---|
| **Inline `//`** | Explaining a non-obvious local invariant, workaround, or subtle branch right above the code (1–2 lines). | Narrating obvious `if`/loop/return logic or restating variable names. |
| **KDoc `/** ... */`** | Documenting public APIs (`*:api`, `:core:designsystem`, `:core:ui`, `:core:navigation`, `:core:domain`, `:core:model`), non-obvious contracts, or `@param` constraints not evident from the type/name. | Self-explanatory `private`/`internal` helpers, constants, or properties that just echo the identifier name. |
| **Block `/* ... */`** | Rare file-level overviews explaining how several tightly coupled declarations collaborate. | Multi-paragraph essays that belong in `docs/` (prefer a short KDoc or 1–2 line `//` note). |
| **No comment** | The signature, types, and code are already clear. | — |

## Examples

| Avoid | Prefer |
|---|---|
| `// Only a save made now counts: reopening the app with three saves behind it is not a moment.` | `// Only count saves completed during this session so reopening the app at a milestone does not trigger a prompt.` |
| `// The results list is keyed by provider and id: a repeated one would crash it.` | `// Deduplicate by provider and ID because lazy lists key results by that pair and duplicate keys crash.` |
| `// Lyrics found without their text on disk cannot be written: asked again.` | `// Re-search songs whose journal entry lacks stored lyrics text on disk.` |
| `// A plain flag, not state: it only changes in a composition that is already running.` | `// Plain flag rather than Compose state because it only mutates during an active composition.` |
| `// If one string ends first, sort the shorter string earlier.` *(right above `(a.length - i) - (b.length - j)`)* | *(delete — the code already says this)* |
| `/** Denied for good: the system will not ask again. */` | `/** Permanently denied; the system will not show the prompt again. */` |

## Protected comments

- **License headers:** Spotless manages the copyright header (`spotless/copyright.txt`) on every
  `.kt` file—never edit or remove it manually; run `./gradlew spotlessApply` to format comments and
  headers.
- **`strings.xml` section comments:** Every locale keeps strings under identical section comments
  (see [`AGENTS.md`](../AGENTS.md)). Never delete or reorder them.
