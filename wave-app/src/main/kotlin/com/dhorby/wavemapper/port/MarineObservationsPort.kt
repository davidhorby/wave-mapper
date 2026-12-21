package com.dhorby.wavemapper.port

import com.dhorby.wavemapper.model.WaveLocation

fun interface MarineObservationsPort {
    fun getWaveLocations(): List<WaveLocation>
}
