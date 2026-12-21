# Yatri data

Places and food data for the Yatri travel app. This repository holds the data and the open-source robot that builds it: no app code,
keys or personal information. A scheduled job here rebuilds the data every week and commits it to
`data/`; the app checks this repository once a week and adds what's new.

## What's here

| Path | What it is |
| --- | --- |
| `data/pack.json.gz` | All places (temples, cities, nature, forts, beaches, museums, palaces...) and dishes, gzipped JSON |
| `data/manifest.json` | `generatedAt`, `size` and `sha256` of the pack, plus place and dish counts |
| `robot/`, `core/pack/` | The data robot that builds the pack from open sources, and the pack format |
| `.github/workflows/weekly-data.yml` | Runs the robot every Sunday 03:00 IST and commits the new pack to `data/` |

The weekly job uses this repository's own `GITHUB_TOKEN`, so no personal token is needed and nothing expires.

The app reads `manifest.json` first and downloads the pack only when `generatedAt` is newer than
what it has. It imports the pack only if the size and SHA-256 match, so a failed or partial update
never replaces good data. If this repository is unreachable, the app keeps its last good data.

The job refuses to publish a pack that looks incomplete, so `data/` always holds the last good pack.

## Sources and licences

- Places, dishes and sweets: [Wikidata](https://www.wikidata.org/) (CC0).
- Descriptions: Wikipedia and Wikivoyage (CC BY-SA 4.0); each place names its source in `attribution`.
- Photos: Wikimedia Commons, and Unsplash for a few places; each photo's author and licence are in `attribution`.
- States and provinces: worked out from each place's position using Natural Earth's admin-1 borders (public domain).
- Best months: NASA POWER climatology.
- Packaged sweets: [Open Food Facts](https://world.openfoodfacts.org/) (ODbL).
