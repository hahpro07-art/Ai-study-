# KNOWRA Brand Assets

## Approved visual direction
A minimal document-and-fountain-pen mark with a white background and a restrained navy, royal-blue and cyan palette.

## Brand colors
- Midnight Navy: #071B49
- Royal Blue: #1267D5
- Electric Cyan: #08B9E8
- White: #FFFFFF

## Android resources
- Adaptive icon: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- Round adaptive icon: `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- Legacy vector launcher fallback: `app/src/main/res/mipmap-anydpi/ic_launcher.xml`
- Foreground vector: `app/src/main/res/drawable/ic_launcher_foreground.xml`
- Monochrome themed icon: `app/src/main/res/drawable/ic_launcher_monochrome.xml`
- Master vector mark: `app/src/main/res/drawable/knowra_logo_master.xml`

The existing manifest references to `@mipmap/ic_launcher` and `@mipmap/ic_launcher_round` are preserved. The launcher vector is scaled into the adaptive icon safe zone. Density-specific PNGs remain in the repository as fallback resources.

## Source
The editable vector master is available at `brand/knowra-master.svg`.
