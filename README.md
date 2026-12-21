![image](https://github.com/davidhorby/wave-mapper/assets/16700900/39f9e5b9-ea97-49dc-b266-2585339676c5)

# wave-mapper

A lightweight http4k web app that displays live Met Office marine wave buoy observations on Google Maps.

## Marine Observation Data Source

Wave and wind observations come from [Met Office UK Marine Observations on AWS Open Data](https://registry.opendata.aws/met-office-uk-marine-observations) (`https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/`). No API key or AWS account is required.

> Contains British Crown copyright data, the Met Office, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

## Prerequisites

- **Java 21** (Kotlin 2.0.21 does not support JDK 26). On macOS with IntelliJ IDEA installed:
  ```bash
  export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
  ```
- **Google Cloud CLI (`gcloud`)** for Secret Manager and App Engine deployment.

## Running Locally

No database or emulator is required:

```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY="$(gcloud secrets versions access latest --secret=mapsApiKey --project=ten-percent-time-481709)" \
  GEOCODING_API_KEY="$(gcloud secrets versions access latest --secret=geocodingApiKey --project=ten-percent-time-481709)" \
  ./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:run
```

Then open `http://localhost:8080/`.

## Build, Test & Deploy

```bash
# Run unit tests & lint
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:ktlintCheck :wave-app:test

# Build deployable fat jar
./gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar

# Deploy to App Engine (ten-percent-time-481709, europe-west2)
gcloud config set project ten-percent-time-481709
gcloud app deploy ./wave-app/build/libs/wave-app-all.jar --appyaml=./wave-app/src/main/appengine/app.yaml
```

See [`wave-app/README.md`](wave-app/README.md) for smoke tests and additional details.
