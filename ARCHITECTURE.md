# Wave Mapper — Architecture Diagram

```mermaid
flowchart TD
    Browser["🌐 Browser\nHandlebars UI + Google Maps"]

    subgraph GCP["☁️ Google Cloud Platform  (ten-percent-time-481709 · europe-west2)"]
        subgraph AppEngine["App Engine — wave-app (Jetty :8080)"]
            HTTP["HttpRoutes\nGET /  ·  GET /data  ·  GET /map\nGET /ping  ·  GET /api/location"]
            WH["WaveHandlers"]
            WA["WaveAdapter"]
            WDA["WaveDataAdapter"]
            MOClient["MetOfficeMarineClient\n(15 min prefix-keyed cache)"]
            GMapsClient["GoogleMapsClientApi"]
            WavePage["WavePage\n(ViewModel → Handlebars)"]
        end

        SM["🔐 Secret Manager\nmapsApiKey\ngeocodingApiKey"]
    end

    MetOffice["🌊 Met Office UK Marine Observations\nAWS Open Data S3 (eu-west-2)\nhourly pipe-delimited CSVs"]
    GMaps["🗺️ Google Maps API\n(geocoding + map tiles)"]

    Browser -- "HTTP GET / → buoy map page" --> HTTP
    Browser -- "HTTP GET /data → JSON buoys" --> HTTP
    HTTP --> WH
    HTTP --> WDA
    WH --> WA
    WA --> WavePage
    WA --> MOClient
    WDA --> MOClient
    WA --> GMapsClient
    MOClient -- "S3 ListObjectsV2 XML + CSVs" --> MetOffice
    GMapsClient --> GMaps
    SM -. "RUN_WITH_LOCAL_KEYS=false" .-> AppEngine
```

## Key Data Flows

1. **Page load** — `GET /` → `WaveAdapter.getWavePage()` fetches live Met Office buoy observations (from the 15-minute prefix-keyed cache) → formats as Google Charts array → renders `WavePage.hbs` with map, table, and CC BY-SA 4.0 attribution.
2. **Wave data API** — `GET /data` → `WaveDataAdapter.getAllWaveData()` → returns `WaveLocation` JSON list for stations reporting wave height.
3. **Geocoding API** — `GET /api/location?lat=...&lon=...` → `GoogleMapsClientApi` using `geocodingApiKey`.
