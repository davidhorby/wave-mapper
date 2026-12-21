package com.dhorby.wavemapper.datautils

import com.dhorby.wavemapper.model.WaveLocation
import com.dhorby.wavemapper.wavemapper.mapWaveHeightToIcon
import com.fasterxml.jackson.databind.ObjectMapper

private val mapJsonMapper = ObjectMapper()

fun List<WaveLocation>.toGoogleMapFormat(): String {
    val header = listOf("Lat", "Long", "Name", "Marker")
    val rows =
        this.map { location ->
            val reading = location.waveDataReadings.firstOrNull()
            val waveHeight: Float = reading?.waveHeight ?: 0F
            val windSpeed = reading?.windSpeed ?: 0
            val windDirection = reading?.windDirection ?: ""
            listOf(
                location.geoLocation.lat,
                location.geoLocation.lon,
                "${location.name}  ${waveHeight}m ${windSpeed}km $windDirection",
                waveHeight.mapWaveHeightToIcon(),
            )
        }
    return mapJsonMapper
        .writeValueAsString(listOf(header) + rows)
        .replace("</", "<\\/")
}
