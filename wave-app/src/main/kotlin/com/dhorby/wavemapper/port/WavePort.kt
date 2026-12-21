package com.dhorby.wavemapper.port

import com.dhorby.wavemapper.model.WaveLocation
import org.http4k.template.ViewModel

interface WavePort {
    fun getWavePage(): ViewModel?

    fun getWaveData(): List<WaveLocation>

    fun getLocationData(
        lat: Float,
        lon: Float,
    ): String
}
