package com.dhorby.wavemapper.adapter

import com.dhorby.wavemapper.external.google.FakeGoogleMapsHandler
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.external.metoffice.FakeMetOfficeS3Handler
import com.dhorby.wavemapper.external.metoffice.MetOfficeMarineClient
import com.dhorby.wavemapper.model.WaveLocation
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.present
import org.http4k.template.ViewModel
import org.junit.jupiter.api.Test

class WaveAdapterTest {
    private fun marineClient() =
        MetOfficeMarineClient(
            http = FakeMetOfficeS3Handler(),
            baseUrl = "https://example.test/",
        )

    @Test
    fun `wave page should be present`() {
        val waveAdapter =
            WaveAdapter(
                googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                marineObservationsPort = marineClient(),
            )
        val wavePage: ViewModel? = waveAdapter.getWavePage()
        assertThat(wavePage, present())
    }

    @Test
    fun `wave data should be present`() {
        val waveAdapter =
            WaveAdapter(
                googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                marineObservationsPort = marineClient(),
            )
        val waveData: List<WaveLocation> = waveAdapter.getWaveData()
        assertThat(waveData.size, equalTo(1))
        assertThat(waveData.single().id, equalTo("e1_buoy"))
    }
}
