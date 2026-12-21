package com.dhorby.wavemapper.adapter

import com.dhorby.wavemapper.model.Location
import com.dhorby.wavemapper.port.MarineObservationsPort
import com.dhorby.wavemapper.port.WaveDataPort

class WaveDataAdapter(
    private val marineObservationsPort: MarineObservationsPort,
) : WaveDataPort {
    override fun getAllWaveData(): List<Location> =
        marineObservationsPort
            .getWaveLocations()
            .filter { location -> location.id.isNotEmpty() }
}
