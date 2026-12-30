# Third-party material

The PolyForm Noncommercial licence in `LICENSE` covers this project's own code and artwork. The following keeps its own terms.

## Fonts

Audiowide, Chakra Petch, Iceberg, Megrim, Michroma, Nova Square, Orbitron, Oxanium, Rajdhani, Share Tech Mono, Turret Road and Zen Dots: SIL Open Font License. Syncopate: Apache License 2.0. The licence texts are in `android/app/src/main/assets/font_licenses`.

`lcd_chrono_face.ttf` is built from the Share Tech Mono file by `scratch/lcd_fonts/make_fonts.py` and stays under the SIL Open Font License. The other `lcd_*` fonts and the `retro_mall_*` fonts are drawn by this project's own scripts.

## Libraries

- AndroidX, CameraX and Material Components: Apache License 2.0.
- ML Kit barcode scanning: [Google's ML Kit terms](https://developers.google.com/ml-kit/terms). It is not open source.
- MapLibre GL JS 4.7.1, not included: the app downloads it from unpkg shortly after it first starts. [BSD 3-Clause](https://github.com/maplibre/maplibre-gl-js/blob/v4.7.1/LICENSE.txt).
- Gradle wrapper, used only to build: Apache License 2.0.

## Online services

| Service | Used for | Terms |
| --- | --- | --- |
| Open-Meteo | Weather | [Free API for non-commercial use, data CC BY 4.0](https://open-meteo.com/en/terms) |
| ip-api | Approximate position | [Free for non-commercial use](https://ip-api.com/docs/legal) |
| OpenFreeMap | Map tiles and styles | [Terms](https://openfreemap.org/tos/). OpenFreeMap © OpenMapTiles, data from OpenStreetMap |
| unpkg | Download of MapLibre GL JS | [unpkg](https://unpkg.com/) |
| Photon | Place search | [Fair use](https://photon.komoot.io/) |
| OSRM | Routes, from the project's demo server | [OSRM policy](https://github.com/Project-OSRM/osrm-backend/wiki/Api-usage-policy), [FOSSGIS terms](https://www.fossgis.de/arbeitsgruppen/osm-server/nutzungsbedingungen/) |
| The phone's own geocoder, usually Google's | Name of the place in the weather | Those of the phone's provider |
| AdGuard DNS | Recognising ad sites | [AdGuard DNS](https://adguard-dns.io/) |
| DuckDuckGo | Search suggestions, off by default | [DuckDuckGo](https://duckduckgo.com/) |

Map data, place search and routes: © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL. Product names belong to their owners; this project is not affiliated with them.
