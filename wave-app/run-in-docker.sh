export MAPS_API_KEY=`gcloud secrets versions access latest --secret="mapsApiKey"`
export GEOCODING_API_KEY=`gcloud secrets versions access latest --secret="geocodingApiKey"`
docker-compose up
