package com.dhorby.wavemapper.datautils

import com.dhorby.wavemapper.data.TestData
import com.dhorby.wavemapper.env.FunctionalTestEnv
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.junit.jupiter.api.Test

class WaveDataFormatTest : FunctionalTestEnv() {
    @Test
    fun `formats wave location list as safe json for google maps`() {
        val expectedResult = """[["Lat","Long","Name","Marker"],[-13.34,45.0,"TestSite  2.1m 23km SSW","big"]]"""
        assertThat(listOf(TestData.testWaveLocation).toGoogleMapFormat(), equalTo(expectedResult))
    }

    @Test
    fun `safely serializes station names with apostrophes and script tags`() {
        val buoy = TestData.testWaveLocation.copy(name = "O'Brien's </script> Buoy")
        val json = listOf(buoy).toGoogleMapFormat()
        assertThat(json, containsSubstring(""""O'Brien's <\/script> Buoy"""))
    }
}
