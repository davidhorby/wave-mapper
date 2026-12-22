# Implementation Plan: Add Irish Marine Institute `IWBNetwork` Wave Buoy Feed

> Status: Implemented (verify live feed against ERDDAP & deploy)  
> Date: 22 December 2026  
> Scope: Deep-water Irish Weather Buoy Network (`M2`–`M6`) via ERDDAP alongside Met Office UK Marine Observations and NOAA NDBC

## 1. Goal

Add real-time observations from the **Irish Marine Institute Weather Buoy Network (`IWBNetwork`)** via ERDDAP ([`https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv`](https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv)) to fill the deep-water Northeast Atlantic gap west of Ireland (especially **M6**, ~210 nm west-southwest of Slyne Head), while:

- Plugging into the existing `MarineObservationsPort` and `CompositeMarineObservationsPort` with **no changes to `WaveAdapter`, `WaveHandlers`, or `WaveLocation`**.
- Requiring **no new Gradle dependencies** (reuse `http4k-client-apache` and standard Kotlin).
- Requiring **no API key or GCP Secret Manager entries** (open CC BY 4.0 data).
- Isolating failures so an ERDDAP outage never affects Met Office or NOAA NDBC buoys.

---

## 2. Current State

- **`MarineObservationsPort`** ([MarineObservationsPort.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/port/MarineObservationsPort.kt)) is implemented by:
  - `MetOfficeMarineClient` (UK & NE Atlantic S3 CSVs, 15-minute cache)
  - `NdbcMarineClient` (NOAA NDBC `latest_obs.txt` + daily-cached `activestations.xml`, North Atlantic bounds, 15-minute cache)
- **`CompositeMarineObservationsPort`** ([CompositeMarineObservationsPort.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/port/CompositeMarineObservationsPort.kt)) merges sources with per-source error isolation and `0.05°` cross-source proximity deduplication (preferring earlier sources).
- **`MarineUnits`** ([MarineUnits.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/external/MarineUnits.kt)) already provides `MS_TO_KMH` and `degreesToCompass(degrees: Double): String`.
- **`EnvSettings.kt`** ([EnvSettings.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/EnvSettings.kt)) supports feature flags (currently `ENABLE_NDBC`).
- **`HttpRoutes.kt`** ([HttpRoutes.kt](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/routes/HttpRoutes.kt)) builds `defaultMarineObservationsPort(apacheHandler)`.

---

## 3. Target Architecture

```text
HttpRoutes (creates one shared ApacheClient)
 └── CompositeMarineObservationsPort (0.05° cross-source dedupe)
      ├── MetOfficeMarineClient(apacheHandler)   # UK & NE Atlantic (cached 15 min)
      ├── IrishMarineClient(apacheHandler)       # M2–M6 deep Atlantic (cached 15 min)
      └── NdbcMarineClient(apacheHandler)        # North Atlantic (cached 15 min)
```

Placing `IrishMarineClient` **before** `NdbcMarineClient` ensures the authoritative Irish station IDs/names win if M6 or another Irish buoy is also echoed through NOAA NDBC via WMO/GTS.

### Design choices

- **Single ERDDAP `tabledap` CSV request:**
  ```text
  https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv?time,station_id,latitude,longitude,WaveHeight,WindSpeed,WindDirection&time>=now-3hours
  ```
  One HTTP GET returns recent observations for all active stations (M2–M6). Using `time>=now-3hours` avoids missing a station if an hourly report is slightly delayed, and the parser keeps only the **latest** valid row per `station_id`.
- **In-memory cache (~15-minute TTL):** Mirror `NdbcMarineClient`'s `@Volatile` snapshot + `synchronized(refreshLock)` pattern with an injected `Clock`, retaining the last good result on HTTP/network failure.
- **No thread pool needed:** Single HTTP GET per refresh.
- **Shared unit conversions:** Add `const val KNOTS_TO_KMH = 1.852` to `MarineUnits.kt` — `IWBNetwork` reports **`WindSpeed` in knots**, *not* m/s.

---

## 4. Data Format & Parsing Details

ERDDAP `.csv` output structure:

1. **Line 1 — Header row:** `time,station_id,latitude,longitude,WaveHeight,WindSpeed,WindDirection`
2. **Line 2 — Units row:** `UTC,,degrees_north,degrees_east,m,knots,degrees_true`
3. **Line 3+ — Data rows:** Comma-separated; missing values are blank or `NaN`.

### Parsing rules (`IrishMarineCsvParser`)

- Look up columns by header name (not fixed index).
- Skip the units row (line 2) and blank lines.
- Group valid rows by `station_id` and keep the row with the **latest `time`** (`Instant.parse(...)`) that has valid `latitude`, `longitude`, and `WaveHeight`.
- Treat blank values and `"NaN"` (case-insensitive) as `null`.
- Field mapping:

| `WaveLocation` / `WaveDataReading` | ERDDAP Column | Parsing Notes |
|---|---|---|
| `id` | `station_id` | Prefix with `imi_` and lowercase (e.g. `M6` → `imi_m6`) to prevent ID collisions |
| `name` | `station_id` | Format as `Irish Buoy $stationId` (e.g. `Irish Buoy M6`) — see §8 for optional custom labels |
| `geoLocation.lat` | `latitude` | `toDoubleOrNull() ?: return null` |
| `geoLocation.lon` | `longitude` | `toDoubleOrNull() ?: return null` |
| `date` | `time` | `Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDate()` |
| `waveHeight` | `WaveHeight` | `toFloatOrNull()` (meters; skip row if blank/`NaN`) |
| `windSpeed` | `WindSpeed` | Convert **knots → km/h** (`× 1.852`, rounded to `Int`; default `0` if blank/`NaN`) |
| `windDirection` | `WindDirection` | Numeric degrees (`0–360`) → **16-point compass string** via `MarineUnits.degreesToCompass` (default `""` if blank/`NaN`) |

---

## 5. Implementation Steps

### Phase 1 — Shared unit constant & pure parser

1. Add `const val KNOTS_TO_KMH = 1.852` to `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/MarineUnits.kt`.
2. Add `IRISH_MARINE_IWB_URL` to `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/Constants.kt`:
   ```kotlin
   const val IRISH_MARINE_IWB_URL =
       "https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv?time,station_id,latitude,longitude,WaveHeight,WindSpeed,WindDirection&time>=now-3hours"
   ```
3. Add feature flag `ENABLE_IRISH_MARINE` (default `true` when unset/blank) to `wave-app/src/main/kotlin/com/dhorby/wavemapper/wavemapper/EnvSettings.kt`.
4. Create `IrishMarineCsvParser.kt` (pure Kotlin, zero I/O) under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/irishmarine/`:
   - `parse(csv: String): List<WaveLocation>`

### Phase 2 — HTTP client

1. Create `IrishMarineClient.kt` under `wave-app/src/main/kotlin/com/dhorby/wavemapper/external/irishmarine/` implementing `MarineObservationsPort`:
   - Constructor: `(http: HttpHandler, url: String = Constants.IRISH_MARINE_IWB_URL, cacheTtl: Duration = Duration.ofMinutes(15), clock: Clock = Clock.systemUTC())`.
   - Single `GET`, header-based parsing via `IrishMarineCsvParser`, 15-minute in-memory cache, stale-cache fallback on error, SLF4J logging.

### Phase 3 — Offline unit tests

1. Add fixture `wave-app/src/test/resources/wavedata/irish-iwbnetwork-sample.csv` containing:
   - Header and ERDDAP units lines
   - Multiple timestamps for `M6` (verify latest valid row wins)
   - A station with `WaveHeight` blank/`NaN` (must be dropped)
   - A station with `WaveHeight` present and `WindSpeed`/`WindDirection` blank or `NaN` (must be kept with `windSpeed = 0`, `windDirection = ""`)
   - A malformed/truncated row (must be skipped safely)
2. Add `FakeIrishMarineHandler.kt` under `wave-app/src/test/kotlin/com/dhorby/wavemapper/external/irishmarine/`.
3. Add `IrishMarineCsvParserTest.kt` and `IrishMarineClientTest.kt` covering:
   - Selecting latest valid timestamp per station
   - Knots → km/h conversion (`KNOTS_TO_KMH = 1.852`)
   - Degrees → 16-point compass conversion
   - `NaN`/blank handling and `imi_` ID prefixing
   - Cache hit within TTL, refresh after TTL, stale-cache fallback on HTTP error

### Phase 4 — Wiring, attribution & docs

1. Update `HttpRoutes.defaultMarineObservationsPort(...)` to include `IrishMarineClient(apacheHandler)` when `EnvSettings.ENABLE_IRISH_MARINE` is `true`, ordered **after** `MetOfficeMarineClient` and **before** `NdbcMarineClient`.
2. Add Irish Marine Institute CC BY 4.0 attribution to the footer of `wave-app/src/main/resources/templates/WavePage.hbs` (linking to `https://erddap.marine.ie/`).
3. Update `AGENTS.md` to list the Irish Marine Institute integration and `ENABLE_IRISH_MARINE` flag.

---

## 6. Verification Plan

1. **Automated checks:**
   - `RUN_WITH_LOCAL_KEYS=true MAPS_API_KEY=test-maps GEOCODING_API_KEY=test-geo ./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:test :wave-app:ktlintCheck :wave-app:shadowJar`
   - Confirm all new Irish Marine tests and existing Met Office/NDBC/composite tests pass offline.
2. **Local live smoke test:**
   - Verify `https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv?...` returns HTTP 200 and matches expected units (`knots` for `WindSpeed`, `m` for `WaveHeight`).
   - Run `:wave-app:run` with real Maps keys and confirm `GET /data` and `GET /` display `Irish Buoy M6` (and M2–M5 if reporting) without duplicating any NDBC-relayed entry.

---

## 7. Risks & Mitigations

| Risk | Mitigation |
|---|---|
| `WindSpeed` misconverted as m/s instead of knots | Use explicit `MarineUnits.KNOTS_TO_KMH = 1.852`; verify units row (`knots`) in live smoke test |
| M6 duplicated if also reported by NDBC/GTS | Place `IrishMarineClient` before `NdbcMarineClient` in `CompositeMarineObservationsPort` (`0.05°` dedupe) |
| ERDDAP returns HTTP 500/404 when no rows match `time>=now-3hours` | Treat non-200 / empty responses gracefully and retain last good cached snapshot |
| ERDDAP adds/reorders columns | Header-name index lookup in `IrishMarineCsvParser` |
| Licence compliance | Add CC BY 4.0 attribution for Marine Institute (Ireland) in `WavePage.hbs` |

---

## 8. Finalized Decisions

Confirmed on 22 December 2026:

| Decision | Choice |
|---|---|
| **Lookback window** | `time>=now-3hours` (keeping latest valid row per station) |
| **Station display names** | `Irish Buoy <station_id>` (e.g. `Irish Buoy M6`) |
| **Coastal waveriders** | Out of scope for now; `IWaveBNetwork` deferred as a follow-up |
| **Feature flag** | `ENABLE_IRISH_MARINE` env var (defaults to `true` when unset/blank) |
