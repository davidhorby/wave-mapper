![image](https://github.com/davidhorby/wave-mapper/assets/16700900/39f9e5b9-ea97-49dc-b266-2585339676c5)

## Marine Observation Data Source

Wave and wind observations come from [Met Office UK Marine Observations on AWS Open Data](https://registry.opendata.aws/met-office-uk-marine-observations) (`https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/`). No API key or AWS account is required.

> Contains British Crown copyright data, the Met Office, licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).

## Prerequisites

Java JDK 25 - note that we do not use the Oracle JDK.

It is easiest to manage the JDK by using SDKMAN!

- Install [SDKMAN!](https://sdkman.io/install)
```bash
sdk install java 21.0.8-librca
````
```bash
sdk use java 21.0.8-librca
````
```bash
vi ~/.sdkman/etc/config
````
    - ensure this line exists in that file: `sdkman_auto_env=true`

Open new terminal. When you cd into a directory with an appropriate `.sdkmanrc` file, sdkman will set the appropriate jdk for you.


### Setup Application Default Credentials (ADC)
```bash
gcloud auth login --update-adc
```
# Check it is the correct project
```bash
gcloud config get-value project
```
# Set the project
```bash
gcloud config set project ten-percent-time-481709
```
# Set the region
```bash
gcloud config set functions/region europe-west2
```
## Install cloud datastore emulator
```bash
gcloud components install cloud-datastore-emulator
```
```bash
gcloud beta emulators datastore start --data-dir=./.datastore-localdb
```
```bash
export DATASTORE_EMULATOR_HOST=localhost:8081
```
To run the datastore emulator in docker
```bash
docker compose -f docker-compose-datastore.yml up
```



### Automatically set the environment variable
```bash
gcloud beta emulators datastore env-init
```
will result in 

export DATASTORE_DATASET=ten-percent-time-481709
export DATASTORE_EMULATOR_HOST=localhost:8081
export DATASTORE_EMULATOR_HOST_PATH=localhost:8081/datastore
export DATASTORE_HOST=http://localhost:8081
export DATASTORE_PROJECT_ID=ten-percent-time-481709


[//]: # ($&#40;gcloud beta emulators datastore env-init&#41;)

## Build and deploy the wave application

### Build the deployable jar
```bash
./gradlew wave-app:clean wave-app:shadowJar
```

### Deploy the app
```bash
gcloud app deploy ./wave-app/build/libs/wave-app.jar --appyaml=./wave-app/app.yaml
```

### Stream logs from the command line by running
```bash
gcloud app logs tail -s default
```

### View application in the web browser run
```bash
gcloud app browse
```

### Build the cloud function jar
```bash
./gradlew wave-app:clean wave-app:shadowJar
```

### Deploy the cloud function jar
```bash
gcloud app deploy ./wave-app/build/libs/wave-app.jar
```

### Run the app
```bash
./gradlew run
```
The goto http://localhost:8080/
