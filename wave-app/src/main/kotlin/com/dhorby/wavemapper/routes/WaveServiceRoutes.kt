package com.dhorby.wavemapper.routes

import com.dhorby.wavemapper.adapter.StorageAdapter
import com.dhorby.wavemapper.endpoints.ws.RaceActionsEndpoints
import com.dhorby.wavemapper.external.metoffice.MetOfficeMarineClient
import com.dhorby.wavemapper.storage.DataStoreClient
import org.http4k.client.ApacheClient
import org.http4k.events.Event
import org.http4k.server.PolyHandler

object WaveServiceRoutes {
    operator fun invoke(
        dataStoreClient: DataStoreClient,
        events: (Event) -> Unit,
    ): PolyHandler {
        val apacheHandler = ApacheClient()
        val marineObservationsPort = MetOfficeMarineClient(apacheHandler)
        val storageAdapter = StorageAdapter(dataStoreClient, marineObservationsPort)
        val raceActionsEndpoints = RaceActionsEndpoints(storageAdapter)
        return PolyHandler(
            HttpRoutes(dataStoreClient, events, apacheHandler, marineObservationsPort),
            WsRoutes(
                storagePort = storageAdapter,
                events = events,
                raceActionsEndpoints = raceActionsEndpoints,
            ),
        )
    }
}
