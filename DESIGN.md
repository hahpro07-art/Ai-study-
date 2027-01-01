# KNOWRA — Design system

The theme and shared UI components define the visual language across Android phones, tablets, Arabic and English. Existing document colors and annotation data are preserved.

## Six design principles

| Principle | Implementation |
|---|---|
| Solid colors | One navy and electric-blue brand palette, neutral surfaces, semantic status colors and solid UI accents. No decorative gradients on interface chrome. Document artwork, pen illustrations, color pickers and educational visualizations retain their own rendering. |
| 8-point grid | Use 8, 16, 24, 32, 40 and 48 dp for layout. A 4 dp half-step is reserved for compact inline controls. Dividers, radius, touch and drawing measurements use their own tokens. |
| Typographic hierarchy | Display 32–40 sp; headings 18–28 sp; titles 14–18 sp; body 12–16 sp; labels 11–14 sp. Use the shared typography styles, with 4/8 dp line-height rhythm and natural system text scaling. |
| Surface hierarchy | Canvas, supporting pane, content, toolbar and overlay are distinct Material color roles. Use one subdued outline and controlled elevation for menus and floating tools. |
| Negative space | Use 24 dp for separating sections, 16 dp for component interiors and 8 dp for related controls. The dock remains compact. Reading content occupies available space. |
| Component consistency | Shared shapes, text styles, menus, alerts, sliders, cards, dock panels, icon sizing and selected states. Touch targets are 48 dp for ordinary controls with a compact 40 dp dock option. |

## Color roles

The canonical palette lives in `ui/theme/Color.kt` and is mapped to Material colors in `Theme.kt`. Use `ScholarSurfaces` and `MaterialTheme.colorScheme` for UI chrome.

| Role | Light | Dark |
|---|---|---|
| Canvas | #F7F9FC | #0B1730 |
| Content | #FFFFFF | #101F3D |
| Supporting | #F1F5FA | #0E1B34 |
| Toolbar | #EBEEF5 | #15284A |
| Overlay | #E2E8F2 | #1B3259 |
| Primary ink | #14233D | #F1F5FA |
| Secondary ink | #56657D | #B4C2D6 |
| Primary action | #0B1730 | #65D5F5 |
| Interactive accent | #1A6FC4 | #4FA8F5 |
| Outline variant | #E5EAF2 | #223759 |

Use semantic green, amber, red and blue for meaningful statuses. Retain a text label or icon alongside color. Radius tokens are 8, 12, 16 and 24 dp. Default elevation levels are 0, 1, 2 and 8 dp. Avoid redundant cards, use whitespace and separators, and keep document artwork independent of app theme.

Verify light/dark mode, Arabic/English, larger system fonts and both tablet and phone widths on a real device. Reader overlays share the dock-anchor position provider and common panel components.

## Android study workspace

TutorQuestion presents the stored question with an expandable selection. BilingualEducationalText groups tutor references by document and page while reader views retain inline controls. Structured answers keep resolved links and informational badges separate inside the sources disclosure.

KnowledgeBasePane owns the scope selector. InteractiveKnowledgeMapSection shows search and topics first, with file tools for indexing, saved explanations and summary. Initial indexing and progress stay visible. On a tablet in both directions, verify file switching, search, expand a topic, follow a page, resume a saved explanation, and check settings dialogs with enlarged text.

### Individual study PDFs

The tutor action exports one complete saved TUTOR response. The reader action uses the selected explanation version and the existing section parser, independent of scroll position. StudyExportModel holds the selection during the Android save dialog. StudyTextPdf draws selectable text with Android paragraph direction, page numbers and a final references section. Tables use stacked labels. Equations remain text and interactive controls and images are omitted.

Device checks on a tablet in Arabic and English should include cancelling the picker, rotating during selection, opening a saved long bilingual PDF and checking the last paragraph, and saving two different replies plus an older topic version into separate files.
