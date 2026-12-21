package com.dhorby.wavemapper.model

interface Location {
    val id: String
    val name: String
    val geoLocation: GeoLocation
    val waveDataReadings: List<WaveDataReading>?
}
