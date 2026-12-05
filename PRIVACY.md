# Privacy

FIZZY OS has no accounts, no ads, no analytics and no crash reporting. It does not send data
to any server run by the author. It does talk to a few public services so that the map, weather
and prayer times can work. This page lists exactly what is sent.

## What leaves your device

| Service | Sent | Used for |
|---|---|---|
| Open-Meteo (`api.open-meteo.com`) | Your coordinates | Weather and the next two hours |
| OpenStreetMap Nominatim (`nominatim.openstreetmap.org`) | Your coordinates, and the text you type when searching for a place | Place name under Weather, and place search |
| OSRM demo server (`router.project-osrm.org`) | Start and destination coordinates | Route preview |
| OpenStreetMap tile servers | Which map tiles you view, and your IP address | Drawing the map |
| waktusolat.app (`api.waktusolat.app`) | Your coordinates | Finding your JAKIM prayer zone (Malaysia) |
| JAKIM e-Solat (`www.e-solat.gov.my`) | Your JAKIM zone code | Prayer times and the Hijri date |

Every request also reveals your IP address to that service, as any internet request does. The
app identifies itself as `FizzyLauncher`.

## What stays on your device

- Settings: theme, sidebar shortcuts, default navigation app, detected time zone.
- A cache of the latest prayer times and the location used to find your zone.
- The navigation icon and album art taken from notifications.

Android backup is turned off for the app, so this data is not copied to cloud backups.

## Notification access

If you allow notification access, FIZZY OS reads Google Maps navigation notifications (title,
text and icon) to show the turn-by-turn card, and reads album art from media notifications. This
is processed on the device and is not transmitted anywhere. You can turn it off at any time in
Android settings.

## Your choices

- Deny or revoke Location and the map, weather and prayer times stop updating.
- Deny or revoke notification access and the turn-by-turn card and album art stop.
- Uninstall the app to remove everything it stored.

Questions or concerns? Open an issue in this repository.
