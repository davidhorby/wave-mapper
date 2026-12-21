package com.dhorby.wavemapper.adapter

import com.dhorby.wavemapper.data.TestData.siteId
import com.dhorby.wavemapper.data.TestData.siteName
import com.dhorby.wavemapper.datautils.toGoogleMapFormat
import com.dhorby.wavemapper.env.FunctionalTestEnv
import com.dhorby.wavemapper.model.Location
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class WaveDataAdapterTest : FunctionalTestEnv() {
    val waveDataAdapter = WaveDataAdapter(marineObservationsFake)

    @Test
    fun `should be able to get all wave data`() {
        val allWaveData: List<Location> = waveDataAdapter.getAllWaveData()
        assertThat(allWaveData.size, equalTo(1))
        val testStation = allWaveData.first { it.id == siteId }
        assertThat(testStation.name, equalTo(siteName))
    }

    @Test
    fun `should return empty list when no marine observations exist`() {
        val emptyAdapter = WaveDataAdapter(emptyMarineObservationsFake)
        assertThat(emptyAdapter.getAllWaveData(), equalTo(emptyList()))
    }

    @Test
    fun `verify google format wave data`() {
        val expectedResult = "['Lat', 'Long', 'Name', 'Marker'],[-13.34,45.0,'TestSite  2.1m 23km SSW', 'big']"
        val allWaveData: String = waveDataAdapter.getAllWaveData().toGoogleMapFormat()
        assertThat(allWaveData, equalTo(expectedResult))
    }
}
