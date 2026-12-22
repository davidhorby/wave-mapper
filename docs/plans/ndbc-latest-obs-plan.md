# Implementation Plan: Add NOAA NDBC `latest_obs.txt` Wave Buoy Feed

> Status: Implemented (verify live feed against NOAA & deploy)  
> Date: 22 December 2026  
> Scope: North Atlantic coverage alongside Met Office UK Marine Observations

## 1. Goal

Add **NOAA National Data Buoy Center (NDBC)** live observations from the single consolidated feed [`https://www.ndbc.noaa.gov/data/latest_obs/latest_obs.txt`](https://www.ndbc.noaa.gov/data/latest_obs/latest_obs.txt) to expand `wave-mapper` from UK waters to the wider North Atlantic, while:

- Plugging into the existing `MarineObservationsPort` interface with **no changes to `WaveAdapter`, `WaveHandlers`, or `WaveLocation`**.
- Requiring **no new Gradle dependencies** (reuse `http4k-client-apache` and standard Kotlin).
- Requiring **no API key or GCP Secret Manager entries** (public domain data).
- Keeping Met Office UK buoys and NOAA NDBC buoys isolated so a failure in one feed never breaks the other.

---

## 2. Current State

In the current codebase:

- **`MarineObservationsPort`** ([MarineObservationsPort.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MarineObservationsPort.kt)) is a single-method `fun interface` returning `List<WaveLocation>`.
- **`MetOfficeMarineClient`** ([MetOfficeMarineClient.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MetOfficeMarineClient.kt)) is the only implementation, wired as the default parameter in **`HttpRoutes.invoke(...)`** ([HttpRoutes.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/routes/HttpRoutes.kt)).
- **`MarineObservationCsvParser`** ([MarineObservationCsvParser.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/external/metoffice/MarineObservationCsvParser.kt)) already provides `degreesToCompass(degrees: Double): String` and `MS_TO_KMH = 3.6`.
- **`WavePage.hbs`** ([WavePage.hbs](../../wave-app/src/main/resources/templates/WavePage.hbs)) renders `arrayToDataTable({{{waveData}}})` with `zoomLevel: 4` and a Met Office CC BY-SA 4.0 footer.
- **`DataTransformFunctions.kt`** ([DataTransformFunctions.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/datautils/DataTransformFunctions.kt)) formats each marker label as `"${location.name}  ${waveHeight}m ${windSpeed}km $windDirection"`.

---

## 3. Target Architecture

```text
HttpRoutes (creates one shared ApacheClient)
 └── CompositeMarineObservationsPort
      ├── MetOfficeMarineClient(apacheHandler)   # UK & NE Atlantic (cached 15 min)
      └── NdbcMarineClient(apacheHandler)        # North Atlantic filter (cached 15 min)
```

### Design choices

- **Single consolidated HTTP GET:** `latest_obs.txt` contains the single most recent observation (< 2 hours old) for every active NDBC-hosted station worldwide. One request replaces dozens of per-buoy calls, so `NdbcMarineClient` needs **no thread pool**.
- **In-memory cache (~15-minute TTL):** Mirror `MetOfficeMarineClient`'s `@Volatile` snapshot + `synchronized(refreshLock)` pattern with an injected `Clock`, retaining the last good result if NOAA returns a non-200 status or times out.
- **Fault isolation in composite port:** `CompositeMarineObservationsPort` catches exceptions per source, logs via SLF4J, and returns the combined results from all sources that succeeded.
- **North Atlantic bounding box filter:** Because `latest_obs.txt` is global (including Pacific, Gulf of Mexico, Great Lakes, and coastal stations), filter to a configurable `GeoBounds` (default proposed: `lat 15.0..70.0`, `lon -82.0..15.0`) so the map stays focused on the North Atlantic.
- **Shared unit conversion helper:** Extract `degreesToCompass` and `MS_TO_KMH` out of `MarineObservationCsvParser` into a small shared file (e.g. `external/MarineUnits.kt`) so both parsers share the exact same conversion logic.

---

## 4. Data Format & Parsing Details

`latest_obs.txt` is a **whitespace-delimited** text file with:

1. **Line 1 — Header row** (starts with `#`):
   ```text
   #STN LAT LON YYYY MM DD hh mm WDIR WSPD GST WVHT DPD APD MWD PRES ATMP WTMP DEWP VIS PTDY TIDE
   ```
2. **Line 2 — Units row** (starts with `#`):
   ```text
   #text deg deg yr mo dy hr mn degT m/s m/s m sec sec degT hPa degC degC degC nmi hPa ft
   ```
3. **Line 3+ — Data rows:** Missing values are denoted by **`MM`**.

### Parsing rules (`NdbcLatestObsParser`)

- Parse header column names by index (stripping leading `#` from the first token) so reordering or newly added columns will not break parsing.
- Skip the units row (second line starting with `#`) and any blank lines.
- Treat `"MM"` (case-sensitive or uppercase) and blank tokens as `null`.
- Filter out rows that are outside `bounds` (when `bounds != null`).
- Drop rows missing valid `STN`, `LAT`, `LON`, date (`YYYY`, `MM`, `DD`), or `WVHT` (only display stations reporting wave height).
- Field mapping:

| `WaveLocation` / `WaveDataReading` | `latest_obs.txt` Column | Parsing Notes |
|---|---|---|
| `id` | `STN` | Prefix with `ndbc_` (e.g. `ndbc_44013`) to prevent ID collisions with Met Office |
| `name` | `STN` | Default to `NDBC ${stn}` (e.g. `NDBC 44013`). See §8 for optional friendly names. |
| `geoLocation.lat` | `LAT` | `toDoubleOrNull() ?: return null` |
| `geoLocation.lon` | `LON` | `toDoubleOrNull() ?: return null` |
| `date` | `YYYY`, `MM`, `DD` | `LocalDate.of(yyyy, mm, dd)` (UTC date; guard against invalid dates) |
| `waveHeight` | `WVHT` | `toFloatOrNull() ?: return null` (meters; drop station if `MM`) |
| `windSpeed` | `WSPD` | Convert **m/s → km/h** (`× 3.6`, rounded to `Int`; default `0` if `MM`) |
| `windDirection` | `WDIR` | Numeric degrees (`0–360`) → **16-point compass string** (default `""` if `MM`) |

### Deduplication

Some buoys near the UK/Europe/Atlantic margin may appear in **both** the Met Office feed and NDBC `latest_obs.txt`. In `CompositeMarineObservationsPort`:

- Met Office is listed first so its friendly station names (e.g. `E1 Buoy`) win if deduplicated.
- Optionally drop any secondary station whose `(lat, lon)` falls within a small threshold (e.g. `0.05°` ≈ 5 km) of an already-included station from an earlier source.

---

## 5. Implementation Steps

### Phase 1 — Shared helper & pure parser

1. Extract `MS_TO_KMH` and `degreesToCompass(degrees: Double): String` from `MarineObservationCsvParser.kt` into `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/MarineUnits.kt` and update `MarineObservationCsvParser.kt` to call it.
2. Add `NDBC_LATEST_OBS_URL = "https://www.ndbc.noaa.gov/data/latest_obs/latest_obs.txt"` to `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt`.
3. Create `GeoBounds` (e.g. `data class GeoBounds(val minLat: Double, val maxLat: Double, val minLon: Double, val maxLon: Double)`) and `DEFAULT_NORTH_ATLANTIC_BOUNDS = GeoBounds(15.0, 70.0, -82.0, 15.0)`.
4. Create `NdbcLatestObsParser.kt` (pure Kotlin, zero I/O) under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/ndbc/`:
   - `parse(body: String, bounds: GeoBounds? = null): List<WaveLocation>`

### Phase 2 — HTTP client & composite port

1. Create `NdbcMarineClient.kt` under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/ndbc/` implementing `MarineObservationsPort`:
   - Constructor: `(http: HttpHandler, url: String = Constants.NDBC_LATEST_OBS_URL, bounds: GeoBounds? = DEFAULT_NORTH_ATLANTIC_BOUNDS, cacheTtl: Duration = Duration.ofMinutes(15), clock: Clock = Clock.systemUTC())`.
   - Single `GET` request, header-based parsing via `NdbcLatestObsParser`, 15-minute in-memory cache, stale-cache fallback on error, SLF4J logging.
2. Create `CompositeMarineObservationsPort.kt` under `wave-app/src/main/kotlin/com/dhorby/wavemapper/port/` implementing `MarineObservationsPort`:
   - Accepts `sources: List<MarineObservationsPort>` and optional `dedupeThresholdDegrees: Double? = null` (or `0.05`).
   - Calls each source in isolation (catching and logging exceptions per source) and merges results.

### Phase 3 — Offline unit tests

1. Add fixture `wave-app/src/test/resources/wavedata/ndbc-latest-obs-sample.txt` containing:
   - Header and units lines
   - North Atlantic buoy with full wave & wind data (e.g. `44013`)
   - Buoy with `WVHT = MM` (must be dropped)
   - Buoy with `WVHT` present and `WSPD`/`WDIR = MM` (must be kept with `windSpeed = 0`, `windDirection = ""`)
   - Non-Atlantic buoy (e.g. Pacific `46001`, must be filtered out when `bounds` is set)
   - Malformed/truncated line (must be skipped safely)
2. Add `FakeNdbcHandler.kt` under `wave-app/src/test/kotlin/com/dhorby/wavemapper/external/ndbc/`.
3. Add tests:
   - `NdbcLatestObsParserTest.kt` — header parsing, `MM` handling, `m/s → km/h`, degrees → compass, bounding-box filtering, malformed line resilience, `ndbc_` ID prefix.
   - `NdbcMarineClientTest.kt` — cache hit within TTL, refresh after TTL, stale-cache fallback on HTTP 500/exception, empty cache on initial failure.
   - `CompositeMarineObservationsPortTest.kt` — merging multiple sources, one source failing while the other succeeds, optional proximity deduplication preferring the first source.

### Phase 4 — Wiring, attribution & docs

1. Update `HttpRoutes.kt` default `marineObservationsPort` to compose `MetOfficeMarineClient(apacheHandler)` and `NdbcMarineClient(apacheHandler)` via `CompositeMarineObservationsPort`.
   - Keep `HttpRoutes.invoke(...)` accepting `marineObservationsPort: MarineObservationsPort` so existing tests continue injecting fakes without changes.
2. Add NOAA NDBC data attribution to the footer of `wave-app/src/main/resources/templates/WavePage.hbs` (public domain data from the National Data Buoy Center, linking to `https://www.ndbc.noaa.gov/`).
3. Update `AGENTS.md` and `README.md` to list the NOAA NDBC integration under External Integrations.

---

## 6. Verification Plan

1. **Automated checks:**
   - `./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:test` (all existing and new unit tests pass offline).
   - `./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:ktlintCheck` (if configured) and `:wave-app:shadowJar`.
2. **Local live smoke test:**
   - Run `:wave-app:run` with `RUN_WITH_LOCAL_KEYS=true`.
   - Verify `GET /data` returns HTTP 200 containing both Met Office stations (e.g. `e1_buoy`) and North Atlantic NDBC stations (e.g. `ndbc_44xxx` / `ndbc_41xxx`).
   - Verify `GET /` renders both networks cleanly on the map with sensible zoom/clustering and updated footer attribution.

---

## 7. Risks & Mitigations

| Risk | Mitigation |
|---|---|
| Too many pins cluttering the Google Charts map | North Atlantic `GeoBounds` filter + drop stations with `WVHT == MM` |
| Same physical buoy reported by both Met Office and NDBC | Optional proximity deduplication in `CompositeMarineObservationsPort` (preferring Met Office) |
| Column order or extra columns change in `latest_obs.txt` | Header-name index lookup instead of hard-coded column positions |
| Slow or unreachable NOAA endpoint delays `GET /` / `GET /data` | 15-minute in-memory cache + stale-cache fallback + per-source error isolation in `CompositeMarineObservationsPort` |
| `WaveMapper` marker labels show IDs like `NDBC 44013` instead of place names | Acceptable for v1; optionally enrich later from NOAA's `activestations.xml` |

---

## 8. Finalized Decisions

All design decisions were confirmed on 22 December 2026:

| Decision | Choice |
|---|---|
| **Bounding box** | `lat 15.0..70.0`, `lon -82.0..15.0` (North Atlantic including Caribbean/US East Coast through UK/Iberia/Iceland) |
| **Friendly station names** | Fetch `https://www.ndbc.noaa.gov/activestations.xml` (daily-cached) to map station IDs to human-readable names, falling back to `NDBC <STN>` if missing or unavailable |
| **Proximity deduplication** | Enable `0.05°` (~5 km) proximity dedupe in `CompositeMarineObservationsPort`, preferring earlier sources (Met Office first) |
| **Feature flag** | Add `ENABLE_NDBC` env var in `EnvSettings.kt` (defaults to `true` when unset/blank) |

Optional follow-up:
- Check whether `zoomLevel: 4` in `WavePage.hbs` frames both UK and US East Coast buoys well or should be adjusted to `3`.
