package com.dhorby.wavemapper.functional.handlers

import com.dhorby.gcloud.external.junit.DataStoreExtension
import com.dhorby.wavemapper.adapter.StorageAdapter
import com.dhorby.wavemapper.adapter.WaveAdapter
import com.dhorby.wavemapper.env.FunctionalTestEnv
import com.dhorby.wavemapper.external.google.FakeGoogleMapsHandler
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.handlers.WaveHandlers
import com.dhorby.wavemapper.storage.DataStoreClient
import com.google.cloud.datastore.Datastore
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.http4k.core.Method
import org.http4k.core.Request
import org.http4k.core.Status
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(DataStoreExtension::class)
internal class WaveHandlersTest : FunctionalTestEnv() {
    @Test
    fun `returns OK with empty marine observations`(datastore: Datastore) {
        val dataStoreClient = DataStoreClient(datastore = datastore)
        val storageAdapter = StorageAdapter(dataStoreClient, emptyMarineObservationsFake)
        val wavePage =
            WaveHandlers(
                wavePort =
                    WaveAdapter(
                        storageAdapter = storageAdapter,
                        googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                        marineObservationsPort = emptyMarineObservationsFake,
                    ),
            ).getWavePage()
        val response = wavePage(Request(Method.GET, "/"))
        assertThat(response.status, equalTo(Status.OK))
    }
}
