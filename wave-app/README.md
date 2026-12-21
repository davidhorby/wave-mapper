# Wave Mapper App (`wave-app`)

An http4k web application that plots live Met Office marine wave buoy observations on Google Maps.

## Marine Observation Data Source

Wave and wind observations come from [Met Office UK Marine Observations on AWS Open Data](https://registry.opendata.aws/met-office-uk-marine-observations) (`https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/`). No API key or AWS account is required.

> Contains British Crown copyright data, the Met Office, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

## Prerequisites

- **Java 21** (Kotlin 2.0.21 does not support JDK 26). On macOS with IntelliJ IDEA installed, you can use its bundled JBR:
  ```bash
  export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
  ```
- **Google Cloud CLI (`gcloud`)** for Secret Manager and App Engine deployment.

## Running Locally

### 1. Run the app (no database/emulator needed)

From the repo root (`wave-mapper/`):

```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY="$(gcloud secrets versions access latest --secret=mapsApiKey --project=ten-percent-time-481709)" \
  GEOCODING_API_KEY="$(gcloud secrets versions access latest --secret=geocodingApiKey --project=ten-percent-time-481709)" \
  ./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:run
```

Or build and run the fat jar directly:
```bash
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY="$(gcloud secrets versions access latest --secret=mapsApiKey --project=ten-percent-time-481709)" \
  GEOCODING_API_KEY="$(gcloud secrets versions access latest --secret=geocodingApiKey --project=ten-percent-time-481709)" \
  "$JAVA_HOME/bin/java" -jar ./wave-app/build/libs/wave-app-all.jar
```

### 2. Quick smoke test

```bash
curl -sS -w "\nHTTP %{http_code}\n" http://localhost:8080/ping
curl -sS -w "\nHTTP %{http_code}\n" http://localhost:8080/data | head -c 500
curl -sS -o /dev/null -w "HTTP %{http_code}\n" http://localhost:8080/
```

## Deploying to Google App Engine

```bash
gcloud auth login --update-adc
gcloud config set project ten-percent-time-481709
gcloud config set functions/region europe-west2
```

Build and deploy:
```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar
gcloud app deploy ./wave-app/build/libs/wave-app-all.jar --appyaml=./wave-app/src/main/appengine/app.yaml
```

Logs and browser:
```bash
gcloud app logs tail -s default
gcloud app browse
```

## API Docs (Swagger / OpenAPI)

- OpenAPI contract: `http://localhost:8080/api`
- Swagger UI: `http://localhost:8080/openapi/index.html`
