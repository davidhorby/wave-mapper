# AGENTS.md — wave-mapper

## Project Overview
A lightweight http4k web app that displays live Met Office marine wave buoy observations on Google Maps. Deployed to Google App Engine (`ten-percent-time-481709`, `europe-west2`).

## Module Structure
Single Gradle module: `wave-app` (`settings.gradle.kts` includes only `wave-app`).

## Critical Developer Commands
```bash
# Run locally (starts on :8080)
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY=... \
  GEOCODING_API_KEY=... \
  ./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:run

# Build deployable fat jar
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar

# Run tests
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:test

# Deploy to App Engine
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:appengineDeploy
```

## Architecture Patterns
- **Hexagonal ports/adapters**:
  - `MarineObservationsPort` implemented by `MetOfficeMarineClient` (AWS Open Data S3 `eu-west-2`, 15-minute prefix-keyed in-memory cache, concurrent CSV fetches), `IrishMarineClient` (Irish Marine Institute ERDDAP `IWBNetwork` CSV, 15-minute cache), and `NdbcMarineClient` (NOAA NDBC `latest_obs.txt` + daily-cached `activestations.xml`, North Atlantic bounding box), composed via `CompositeMarineObservationsPort` with 0.05° proximity deduplication
  - `WavePort` implemented by `WaveAdapter` (composes `GoogleMapsClientApi` and `MarineObservationsPort`)
- **http4k**:
  - Lenses in `Helpers.kt`
  - Routing composed in `routes/HttpRoutes.kt`
  - OpenAPI contract served at `/api` via `http4k-contract`
  - Handlebars template at `resources/templates/WavePage.hbs` (includes CC BY-SA 4.0 Met Office attribution)

## Environment Variables & Secrets
```
RUN_WITH_LOCAL_KEYS=true        # use env vars below instead of GCP Secret Manager
MAPS_API_KEY=...                # Maps JavaScript API (HTTP referrer restricted)
GEOCODING_API_KEY=...           # Geocoding API (no HTTP referrer restriction)
ENABLE_IRISH_MARINE=true        # Optional feature flag to enable Irish Marine IWBNetwork feed (default: true)
ENABLE_NDBC=true                # Optional feature flag to enable NOAA NDBC feed (default: true)
ARTIFACTORY_USERNAME=...        # required for Gradle dependency resolution
ARTIFACTORY_PASSWORD=...
```
In production, `Constants.kt` fetches secrets from **GCP Secret Manager** (`AccessSecretVersion`): `mapsApiKey`, `geocodingApiKey`.

## External Integrations
| Service | Purpose | Config |
|---|---|---|
| Met Office UK Marine Observations (AWS Open Data) | Hourly marine observation CSVs (public S3 `eu-west-2`, no API key) | `Constants.MET_OFFICE_S3_BASE_URL` |
| Irish Marine Institute (`IWBNetwork`) | Real-time offshore Irish buoys (`M2`–`M6`) via ERDDAP CSV, CC BY 4.0, no API key | `Constants.IRISH_MARINE_IWB_URL`, `ENABLE_IRISH_MARINE` |
| NOAA National Data Buoy Center (NDBC) | Real-time North Atlantic buoy observations (`latest_obs.txt`) & station names (`activestations.xml`), public domain, no API key | `Constants.NDBC_LATEST_OBS_URL`, `Constants.NDBC_ACTIVE_STATIONS_URL`, `ENABLE_NDBC` |
| Google Maps | Map rendering in UI & Geocoding API | `MAPS_API_KEY` / `GEOCODING_API_KEY` |

## Key Files
- `wave-app/src/main/kotlin/.../WaveMapperHttp4kApp.kt` — app entry point
- `wave-app/src/main/kotlin/.../routes/HttpRoutes.kt` — HTTP routing composition
- `wave-app/src/main/kotlin/.../external/metoffice/MetOfficeMarineClient.kt` — AWS Open Data S3 client
- `wave-app/src/main/kotlin/.../external/metoffice/MarineObservationCsvParser.kt` — S3 XML & CSV parser
- `wave-app/src/main/kotlin/.../wavemapper/Constants.kt` — secret/env resolution
- `gradle/libs.versions.toml` — dependency versions
