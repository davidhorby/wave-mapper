package com.dhorby.wavemapper.model

data class WaveLocation(
    val id: String,
    val name: String,
    val geoLocation: GeoLocation,
    val waveDataReadings: List<WaveDataReading>,
)
