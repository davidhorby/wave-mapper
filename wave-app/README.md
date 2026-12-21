# Wave Mapper App (`wave-app`)

An http4k web application that plots real-world Met Office marine wave observations alongside race game pieces (boats, sharks, pirates) on Google Maps.

## Marine Observation Data Source

Wave and wind observations come from [Met Office UK Marine Observations on AWS Open Data](https://registry.opendata.aws/met-office-uk-marine-observations) (`https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/`). No API key or AWS account is required.

> Contains British Crown copyright data, the Met Office, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

## Prerequisites

- **Java 21** (Kotlin 2.0.21 does not support JDK 26). On macOS with IntelliJ IDEA installed, you can use its bundled JBR:
  ```bash
  export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
  ```
- **Google Cloud CLI (`gcloud`)** for Datastore emulator, Secret Manager, and App Engine deployment.
- **Docker** (optional, for running the Datastore emulator in a container).

## Running Locally

### 1. Start the local Datastore emulator

Using `gcloud`:
```bash
gcloud beta emulators datastore start --no-store-on-disk --host-port=localhost:8081
```

Or using Docker (from the repo root, no `docker compose` plugin required):
```bash
docker run --rm -it \
  -p 8081:8081 \
  -v "$PWD:/root/code/wave-mapper" \
  -w /root/code/wave-mapper \
  google/cloud-sdk ./bin/start-datastore-local.sh
```

### 2. Run the app

With local environment variables (no `MET_OFFICE_API_KEY` needed):

```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY="your-maps-key" \
  GEOCODING_API_KEY="your-geocoding-key" \
  DATASTORE_EMULATOR_HOST=localhost:8081 \
  ../gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:run
```

Or build and run the fat jar directly:
```bash
../gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar
RUN_WITH_LOCAL_KEYS=true \
  MAPS_API_KEY="your-maps-key" \
  GEOCODING_API_KEY="your-geocoding-key" \
  DATASTORE_EMULATOR_HOST=localhost:8081 \
  "$JAVA_HOME/bin/java" -jar ./build/libs/wave-app-all.jar
```

### 3. Quick smoke test

```bash
curl -sS -w "\nHTTP %{http_code}\n" http://localhost:8080/ping
curl -sS -w "\nHTTP %{http_code}\n" http://localhost:8080/data | head -c 500
curl -sS -o /dev/null -w "HTTP %{http_code}\n" http://localhost:8080/
```

### Run in Docker

```bash
./run-in-docker.sh
```

## Deploying to Google App Engine

### Setup Application Default Credentials (ADC)

```bash
gcloud auth login --update-adc
gcloud config get-value project
gcloud config set project ten-percent-time-481709
gcloud config set functions/region europe-west2
```

### Build the deployable jar

```bash
export JAVA_HOME="/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
../gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:shadowJar
```

### Deploy using Gradle

```bash
../gradlew -Dorg.gradle.java.home="$JAVA_HOME" :wave-app:appengineDeploy
```

### Deploy using `gcloud` CLI

```bash
gcloud app deploy ./build/libs/wave-app-all.jar --appyaml=./src/main/appengine/app.yaml
```

### Logs & monitoring

```bash
gcloud app logs tail -s default
gcloud app browse
```

### Debugging

```bash
gcloud app --project ten-percent-time-481709 instances disable-debug
```

## API Docs (Swagger / OpenAPI)

- OpenAPI contract: `http://localhost:8080/api`
- Swagger UI: `http://localhost:8080/openapi/index.html`
