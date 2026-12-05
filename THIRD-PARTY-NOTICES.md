# Third-party notices

FIZZY OS is released under the MIT License (see `LICENSE`). It uses the following
third-party fonts, libraries and online services, each under its own terms.
Please check the linked terms for the latest conditions before you redistribute.

## Bundled

| Component | Use | License |
|---|---|---|
| Inter font (Regular, SemiBold) | UI font, `app/src/main/assets/fonts` | SIL Open Font License 1.1. Copyright (c) 2016 The Inter Project Authors. License text: `app/src/main/assets/fonts/Inter-LICENSE.txt` |
| Leaflet 1.9.4 | Map rendering inside the WebView, `app/src/main/assets/leaflet` | BSD 2-Clause. Copyright (c) 2010-2023 Volodymyr Agafonkin and (c) 2010-2011 CloudMade. License text: `app/src/main/assets/leaflet/LICENSE.txt` |

## Online services used at runtime

| Service | Use | Terms |
|---|---|---|
| OpenStreetMap | Map tiles and data | Data under ODbL. Attribution "OpenStreetMap contributors" is shown on the map. Tiles follow the OSM Tile Usage Policy |
| Nominatim | Place search and place names | OSM Nominatim usage policy (about 1 request per second, identify the app) |
| OSRM demo server (`router.project-osrm.org`) | Route preview | Public demo server, intended for light use |
| Open-Meteo | Weather forecast | CC BY 4.0, free for non-commercial use. Attribution is shown in Settings > About |
| JAKIM e-Solat | Prayer times and Hijri date (Malaysia) | Unofficial public API, data belongs to JAKIM. Not covered by a published SLA |
| waktusolat.app | Finds the JAKIM zone from GPS coordinates | Community API. Coordinates are sent to this service |

See `PRIVACY.md` for what is sent to each service.

## Notes for maintainers

- The online services above are free public services with fair-use limits. If the project
  gains many users, consider your own tile provider, geocoder and routing server, or add
  API keys.
- Google Maps, Waze and other navigation apps are launched through standard `geo:` links.
  Their names and trademarks belong to their owners.
