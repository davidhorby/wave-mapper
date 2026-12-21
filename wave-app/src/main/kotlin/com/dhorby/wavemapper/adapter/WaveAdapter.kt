package com.dhorby.wavemapper.adapter

import com.dhorby.wavemapper.components.WavePage
import com.dhorby.wavemapper.datautils.toGoogleMapFormat
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.model.WaveLocation
import com.dhorby.wavemapper.port.MarineObservationsPort
import com.dhorby.wavemapper.port.WavePort
import com.dhorby.wavemapper.wavemapper.Constants.mapsApiKey
import org.http4k.template.ViewModel
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class WaveAdapter(
    val googleMapsClientApi: GoogleMapsClientApi,
    val marineObservationsPort: MarineObservationsPort,
) : WavePort {
    private val log: Logger = LoggerFactory.getLogger(WaveAdapter::class.java)

    override fun getWavePage(): ViewModel? {
        val theData: String = getWaveData().toGoogleMapFormat()
        return mapsApiKey.let { key ->
            try {
                WavePage(
                    waveData = theData,
                    mapsApiKey = key,
                    template = "/templates/WavePage",
                )
            } catch (e: Exception) {
                log.error("Failed to build wave page", e)
                null
            }
        }
    }

    override fun getWaveData(): List<WaveLocation> =
        marineObservationsPort
            .getWaveLocations()
            .filter { it.id.isNotEmpty() }

    override fun getLocationData(
        lat: Float,
        lon: Float,
    ): String = googleMapsClientApi.getLocationData(lat, lon)
}
