# ScholarAI — DESIGN.md (Paper-First Academic Studio)

Synthesized from **`VoltAgent/awesome-design-md`** (`notion/DESIGN.md` + `claude/DESIGN.md`) and **Freenotes** light paper-first UX principles for calm, long-duration tablet and phone study sessions.

## Visual Theme & Atmosphere
- **Direction:** Light, airy, paper-first academic studio ("the page is the hero, chrome recedes").
- **Mood:** Calm, warm, distraction-free, high-clarity editorial typography for Arabic (RTL) and English (LTR).
- **Primary Reading Mode:** Light Parchment & Crisp White Paper; Dark Mode uses warm literary charcoal (never harsh pure black `#000000`).

## Color Palette & Roles

### Light Mode (Default Paper-First)
| Token Role | Hex | Usage |
|---|---|---|
| `background` | `#FAF9F5` | Warm parchment app canvas |
| `surface` | `#FFFFFF` | Pure paper reading sheets, document cards, PDF surface |
| `surfaceContainerLow` | `#F5F4ED` | Sidebars, library chrome, floating light docks |
| `surfaceContainer` | `#F0EEE6` | Toolbars, chips, composer background |
| `outlineVariant` | `#E6DFD8` | Whisper-thin paper hairline dividers (`0.75–1dp`) |
| `onBackground` / `onSurface` | `#141413` | Deep warm ink text (WCAG AAA) |
| `onSurfaceVariant` | `#5E5D59` | Warm graphite metadata & captions (WCAG AA+) |
| `primary` | `#0055AA` | Deep Signal Blue primary buttons & high-contrast ink (WCAG AAA 7.3:1 with white text) |
| `secondary` / link accent | `#0066C4` | Signal Blue interactive links, active highlights & chips (Notion-inspired, WCAG AA+ 5.4:1 with white text) |
| `primaryContainer` | `#E6F3FE` | Ice Blue active tab/row/citation highlight |
| `onPrimaryContainer` | `#004B8D` | Deep Signal Blue ink on selected surfaces |
| `success` / `warning` / `error` | `#0E6F52` / `#B45309` / `#B42318` | Always paired with icon + text label |

### Dark Mode (Warm Charcoal Companion)
| Token Role | Hex | Usage |
|---|---|---|
| `background` | `#141413` | Warm literary charcoal canvas |
| `surface` | `#1D1C1A` | Elevated dark reading card |
| `surfaceContainerLow` | `#181715` | Sidebars & bottom dock |
| `outlineVariant` | `#33312C` | Subtle warm hairline border |
| `onBackground` / `onSurface` | `#F5F4ED` | Parchment ink text |
| `onSurfaceVariant` | `#B5B2A8` | Muted parchment metadata |
| `primary` | `#60AEFA` | Accessible sky-blue interactive accent |
| `primaryContainer` | `#132C4A` | Subtle selected tint |

## Geometry, Depth & Spacing
- **Grid:** Strict `4/8dp` spacing rhythm (`4, 8, 12, 16, 20, 24, 32dp`).
- **Border Radius:** Sober, document-like rounded rectangles (`8dp` xs, `10dp` sm, `12dp` md, `16dp` lg, `20dp` xl) — reserve pills strictly for status badges.
- **Depth:** Prefer subtle tonal paper contrast + `0.75–1dp` hairline borders over heavy drop shadows.
- **Accessibility:** Every interactive control reserves at least **`48dp × 48dp`** touch target (for fingers and styluses).

## Architecture & Performance Rules (Adopted Without Heavy Dependencies)
1. **PDF & Stylus Caching:** Byte-sized `LruCache` (capped to a safe fraction of heap) with recycled-bitmap guards and explicit coordinate transforms.
2. **Compose Stability:** Stable `key` + `contentType` on lazy lists/grids, `remember`/`derivedStateOf` outside builders, `collectAsStateWithLifecycle()`.
3. **Truthful Processing & Provenance:** Surface exact 8-state document pipeline status, distinct document-vs-general-knowledge provenance badges, and zero mock data.
4. **Zero Schema Churn:** Preserve Room v15 schema and migrations intact.
