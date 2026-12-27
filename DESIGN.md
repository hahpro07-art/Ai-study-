# KNOWRA — DESIGN.md (Midnight Navy × Calm Sky Blue Academic Studio)

Unified visual language for **KNOWRA** across Android phones, large tablets, Arabic (RTL), and English (LTR) — preserving all existing backend logic, Room v15 schema, and AI/PDF/Smartboard capabilities.

## Visual Theme & Atmosphere
- **Identity:** Midnight Navy (`#0F2547` / `#091221`) anchored by restrained **Calm Sky Blue** (`#0066C4` / `#67B7FA`) accents.
- **Mood:** Modern, academic, calm, intelligent, uncluttered — hierarchy comes from typography, whitespace, and hairline dividers rather than nested cards or loud gradients.
- **Dual Mode Harmony:** Crisp alabaster & white reading sheets in Light Mode; deep Midnight Navy with layered Navy-Slate surfaces in Dark Mode.

## Color Palette & Roles

### Light Mode (Default)
| Token Role | Hex | Usage |
|---|---|---|
| `background` | `#FAF9F5` | Calm alabaster canvas |
| `surface` | `#FFFFFF` | Pure white reading sheets, PDF canvas, grouped sections |
| `surfaceContainerLow` | `#F3F6FA` | Navigation rail, supporting panes, subtle fills |
| `surfaceContainer` | `#EBF0F6` | Toolbars, chips, composer background |
| `outlineVariant` | `#DCE3ED` | Crisp cool-slate hairline dividers (`0.75dp`) |
| `onBackground` / `onSurface` | `#0D1726` | Deep navy-charcoal primary ink (WCAG AAA) |
| `onSurfaceVariant` | `#475569` | Cool slate secondary text (WCAG AA+) |
| `primary` | `#0F2547` | Midnight Navy primary buttons & authoritative ink (WCAG AAA 14.8:1 with white) |
| `secondary` / accent | `#0066C4` | Calm Sky Blue interactive accents & links (WCAG AA+ 5.4:1 with white) |
| `primaryContainer` | `#E7EFFA` | Soft Navy-Sky active indicator tint |
| `secondaryContainer` | `#E6F1FC` | Whisper-soft Sky Blue highlight container |
| `success` / `warning` / `error` | `#0D6E52` / `#B45309` / `#B42318` | Always paired with icon + text label |

### Dark Mode (Midnight Navy)
| Token Role | Hex | Usage |
|---|---|---|
| `background` | `#091221` | Deep Midnight Navy canvas |
| `surface` | `#101C30` | Primary elevated Navy-Slate surface |
| `surfaceContainerLow` | `#0C1728` | Sidebars, navigation rail & dock |
| `surfaceContainer` | `#16253D` | Elevated toolbars & sheets |
| `outlineVariant` | `#223550` | Subtle navy hairline border |
| `onBackground` / `onSurface` | `#F1F5F9` | Crisp slate-white ink (WCAG AAA) |
| `onSurfaceVariant` | `#B4C2D6` | Calm blue-slate metadata |
| `primary` | `#7CC4FA` | Calm Sky Blue accessible primary |
| `primaryContainer` | `#142A4A` | Soft Navy-Sky active pill |

## Geometry, Depth & Layout Rules
- **Spacing Grid:** Strict `4/8dp` rhythm (`4, 8, 12, 16, 20, 24, 32dp`).
- **Corner Radius:** Disciplined academic geometry (`8dp` xs, `10dp` sm, `12dp` md, `16dp` lg, `20dp` xl) — pills reserved strictly for status dots/badges.
- **Anti-Card-Soup Rule:** Prefer grouped rows separated by `0.75dp` hairline dividers over stacking bordered cards inside cards.
- **Accessibility:** Every interactive element maintains at least **`48dp × 48dp`** touch target, RTL-safe `Icons.AutoMirrored` icons, and clear content descriptions.
- **Performance:** Byte-sized `LruCache`, stable `key`/`contentType` in lazy containers, `collectAsStateWithLifecycle()`.
- **Backend Preservation:** Room v15 schema and migrations, Firebase, Gemini, WorkManager, PDFBox, Drive/OneDrive, Smartboard drawing engine, and SM-2 logic remain completely intact.

## Android study workspace

TutorQuestion presents the stored question with an expandable selection. BilingualEducationalText groups tutor references by document and page while reader views retain inline controls. Structured answers keep resolved links and informational badges separate inside the sources disclosure.

KnowledgeBasePane owns the scope selector. InteractiveKnowledgeMapSection shows search and topics first, with file tools for indexing, saved explanations and summary. Initial indexing and progress stay visible. On a tablet in both directions, verify file switching, search, expand a topic, follow a page, resume a saved explanation, and check settings dialogs with enlarged text.

### Individual study PDFs

The tutor action exports one complete saved TUTOR response. The reader action uses the selected explanation version and the existing section parser, independent of scroll position. StudyExportModel holds the selection during the Android save dialog. StudyTextPdf draws selectable text with Android paragraph direction, page numbers and a final references section. Tables use stacked labels. Equations remain text and interactive controls and images are omitted.

Device checks on a tablet in Arabic and English should include cancelling the picker, rotating during selection, opening a saved long bilingual PDF and checking the last paragraph, and saving two different replies plus an older topic version into separate files.
