# FIZZY OS Design Guide

- Landscape-first layout for car head units. Phones and tablets are supported for testing only.
- Top row: time and date (the clock follows the time zone of your location), Wi-Fi and Bluetooth
  status pills, and Settings. The pills show the network or device name when connected and an
  "off" label when not. The battery percentage is not shown.
- Left sidebar: up to four user-selected app shortcuts. The All apps button stays fixed at the
  bottom.
- Main area: the map fills the center. The right column holds Now Playing, Weather and Prayer
  times (Waktu Solat).
- Two themes: Light Sky (soft blue and white with large bubbles and waves) and Dark Maroon.
- Crystal glass surfaces: translucent panels with a fine edge and a soft glow. All Apps, Settings
  and the other dialogs share the same style.
- Typeface: Inter (Regular and SemiBold).
- Prefer efficient translucent surfaces over expensive continuous blur effects. The background is
  drawn once and is not animated.
- Sizes scale to the screen from a 914 by 411 dp reference. If the Now Playing, Weather or Prayer
  Times card would be clipped, the whole UI shrinks slightly until everything is visible.
