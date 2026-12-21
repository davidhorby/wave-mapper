package com.dhorby.wavemapper.functional.handlers

import com.dhorby.wavemapper.adapter.WaveAdapter
import com.dhorby.wavemapper.env.FunctionalTestEnv
import com.dhorby.wavemapper.external.google.FakeGoogleMapsHandler
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.handlers.WaveHandlers
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.containsSubstring
import com.natpryce.hamkrest.equalTo
import org.http4k.core.Method
import org.http4k.core.Request
import org.http4k.core.Status
import org.junit.jupiter.api.Test

internal class WaveHandlersTest : FunctionalTestEnv() {
    @Test
    fun `returns OK with empty marine observations`() {
        val wavePage =
            WaveHandlers(
                wavePort =
                    WaveAdapter(
                        googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                        marineObservationsPort = emptyMarineObservationsFake,
                    ),
            ).getWavePage()
        val response = wavePage(Request(Method.GET, "/"))
        assertThat(response.status, equalTo(Status.OK))
        assertThat(response.bodyString(), containsSubstring("CC BY-SA 4.0"))
    }
}
