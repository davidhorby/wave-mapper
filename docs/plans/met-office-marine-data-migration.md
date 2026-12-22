# Met Office Marine Data Migration Guide

> Assessed: 21 December 2026

## Background

`wave-mapper` currently fetches marine buoy observations from the legacy Met Office DataPoint XML endpoints:

- `http://datapoint.metoffice.gov.uk/public/data/val/wxmarineobs/all/xml/sitelist?res=3hourly&key=<metofficekey>`
- `http://datapoint.metoffice.gov.uk/public/data/val/wxmarineobs/all/xml/<siteId>?res=3hourly&key=<metofficekey>`

The **Met Office DataPoint** service (including `wxmarineobs`) was retired and decommissioned on **1 December 2025**, with no direct like-for-like REST API replacement.

---

## Summary Recommendation

- **UKMCAS** ([Met Office Marine Data Service](https://www.metoffice.gov.uk/services/data/met-office-marine-data-service)) — free under OGL v3.0, **but a poor fit** for this project (FTP/SFTP only, daily NetCDF gridded forecast models, no API, manual onboarding).
- **Recommended: Met Office UK Marine Observations on AWS Open Data (ASDI)** — free, no API key or signup, updated hourly, pipe-delimited CSV files over plain HTTPS from the same moored buoy observation network.

---

## Option 1: Met Office Marine Data Service (UKMCAS)

Source: [https://www.metoffice.gov.uk/services/data/met-office-marine-data-service](https://www.metoffice.gov.uk/services/data/met-office-marine-data-service)
FAQs: [https://www.metoffice.gov.uk/services/data/marine-data-service-faqs](https://www.metoffice.gov.uk/services/data/marine-data-service-faqs)

UKMCAS offers free-at-point-of-use access to five gridded model/analysis datasets in **NetCDF** format delivered via **FTP/SFTP**:

| Product | Description | Typical Daily Delivery | Licence |
|---|---|---|---|
| Northwest Shelf Ocean (AMM15 PHY) | 1.5 km ocean physics analysis & 6-day forecast (33 depth levels) | ~09:30 UTC | OGL v3.0 |
| Northwest Shelf Wave (AMM15 WAV) | 1.5 km surface wave analysis & 6-day forecast | ~09:00 UTC | OGL v3.0 |
| Northwest Shelf Ecosystem (AMM7 PHY-BGC) | 7 km ocean physics & ecosystem analysis & 6-day forecast (24 depth levels) | ~08:30 UTC | OGL v3.0 |
| OSTIA | Global 0.05° × 0.05° sea surface temperature & sea-ice analysis | ~06:40 UTC | CC BY 4.0 |
| Global-Ocean (FOAM-ORCA025 PHY) | Global 0.25° × 0.25° ocean analysis & 7-day forecast (43 depth levels) | ~07:30 UTC | OGL v3.0 |

### Why UKMCAS is a poor fit for `wave-mapper`

- **No HTTP/REST API:** Files are pushed once daily to a private FTP/SFTP folder (3-day / 72-hour retention).
- **No single-point/buoy filtering:** Per the FAQs, feeds cannot be customised to individual grid points — you must download the full NetCDF grid.
- **Manual onboarding:** Requires submitting an order form to `enquiries@metoffice.gov.uk` and waiting up to **15 working days** for FTP credentials.
- **Data model mismatch:** `wave-mapper` currently models point-based buoy observations (`id`, `name`, `lat`, `lon`, and `WaveDataReading(date, waveHeight, windSpeed, windDirection)`).

> **Note:** If gridded forecast wave data is ever wanted in the future, the Met Office also mirrors **NWS Wave** on AWS ASDI via [Third Party Data Channels](https://www.metoffice.gov.uk/services/data/external-data-channels), avoiding the FTP onboarding process.

---

## Option 2 (Recommended): Met Office UK Marine Observations on AWS Open Data

Sources:
- [AWS Registry of Open Data — Met Office UK Marine Observations](https://registry.opendata.aws/met-office-uk-marine-observations)
- [Met Office Third Party Data Channels](https://www.metoffice.gov.uk/services/data/external-data-channels)
- [Browse S3 Bucket](https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/index.html)

### Key Details

| Property | Value |
|---|---|
| **S3 Bucket** | `s3://met-office-marine-observations-data` |
| **Region** | `eu-west-2` (London) |
| **HTTPS Base URL** | `https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/` |
| **Authentication** | None required (public read; `--no-sign-request` with AWS CLI) |
| **API Key** | None — removes the need for `MET_OFFICE_API_KEY` / Secret Manager (`MetOfficeApiKey`) |
| **Coverage** | ~69 locations (moored buoys, light vessels, ships with automatic weather stations), 32 parameters |
| **Format** | Pipe-delimited (`|`) CSV, one file per station per hour |
| **Update Frequency** | Hourly at `:15` past the hour (e.g. `12:15` publishes `11:00–12:00` observations) |
| **Retention** | Rolling 7 days (168 hours) |
| **SNS Notifications** | `arn:aws:sns:eu-west-2:633885181284:met-office-marine-observations-data-object_created` |
| **Licence** | British Crown copyright, **CC BY-SA 4.0** (attribution required) |
| **Support Contact** | `servicedesk@metoffice.gov.uk` (Mon–Fri, 09:00–17:00 UTC) |

### Example Access

List hourly folders using S3 `ListObjectsV2` over plain HTTPS (no SDK or auth required):

```bash
curl -sSL "https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/?list-type=2&delimiter=/&prefix=20261221&max-keys=5"
```

Or with the AWS CLI:

```bash
aws s3 ls --no-sign-request s3://met-office-marine-observations-data/
```

Folder naming pattern (UTC):

```text
<publishTimestamp>_<windowStart>_<windowEnd>/
e.g. 202612210915_202612210800_202612210859/
```

In a verified sample hour (`202612130015_202612122300_202612122359/`), there were **56 station files**, of which **10 were moored buoys** (`*_buoy_*.csv`), including:

- `brittany_buoy_<uuid>.csv`
- `channel_test_buoy_<uuid>.csv`
- `e1_buoy_<uuid>.csv`
- `k1_buoy_<uuid>.csv`, `k2_buoy_<uuid>.csv`, `k4_buoy_<uuid>.csv`, `k5_buoy_<uuid>.csv`, `k7_buoy_<uuid>.csv`
- `l4_buoy_<uuid>.csv`
- `pap_buoy_<uuid>.csv`

---

## Mapping New CSV Columns to `wave-mapper`

Verified from a live `e1_buoy_1e43b34b-0973-4371-9048-a46d256ab267.csv` sample (pipe-delimited `|`):

| Existing `wave-mapper` field | Legacy DataPoint XML | New AWS CSV Column / Detail | Notes |
|---|---|---|---|
| `id` | `Site.id` / `Location.i` (numeric) | UUID embedded in filename | e.g. `1e43b34b-0973-4371-9048-a46d256ab267` |
| `name` | `name` | `name` | e.g. `E1 Buoy` |
| `geoLocation.lat` | `latitude` / `lat` | `latitude` | e.g. `50.04` |
| `geoLocation.lon` | `longitude` / `lon` | `longitude` | e.g. `-4.37` |
| `waveDataReadings[].date` | `Period.value` (`yyyy-MM-ddZ`) | `timestep` | ISO-8601 UTC timestamp, e.g. `2026-12-12T23:00:00Z` |
| `waveDataReadings[].waveHeight` | `Rep.Wh` | `significant_wave_height_h_third` or `significant_wave_height_hm_0` | Also available: `wave_height_maximum`, swell/windsea heights, wave periods/directions, spectral data |
| `waveDataReadings[].windSpeed` | `Rep.S` (`× 1.85` → km/h) | `wind_speed_marine` | **Verify exact unit** in the Met Office parameter documentation linked from [Third Party Data Channels](https://www.metoffice.gov.uk/services/data/external-data-channels) before converting |
| `waveDataReadings[].windDirection` | `Rep.D` (compass string) | `wind_direction_marine` | Numeric **degrees** (e.g. `257.4`) rather than compass strings |

Additional notes:
- **QC columns:** Most parameters include a paired `*_qc` JSON column (e.g. `{"good": []}`).
- **Station filtering:** Ships and light vessels appear alongside buoys in each hourly folder and may not include wave measurements. Filter to `*_buoy_*.csv` or rows with non-empty wave height values.
- **No `siteList` endpoint:** Build the active station list from the `ListObjectsV2` response for the latest hourly prefix.

---

## Codebase Files Affected

During review of this repository, the legacy DataPoint integration was found in:

- [`wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt`](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt) — defines `siteListUrl`, `MET_OFFICE_URL`, and `metOfficeApiKey`
- [`wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MetOfficeClient.kt`](../wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MetOfficeClient.kt) — XML fetching and parsing
- [`wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MetOfficePort.kt`](../wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MetOfficePort.kt) — **duplicate** XML fetching and parsing logic (good opportunity to consolidate behind a single client during migration)
- [`wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/WaveDataHelpers.kt`](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/WaveDataHelpers.kt) — `getSiteLocations()` and `getLocation()` XML `JsonNode` parsers
- [`wave-app/src/main/kotlin/com/dhorby/wavemapper/model/WaveDataReading.kt`](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/model/WaveDataReading.kt) — target data class (`date`, `waveHeight`, `windSpeed`, `windDirection`)
- [`wave-app/run-in-docker.sh`](../../wave-app/run-in-docker.sh), [`README.md`](../../README.md), [`wave-app/README.md`](../../wave-app/README.md), [`ARCHITECTURE.md`](../../ARCHITECTURE.md) — references to `MetOfficeApiKey` / legacy URLs
