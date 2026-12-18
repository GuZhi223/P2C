# P2C visual assets

P2C uses three separate visual assets on purpose:

| Asset | Resource | Usage |
| --- | --- | --- |
| Product illustration | `res/raw/p2c_cooler.png` | Home page and the in-app control panel |
| Device card icon | `res/raw/p2c_card.png` | ColorOS device-space provider |
| Launcher icon | `res/drawable-nodpi/p2c_launcher.png` and `res/drawable/p2c_icon_*.xml` | Transparent launcher artwork, adaptive layers and monochrome icon |

The product illustration shows the full circular cooler with the top clamp,
side intake slots, honeycomb grille and cyan light ring. The device-space icon
is intentionally flatter and simpler so it remains legible at system-card
size. The launcher icon uses the same circular cooler language without
reusing the product illustration.

The three PNGs were generated for P2C and contain no official branding.
The README screenshots come from the public 0.2.9 build running offline
in an Android emulator. The panel is the in-app preview under Settings.
