package com.dhorby.wavemapper.adapter

import com.dhorby.gcloud.external.junit.DataStoreExtension
import com.dhorby.wavemapper.external.google.FakeGoogleMapsHandler
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.external.metoffice.FakeMetOfficeS3Handler
import com.dhorby.wavemapper.external.metoffice.MetOfficeMarineClient
import com.dhorby.wavemapper.model.GeoLocation
import com.dhorby.wavemapper.model.Location
import com.dhorby.wavemapper.model.PieceLocation
import com.dhorby.wavemapper.model.PieceType
import com.dhorby.wavemapper.storage.DataStoreClient
import com.google.cloud.datastore.Datastore
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.present
import org.http4k.template.ViewModel
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(DataStoreExtension::class)
class WaveAdapterTest {
    val pieceLocation =
        PieceLocation(
            id = "test",
            name = "test piece",
            geoLocation = GeoLocation(-0.34, 45.03),
            pieceType = PieceType.BOAT,
        )

    private fun marineClient() =
        MetOfficeMarineClient(
            http = FakeMetOfficeS3Handler(),
            baseUrl = "https://example.test/",
        )

    @Test
    fun `wave page should be present`(datastore: Datastore) {
        val marinePort = marineClient()
        val storageAdapter = StorageAdapter(DataStoreClient(datastore), marinePort)
        val waveAdapter =
            WaveAdapter(
                storageAdapter = storageAdapter,
                googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                marineObservationsPort = marinePort,
            )
        storageAdapter.add(pieceLocation)
        val wavePage: ViewModel? = waveAdapter.getWavePage()
        assertThat(wavePage, present())
    }

    @Test
    fun `wave data should be present`(datastore: Datastore) {
        val marinePort = marineClient()
        val storageAdapter = StorageAdapter(DataStoreClient(datastore), marinePort)
        val waveAdapter =
            WaveAdapter(
                storageAdapter = storageAdapter,
                googleMapsClientApi = GoogleMapsClientApi(FakeGoogleMapsHandler()),
                marineObservationsPort = marinePort,
            )
        storageAdapter.add(pieceLocation)
        val waveData: MutableList<Location> = waveAdapter.getWaveData()
        assertThat(waveData.size, equalTo(1))
        assertThat(waveData.single().id, equalTo("e1_buoy"))
    }
}
