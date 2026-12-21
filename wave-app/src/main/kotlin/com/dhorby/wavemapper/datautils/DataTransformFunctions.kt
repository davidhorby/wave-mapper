package com.dhorby.wavemapper.datautils

import com.dhorby.wavemapper.model.Location
import com.dhorby.wavemapper.wavemapper.mapWaveHeightToIcon

fun List<Location>.toGoogleMapFormat(): String {
    val header = "['Lat', 'Long', 'Name', 'Marker'],"
    val rows =
        this.map { location ->
            val waveHeight: Float = location.waveDataReadings?.firstOrNull()?.waveHeight ?: 0F
            val windSpeed = location.waveDataReadings?.firstOrNull()?.windSpeed ?: 0F
            val windDirection = location.waveDataReadings?.firstOrNull()?.windDirection ?: ""
            "[${location.geoLocation.lat},${location.geoLocation.lon},'${location.name}  ${waveHeight}m ${windSpeed}km $windDirection', '${waveHeight.mapWaveHeightToIcon()}']"
        }
    return header + rows.joinToString(",")
}
