# Yatri data

Places and food data for the Yatri travel app. This repository holds **data only**: no app code,
keys or personal information. A scheduled job in the (private) app repository rebuilds the data
every week and replaces the files here; the app checks this repository once a week and adds what's new.

## Files

| File | What it is |
| --- | --- |
| `pack.json.gz` | All places (temples, cities, nature, forts, beaches, museums, palaces...) and dishes, gzipped JSON |
| `manifest.json` | `generatedAt`, `size` and `sha256` of the pack, plus place and dish counts |

The app reads `manifest.json` first and downloads the pack only when `generatedAt` is newer than
what it has. It imports the pack only if the size and SHA-256 match, so a failed or partial update
never replaces good data. If this repository is unreachable, the app keeps its last good data.

The job refuses to publish a pack that looks incomplete, so this repository always holds the
last good pack. Only the latest pack is kept (one commit), so the repository stays small.

## Sources and licences

- Places, dishes and sweets: [Wikidata](https://www.wikidata.org/) (CC0).
- Descriptions: Wikipedia and Wikivoyage (CC BY-SA 4.0); each place names its source in `attribution`.
- Photos: Wikimedia Commons; each photo's author and licence are in `attribution`.
- Best months: NASA POWER climatology.
- Packaged sweets: [Open Food Facts](https://world.openfoodfacts.org/) (ODbL).
