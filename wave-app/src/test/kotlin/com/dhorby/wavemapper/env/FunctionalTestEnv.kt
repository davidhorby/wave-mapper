package com.dhorby.wavemapper.env

import com.dhorby.wavemapper.data.TestData
import com.dhorby.wavemapper.port.MarineObservationsPort

open class FunctionalTestEnv {
    internal val marineObservationsFake: MarineObservationsPort =
        MarineObservationsPort { listOf(TestData.testWaveLocation) }

    internal val emptyMarineObservationsFake: MarineObservationsPort =
        MarineObservationsPort { emptyList() }
}
