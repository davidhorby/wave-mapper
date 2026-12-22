# Codebase Simplification Plan

> Status: Draft plan  
> Date: 21 December 2026

## Goal

Remove leftover dependencies, dead/debug endpoints, unrelated sample tests, and unnecessary abstraction layers left behind after migrating to Met Office AWS Open Data and removing the pirates game, WebSockets, and Cloud Datastore.

Expected outcomes:
- Significantly smaller `wave-app-all.jar` and faster Gradle builds/tests
- `./gradlew :wave-app:ktlintCheck` passes completely green
- Fewer files and indirection layers to maintain
- Safer rendering of buoy names on the map page

---

## Phase 1 — Strip Unused Gradle Dependencies

### Files to update
- [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml)
- [`wave-app/build.gradle.kts`](../../wave-app/build.gradle.kts)

### Changes
1. **Remove unused GCP libraries** (keep only `gcloud-secretmanager`):
   - `gcloud-datastore`
   - `gcloud-storage`
   - `gcloud-bigquery`
   - `gcloud-functions`
   - `gcloud-appengine`
   - `gcloud-bom` (only if not needed by `gcloud-secretmanager`)
2. **Remove unused http4k libraries** from the `http4k` bundle:
   - `http4k-client-websocket`
   - `http4k-format-xml` (XML parsing uses Jackson `XmlMapper`)
   - `http4k-format-argo`
   - `http4k-client-tracerbullet`
3. **Remove unused test / fixture dependencies**:
   - `java-test-fixtures` plugin block & `testFixturesImplementation` / `testFixturesApi` entries
   - `org.testcontainers:gcloud:1.21.3` (currently listed twice in `wave-app/build.gradle.kts`)
   - `googleCloudAppEngineTest` bundle (`appengine-testing`, `appengine-api-stubs`, `appengine-tools-sdk`)
   - `testContainers` version/library entry
   - Consolidate `src/testFixtures/kotlin/com/dhorby/gcloud/data/TestData.kt` into `src/test/kotlin/com/dhorby/wavemapper/data/TestData.kt` (currently duplicated)

---

## Phase 2 — Remove Dead & Unrelated Files

1. Delete unrelated/legacy test files:
   - `wave-app/src/test/kotlin/com/dhorby/wavemapper/TestContainerBQTest.kt` *(only file currently failing `ktlintCheck`)*
   - `wave-app/src/test/kotlin/com/dhorby/wavemapper/TracerTests.kt`
   - `wave-app/src/test/kotlin/com/dhorby/wavemapper/TestTags.kt` *(verify unused first)*
2. Delete leftover Datastore/multi-module artifacts from repo root:
   - `docker-compose-datastore.yml`
   - `bin/start-datastore-local.sh` *(if no longer used)*
   - `shared/` *(verify empty/unused before deleting)*
3. Update root [`README.md`](../../README.md) to remove outdated Datastore emulator instructions and align with [`wave-app/README.md`](../../wave-app/README.md).

---

## Phase 3 — Remove Legacy / Debug Endpoints

1. Remove `GET /properties` — dumps all JVM `System.getProperties()` over HTTP (info leak risk):
   - Delete `wave-app/src/main/kotlin/com/dhorby/wavemapper/endpoints/http/Properties.kt`
   - Remove route from `HttpRoutes.kt`
2. Remove `GET /datasheet` — hardcoded `"M5", 2.1` demo view:
   - Delete `wave-app/src/main/kotlin/com/dhorby/wavemapper/endpoints/http/DataSheet.kt`
   - Delete `wave-app/src/main/kotlin/com/dhorby/wavemapper/model/Wave.kt`
   - Delete `wave-app/src/main/resources/com/dhorby/wavemapper/model/Wave.hbs`
   - Remove route from `HttpRoutes.kt`
3. Remove `GET /map` — old standalone map template:
   - Delete `wave-app/src/main/kotlin/com/dhorby/wavemapper/endpoints/http/WaveMap.kt`
   - Delete `wave-app/src/main/kotlin/com/dhorby/wavemapper/model/GMap.kt`
   - Delete `wave-app/src/main/resources/com/dhorby/wavemapper/model/GMap.hbs`
   - Remove route from `HttpRoutes.kt`

---

## Phase 4 — Collapse Unnecessary Abstraction Layers

1. **Remove `WaveDataPort` + `WaveDataAdapter`:**
   - Have `GET /data` call `waveHandlers.getWaveData()` directly (or inline `.filter { it.id.isNotEmpty() }` in `WaveAdapter.getWaveData()`).
   - Delete `port/WaveDataPort.kt`, `adapter/WaveDataAdapter.kt`, `endpoints/http/WaveData.kt`, and update/replace `WaveDataAdapterTest.kt` to test `WaveAdapter` / `toGoogleMapFormat()`.
2. **Collapse `Location` interface into `WaveLocation`:**
   - `WaveLocation` is the only remaining implementation of `Location`.
   - Update `WavePort`, `WaveAdapter`, `Helpers.kt`, `DataTransformFunctions.kt`, and tests to use `WaveLocation` directly.
   - Delete `model/Location.kt`.
3. **Consolidate tiny config objects (optional):**
   - Merge `wavemapper/Constants.kt`, `wavemapper/EnvSettings.kt`, and `config/Settings.kt` into a single `config/AppConfig.kt` (or keep separate if preferred).
4. **Optional — confirm whether to keep `/api/location` geocoding:**
   - If `/api/location` is **kept**: no change to `GoogleMapsClientApi` or `geocodingApiKey`.
   - If `/api/location` is **removed**: delete `external/google/*`, `model/GoogleMapLocation.kt`, `GEOCODING_API_KEY` / `geocodingApiKey` references, and Google Maps test files — leaving only the single `mapsApiKey` secret.

---

## Phase 5 — Small Robustness Polish

- Update [`DataTransformFunctions.kt`](../../wave-app/src/main/kotlin/com/dhorby/wavemapper/datautils/DataTransformFunctions.kt) to serialize buoy rows safely (e.g. escape single quotes/backslashes or serialize with Jackson `ObjectMapper` instead of raw `'${location.name}...'` string interpolation) so a buoy name containing an apostrophe cannot break the inline script in `WavePage.hbs`.
- Add a unit test covering a station name containing an apostrophe.

---

## Verification Checklist

Run with IntelliJ's bundled JDK 21 (default shell JDK 26 triggers a Kotlin 2.0.21 crash):

```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" \
  :wave-app:clean \
  :wave-app:ktlintCheck \
  :wave-app:test --tests "com.dhorby.wavemapper.external.metoffice.*" \
                 --tests "com.dhorby.wavemapper.adapter.*" \
                 --tests "com.dhorby.wavemapper.functional.handlers.*" \
  :wave-app:shadowJar
```

Then confirm:
- `ktlintCheck` passes across **all** source sets (`main`, `test`, Kotlin scripts).
- Compare `ls -lh wave-app/build/libs/wave-app-all.jar` size before and after Phase 1.
- Smoke test `GET /`, `GET /data`, and `GET /ping` locally with `RUN_WITH_LOCAL_KEYS=true`.
- Confirm `/properties`, `/datasheet`, and `/map` return `404`.
