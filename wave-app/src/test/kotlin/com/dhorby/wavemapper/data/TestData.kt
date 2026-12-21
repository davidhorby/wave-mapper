package com.dhorby.wavemapper.data

import com.dhorby.wavemapper.model.GeoLocation
import com.dhorby.wavemapper.model.WaveDataReading
import com.dhorby.wavemapper.model.WaveLocation
import java.time.LocalDate

object TestData {
    val siteId = "12345"
    val siteName = "TestSite"

    val validWaveData = WaveDataReading(LocalDate.now(), 2.1F, 23, "SSW")

    val testWaveLocation =
        WaveLocation(
            id = siteId,
            name = siteName,
            geoLocation = GeoLocation(lat = -13.34, lon = 45.00),
            waveDataReadings = listOf(validWaveData),
        )
    val testWaveLocationWithNoData =
        WaveLocation(
            id = siteId,
            name = siteName,
            geoLocation = GeoLocation(lat = -13.34, lon = 45.00),
            waveDataReadings = emptyList(),
        )
}
