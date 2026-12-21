package com.dhorby.wavemapper.model

data class WaveLocation(
    override val id: String,
    override val name: String,
    override val geoLocation: GeoLocation,
    override val waveDataReadings: List<WaveDataReading>,
) : Location
