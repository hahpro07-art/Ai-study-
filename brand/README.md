# KNOWRA Brand Assets

## Approved visual direction
A minimal document-and-fountain-pen mark with a white background and a restrained navy, royal-blue and cyan palette.

## Brand colors
- Midnight Navy: #071B49
- Royal Blue: #1267D5
- Electric Cyan: #08B9E8
- White: #FFFFFF

## Android resources
The square pen and folded-page artwork is `app/src/main/res/drawable-nodpi/knowra_mark.webp`.
Compose displays it directly. The Android splash and adaptive icons use
`drawable/knowra_launch_mark.xml` to preserve the aspect ratio within system masks.
API 24–25 use the supplied density-specific PNGs. The earlier SVG and vector
drawables remain for reference only.

On an RTL and an LTR tablet, cold-start in portrait and landscape, including
dark mode. Check that the blue pen points down-left, the folded corner stays
visible, and the background stays white until the workspace appears.
