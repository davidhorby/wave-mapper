# Wave Mapper — Architecture

> Updated: 21 December 2026

## System Overview

```mermaid
flowchart TD
    Browser["Browser (Google Charts Map + Table)"]

    subgraph GCP["Google Cloud Platform (ten-percent-time-481709 · europe-west2)"]
        subgraph AppEngine["App Engine — wave-app (Jetty :8080)"]
            Main["WaveMapperHttp4kApp"]
            Routes["HttpRoutes"]
            Handlers["WaveHandlers"]
            WavePort["«interface» WavePort"]
            WaveAdapter["WaveAdapter"]
            MarinePort["«fun interface» MarineObservationsPort"]
            MarineClient["MetOfficeMarineClient\n(15 min prefix-keyed cache\n+ concurrent CSV fetch)"]
            CsvParser["MarineObservationCsvParser\n(S3 XML + pipe-delimited CSV)"]
            MapsClient["GoogleMapsClientApi"]
            Transform["toGoogleMapFormat()\n(safe JSON serialization)"]
            Template["WavePage.hbs\n(inline SVG icons + CC BY-SA 4.0)"]
            Constants["Constants / EnvSettings"]
        end

        SM["Secret Manager\nmapsApiKey\ngeocodingApiKey"]
    end

    S3["Met Office UK Marine Observations\nAWS Open Data S3 (eu-west-2)\nPublic HTTPS · No API key"]
    GMaps["Google Maps Platform\nMaps JS API + Geocoding API"]

    Browser -- "GET / (HTML + inline buoy JSON)" --> Routes
    Browser -- "GET /data (JSON WaveLocation list)" --> Routes
    Browser -- "GET /api/location?lat&lon" --> Routes
    Browser -- "GET /ping" --> Routes
    Browser -. "Map tiles (mapsApiKey)" .-> GMaps

    Main --> Routes
    Routes --> Handlers
    Handlers --> WavePort
    WavePort -. implemented by .-> WaveAdapter
    WaveAdapter --> MarinePort
    MarinePort -. implemented by .-> MarineClient
    MarineClient --> CsvParser
    WaveAdapter --> MapsClient
    WaveAdapter --> Transform
    Handlers --> Template
    Template -. renders .-> WaveAdapter

    MarineClient -- "ListObjectsV2 XML + hourly CSVs" --> S3
    MapsClient -- "Geocoding JSON (geocodingApiKey)" --> GMaps
    Constants -. "RUN_WITH_LOCAL_KEYS=false" .-> SM
    Constants -. "mapsApiKey" .-> WaveAdapter
    Constants -. "geocodingApiKey" .-> MapsClient
    Constants -. "MET_OFFICE_S3_BASE_URL" .-> MarineClient
```

## Request Flow: Loading Buoy Observations

```mermaid
sequenceDiagram
    participant B as Browser
    participant H as HttpRoutes / WaveHandlers
    participant A as WaveAdapter
    participant C as MetOfficeMarineClient
    participant S3 as Met Office S3 (eu-west-2)

    B->>H: GET /
    H->>A: getWavePage()
    A->>C: getWaveLocations()

    alt Cache valid (age < 15 min)
        C-->>A: Cached List<WaveLocation>
    else Cache expired or empty
        C->>S3: GET ?list-type=2&delimiter=/&max-keys=1000
        S3-->>C: Hourly prefixes XML
        alt Latest prefix unchanged
            C-->>A: Refresh timestamp, reuse cached list
        else New hourly prefix published
            C->>S3: GET ?list-type=2&prefix={latest}&max-keys=1000
            S3-->>C: Station CSV keys XML (~55 files)
            par Concurrent CSV fetches (max 8 threads)
                C->>S3: GET {latest}/{station}.csv
                S3-->>C: Pipe-delimited CSV
            end
            C->>C: Parse rows, keep stations with wave height
            C->>C: Strip hourly UUID for stable station ID
            C-->>A: Updated List<WaveLocation>
        end
    end

    A->>A: toGoogleMapFormat() (Jackson JSON, escape "</")
    A-->>H: WavePage ViewModel
    H-->>B: HTML (WavePage.hbs with inline SVG wave icons)
```

## HTTP Endpoints

| Method & Path | Purpose | Data Source |
|---|---|---|
| `GET /` | Renders the interactive Google Maps buoy map and table | `MetOfficeMarineClient` + `mapsApiKey` |
| `GET /data` | Returns JSON array of `WaveLocation` objects | `MetOfficeMarineClient` |
| `GET /api/location?lat=&lon=` | Reverse-geocodes coordinates (OpenAPI contract at `/api`) | Google Geocoding API (`geocodingApiKey`) |
| `GET /ping` | Health check (`pong`) | — |
| `GET /css/*`, `/*` | Static assets & Swagger UI (`/openapi/index.html`) | Classpath resources |

## Key Design Notes

- **No database required:** All marine observation data is fetched from the public AWS Open Data S3 bucket and cached in memory per hourly prefix (~15-minute TTL), retaining the last good snapshot if S3 is unavailable.
- **Zero Met Office credentials:** No `MET_OFFICE_API_KEY` or AWS SDK is needed; S3 is queried over plain HTTPS.
- **Two Google Maps keys:** `mapsApiKey` (HTTP-referrer restricted) is embedded in `WavePage.hbs` for the browser map; `geocodingApiKey` (no referrer restriction) is used server-side by `GoogleMapsClientApi`.
- **Attribution:** Data is British Crown copyright, the Met Office, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
