# Migration Plan: Met Office UK Marine Observations (AWS Open Data)

> Status: Implemented (verify live wind_speed_marine units & deploy before deleting GCP secret)  
> Date: 21 December 2026  
> Reference: [met-office-marine-data-migration.md](./met-office-marine-data-migration.md) (Option 2)

## 1. Goal

Replace all legacy, decommissioned Met Office DataPoint XML calls (`datapoint.metoffice.gov.uk/public/data/val/wxmarineobs/...`) with **Met Office UK Marine Observations on AWS Open Data** (`https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/`), while:

- Consolidating duplicated Met Office fetching logic into **one** testable HTTP client.
- Requiring **no new Gradle dependencies** (reuse existing `http4k-client-apache` and `jackson-dataformat-xml`).
- Requiring **no API key or AWS SDK/credentials**.
- Removing `MET_OFFICE_API_KEY` / `MetOfficeApiKey` Secret Manager coupling from the codebase.

---

## 2. Current State (Key Findings)

In the current checkout (`settings.gradle.kts` includes only `wave-app`), Met Office XML fetching is duplicated in **three** places:

1. **`wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MetOfficeClient.kt`**  
   Called by `WaveAdapter.getWaveData()`.
2. **`wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MetOfficePort.kt`**  
   Inherited by `StorageAdapter`, called by `StorageAdapter.getLocationData()` → `WaveAdapter.getWavePage()` (`GET /`).
3. **`wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/WaveServiceFunctions.kt`**  
   Passed into `WaveDataAdapter` (`GET /data`).

All three read `Constants.siteListUrl`, `Constants.MET_OFFICE_URL`, and `Constants.metOfficeApiKey`, and parse XML using `JsonNode.getSiteLocations()` / `JsonNode.getLocation()` in `WaveDataHelpers.kt`.

---

## 3. Target Architecture

Introduce a single client backed by an injected `HttpHandler` (matching the existing pattern in `GoogleMapsClientApi` / `FakeGoogleMapsHandler`):

```text
HttpRoutes (creates one shared MetOfficeMarineClient with ApacheClient)
 ├── GET /      → WaveAdapter.getWavePage() → StorageAdapter.getLocationData() → marineObservationsPort.getWaveLocations()
 ├── GET /data  → waveData(waveDataAdapter)                                     → marineObservationsPort.getWaveLocations()
 └── WaveAdapter.getWaveData()                                                  → marineObservationsPort.getWaveLocations()
```

### Design choices

- **Port interface** (`MarineObservationsPort`, or reuse/slim `WaveDataPort`): exposes `fun getWaveLocations(): List<WaveLocation>`.
- **Single client** (`MetOfficeMarineClient(private val http: HttpHandler, private val baseUrl: String = Constants.MET_OFFICE_S3_BASE_URL)`):
  - Performs standard S3 `ListObjectsV2` XML requests over HTTPS.
  - Parses S3 listing XML with the existing `XmlMapper` (`jackson-dataformat-xml`).
  - Downloads pipe-delimited (`|`) CSV files for buoy stations and maps them to `WaveLocation`.
- **In-memory cache keyed by latest hourly prefix (confirmed):** Because ~55 station CSVs are fetched per refresh and the bucket updates **hourly** (at `:15` past the hour), hold an in-memory cache that re-checks the latest S3 prefix after a ~15-minute TTL, fetches all station CSVs **concurrently** when the prefix advances, and retains the last good result if S3 returns an error.
- **No `MetOfficePort` inheritance:** Change `StorageAdapter` to take `MarineObservationsPort` via constructor composition instead of extending `abstract class MetOfficePort()`.

---

## 4. Data Fetching & Parsing Details

### 4.1 Discovering the latest hourly folder

1. `GET {baseUrl}?list-type=2&delimiter=/&max-keys=1000`
   - Rolling 7-day window holds ~168 prefixes, so this fits in a single request under normal conditions.
   - Follow `NextContinuationToken` if `IsTruncated == true`.
2. Select the lexicographically largest `<CommonPrefixes><Prefix>` value (format: `<publishTimestamp>_<windowStart>_<windowEnd>/`, e.g. `202612210915_202612210800_202612210859/`).
   - This avoids midnight edge cases between `00:00` and `00:15 UTC` and handles delayed publishes gracefully.

### 4.2 Listing and fetching station CSV files

1. `GET {baseUrl}?list-type=2&prefix={latestPrefix}&max-keys=1000` (paginate if truncated).
2. Extract `<Contents><Key>` entries ending in `.csv`.
3. Fetch **all** station CSVs (~55 files) concurrently on prefix refresh, parse them, and **drop stations where both wave height columns are blank**.
   - *Verified live check (`202612211015_202612210900_202612210959/`):* 8 of 10 `*_buoy_*.csv` files reported wave height (`L4 Buoy` and `PAP Buoy` were blank); 0 of 45 non-buoy files reported wave height. Scanning all files keeps the app ready if light vessels or other stations begin reporting wave data later.

### 4.3 Parsing each pipe-delimited CSV

- Header-based column lookup (map header name → column index) so reordering or newly added columns in the Met Office feed won't break parsing.
- Watch for empty values (many columns are blank for a given station/hour) and `*_qc` JSON columns (containing `{}` / `[]`, avoid splitting inside quotes if present).
- **QC policy (confirmed):** Accept both **`Good`** and **`Suspect`** records (per the official Met Office PDF documentation, `'Suspect'` values are routinely used operationally in real time, and `'Erroneous'` values are already excluded from the dataset).
- **History scope (confirmed):** Latest published hour only (1 reading per station in `waveDataReadings`).
- Extract a **stable station `id`** by stripping the trailing `_<uuid>.csv` from the filename (e.g. `e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv` → `e1_buoy`). *(Verified across consecutive hourly prefixes: the UUID changes every hour, so it is an export/object ID rather than a stable station ID.)*
- Field mapping:

| `WaveLocation` / `WaveDataReading` | CSV Column | Parsing Notes |
|---|---|---|
| `id` | Filename stem (UUID stripped) | Strip trailing `_[0-9a-f]{8}-...\.csv$` (e.g. `e1_buoy`) — UUID changes hourly |
| `name` | `name` | e.g. `E1 Buoy` |
| `geoLocation.lat` | `latitude` | `toDoubleOrNull() ?: return null` |
| `geoLocation.lon` | `longitude` | `toDoubleOrNull() ?: return null` |
| `date` | `timestep` | `Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDate()` |
| `waveHeight` | `significant_wave_height_hm_0` (fallback `significant_wave_height_h_third`) | Drop station if both are blank/non-numeric |
| `windSpeed` | `wind_speed_marine` | Convert as **m/s → km/h** (`× 3.6`, rounded to `Int`). *(The official PDF omits units; live values e.g. K2 Buoy `14.63` with `4.8m` waves match m/s. Double-check against the Met Office Coast & Sea page before merge.)* |
| `windDirection` | `wind_direction_marine` | Numeric degrees (`0–360`) → **16-point compass string** (e.g. `257.4` → `"WSW"`) |

- **Error handling:** Log and skip individual station CSV failures (matching the current per-site `try/catch` behavior) while returning the remaining valid stations. Replace `println(...)` with SLF4J logger calls.
- **Map output formatting:** `DataTransformFunctions.kt` renders `"${location.name}  ${waveHeight}m ${windSpeed}km $windDirection"`. Converting wind direction degrees to compass labels and keeping `km/h` preserves the existing format and `WaveDataAdapterTest` expectations without UI changes.

---

## 5. Finalized Decisions

All design decisions were resolved on 21 December 2026:

| Decision | Choice |
|---|---|
| **Station scope** | Fetch all ~55 station CSVs; keep stations with non-empty wave height (currently ~8 buoys) |
| **Observation history** | Latest published hour only (1 reading per station) |
| **Caching & concurrency** | In-memory cache keyed by latest hourly S3 prefix (~15 min TTL), concurrent CSV fetches on refresh, retain last good result on error |
| **QC filtering** | Accept both `Good` and `Suspect` (`Erroneous` already excluded by Met Office) |
| **Wave height column** | `significant_wave_height_hm_0`, falling back to `significant_wave_height_h_third` |
| **Wind direction display** | 16-point compass strings (e.g. `257.4` → `"WSW"`) |
| **Wind speed units** | Keep `km/h`; convert `wind_speed_marine` as m/s (`× 3.6`) — verify against Met Office Coast & Sea page before merge |
| **Legacy cleanup** | Full cleanup in the same change (remove legacy DataPoint classes/URLs/`MET_OFFICE_API_KEY` env refs); keep the GCP Secret Manager secret untouched until after deploy |
| **Attribution** | Add CC BY-SA 4.0 attribution ("Contains British Crown copyright data, the Met Office, licensed under CC BY-SA 4.0") in the UI footer and README |

---

## 6. Implementation Steps

### Phase 1 — Add the new client and parser (no breaking changes yet)

1. Add `MET_OFFICE_S3_BASE_URL = "https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/"` to `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt`.
2. Create `MarineObservationsPort` under `wave-app/src/main/kotlin/com/dhorby/wavemapper/port/`.
3. Create `MarineObservationCsvParser.kt` (pure Kotlin, zero I/O) under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/`:
   - `parseHourlyPrefixes(xml: String): List<String>` (plus `nextContinuationToken` helper)
   - `parseStationKeys(xml: String): List<String>`
   - `parseBuoyCsv(key: String, csv: String): WaveLocation?` (returns `null` when both wave height columns are blank)
   - `degreesToCompass(degrees: Double): String`
   - `extractStationId(key: String): String`
4. Create `MetOfficeMarineClient.kt` under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/` implementing `MarineObservationsPort` using injected `HttpHandler`, `baseUrl`, concurrent CSV fetching (bounded executor/thread pool), and an in-memory cache keyed by latest hourly prefix (~15-minute TTL, retaining last good result on error).

### Phase 2 — Offline unit & contract tests

1. Add test fixtures under `wave-app/src/test/resources/wavedata/`:
   - `s3-prefixes.xml` (sample `ListObjectsV2` prefix listing, including a truncated variant test case)
   - `s3-station-keys.xml` (mix of buoy and non-buoy CSV keys)
   - `e1_buoy_1e43b34b-0973-4371-9048-a46d256ab267.csv` (real pipe-delimited sample)
   - `buoy_missing_wave.csv` (blank/missing wave & wind fields)
2. Add `FakeMetOfficeS3Handler.kt` under `wave-app/src/test/kotlin/com/dhorby/wavemapper/external/metoffice/` (following `FakeGoogleMapsHandler.kt`).
3. Add `MarineObservationCsvParserTest.kt` and `MetOfficeMarineClientTest.kt` covering:
   - Latest prefix selection and pagination (`IsTruncated = true`)
   - Dropping stations with blank wave height (including ship/light-vessel AWS files and buoys missing wave sensors)
   - UUID extraction from filename
   - Wave height fallback (`hm_0` → `h_third`), wind speed conversion (m/s → km/h), degrees → 16-point compass conversion
   - Accepting both `Good` and `Suspect` QC records
   - Blank/malformed numeric fields
   - Partial failure tolerance (one station returns 404/500, others still returned)
   - Prefix-keyed cache hit within TTL and stale-cache fallback on S3 errors

### Phase 3 — Wire up and consolidate call sites

1. Update `HttpRoutes.kt` to construct a single `MetOfficeMarineClient(apacheHandler)` and inject it into:
   - `StorageAdapter` (composition via constructor parameter `marineObservationsPort: MarineObservationsPort`, removing `: MetOfficePort()`)
   - `WaveAdapter` (replace `metOfficeClient: MetOfficeClient` with `marineObservationsPort: MarineObservationsPort`)
   - `GET /data` endpoint (`waveData(...)`, using `MarineObservationsPort` or adapting `WaveDataAdapter`)
2. Update existing tests that construct `StorageAdapter` or `WaveAdapter`:
   - `WaveAdapterTest.kt` (switch to `FakeMetOfficeS3Handler` so tests run offline without network/API keys)
   - `WaveDataAdapterTest.kt` / `FunctionalTestEnv.kt` (ensure fakes match the updated interface if changed; leave `toGoogleMapFormat` assertions passing)
   - `StorageAdapterFunctionalTests.kt` / `StorageAdapterContract.kt` (check all `StorageAdapter(...)` constructor call sites)
   - `WaveHandlersTest.kt` (remove or update commented-out legacy code)

### Phase 4 — Remove legacy DataPoint code & secret references

1. Delete or remove unused legacy code:
   - `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MetOfficeClient.kt` (replaced by `MetOfficeMarineClient.kt`)
   - `wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MetOfficePort.kt`
   - `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/WaveServiceFunctions.kt` (and `AppFunctions.kt` if unused)
   - Unused XML helpers in `WaveDataHelpers.kt` (`getSiteLocations()`, `getLocation()`, `getDatePeriods()`, etc., keeping `sailMove`, `withAddedShark`, `mapWaveHeightToIcon` which are still used)
   - `wave-app/src/test/resources/wavedata/sitelist.xml` (if no longer referenced)
   - `model/Site.kt` (only if no remaining references exist after checking `TestData.kt`)
2. Remove `MET_OFFICE_API_KEY` / `MetOfficeApiKey` from:
   - `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt` (`metOfficeApiKey`, `siteListUrl`, `MET_OFFICE_URL`)
   - `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/EnvSettings.kt` (`MET_OFFICE_API_KEY`)
   - `wave-app/run-in-docker.sh`
   - `wave-app/docker-compose.yml`
   - Note: Do **not** delete the `MetOfficeApiKey` secret from GCP Secret Manager until the new version is deployed and verified in production (and only with explicit approval).

### Phase 5 — Docs & Attribution

1. Update `README.md`, `wave-app/README.md`, `ARCHITECTURE.md`, and `AGENTS.md` to document the AWS Open Data source, remove `MET_OFFICE_API_KEY` setup instructions, and reflect the actual single-module (`wave-app`) layout if desired.
2. Add CC BY-SA 4.0 attribution for Met Office data in `WavePage` / footer template and README.

---

## 7. Verification Plan

1. **Automated build & checks:**
   - `./gradlew :wave-app:test` (unit tests pass offline; note Datastore integration tests require `DATASTORE_EMULATOR_HOST` / Docker if run)
   - `./gradlew :wave-app:ktlintCheck` (formatting matches project rules — ktlint plugin is configured in `wave-app/build.gradle.kts`)
   - `./gradlew :wave-app:shadowJar` (confirm fat jar builds cleanly)
2. **Live smoke test (local):**
   - Run `./gradlew :wave-app:run` with `RUN_WITH_LOCAL_KEYS=true` and **no** `MET_OFFICE_API_KEY` set (only Maps keys needed).
   - Verify `GET /data` returns HTTP 200 with real buoy locations, non-zero wave heights (where buoys report them), UUID IDs, and valid dates.
   - Verify `GET /` renders buoys on the map with expected labels and wave height icons.
3. **Production verification:**
   - Deploy to App Engine (`./gradlew :wave-app:appengineDeploy`).
   - Check `/data` and `/` respond quickly and cleanly in logs without calling `MetOfficeApiKey` in Secret Manager.

---

## 8. Risks & Mitigations

| Risk | Mitigation |
|---|---|
| Bucket schema or column names change | Parse by CSV header name; log missing expected columns cleanly instead of crashing |
| Slow page loads fetching ~55 CSVs per request | In-memory cache keyed by latest hourly prefix (~15 min TTL), bounded concurrent HTTP fetches on refresh, and reasonable connect/read timeouts on `ApacheClient` |
| S3 prefix listing exceeds 1,000 entries | Handle `IsTruncated` / `NextContinuationToken` in `ListObjectsV2` parser |
| Buoy IDs change from numeric to UUIDs | Confirm nothing in Datastore persists numeric buoy IDs (currently only `PIECE_LOCATION` entities are stored in Datastore) |
| Transient AWS/network outage | Catch per-buoy and listing errors, log via SLF4J, and return last cached list if available rather than failing `GET /` |
| Licence compliance | Include CC BY-SA 4.0 attribution to British Crown copyright / Met Office |
