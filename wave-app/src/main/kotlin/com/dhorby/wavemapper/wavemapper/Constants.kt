package com.dhorby.wavemapper.wavemapper

import com.dhorby.wavemapper.secrets.AccessSecretVersion
import com.dhorby.wavemapper.wavemapper.EnvSettings.GEOCODING_API_KEY
import com.dhorby.wavemapper.wavemapper.EnvSettings.MAPS_API_KEY

object Constants {
    val mapsApiKey: String =
        if (!EnvSettings.RUN_WITH_LOCAL_KEYS) {
            AccessSecretVersion.accessSecretVersion("mapsApiKey") ?: throw Exception("Invalid Maps API key")
        } else {
            MAPS_API_KEY
        }
    val geocodingApiKey: String =
        if (!EnvSettings.RUN_WITH_LOCAL_KEYS) {
            AccessSecretVersion.accessSecretVersion("geocodingApiKey") ?: throw Exception("Invalid Geocoding API key")
        } else {
            GEOCODING_API_KEY
        }

    const val MET_OFFICE_S3_BASE_URL =
        "https://met-office-marine-observations-data.s3.eu-west-2.amazonaws.com/"
    const val NDBC_LATEST_OBS_URL =
        "https://www.ndbc.noaa.gov/data/latest_obs/latest_obs.txt"
    const val NDBC_ACTIVE_STATIONS_URL =
        "https://www.ndbc.noaa.gov/activestations.xml"
    const val IRISH_MARINE_IWB_URL =
        "https://erddap.marine.ie/erddap/tabledap/IWBNetwork.csv" +
            "?time,station_id,latitude,longitude,WaveHeight,WindSpeed,WindDirection&time>=now-3hours"
}
