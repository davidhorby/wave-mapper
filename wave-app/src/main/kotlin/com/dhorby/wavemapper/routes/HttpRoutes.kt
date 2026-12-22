package com.dhorby.wavemapper.routes

import com.dhorby.wavemapper.adapter.WaveAdapter
import com.dhorby.wavemapper.external.google.GoogleMapsClientApi
import com.dhorby.wavemapper.external.irishmarine.IrishMarineClient
import com.dhorby.wavemapper.external.metoffice.MetOfficeMarineClient
import com.dhorby.wavemapper.external.ndbc.NdbcMarineClient
import com.dhorby.wavemapper.handlers.WaveHandlers
import com.dhorby.wavemapper.handlers.withEvents
import com.dhorby.wavemapper.port.CompositeMarineObservationsPort
import com.dhorby.wavemapper.port.MarineObservationsPort
import com.dhorby.wavemapper.wavemapper.EnvSettings
import org.http4k.client.ApacheClient
import org.http4k.contract.contract
import org.http4k.contract.meta
import org.http4k.contract.openapi.ApiInfo
import org.http4k.contract.openapi.v3.OpenApi3
import org.http4k.core.HttpHandler
import org.http4k.core.Method
import org.http4k.core.Response
import org.http4k.core.Status
import org.http4k.events.Event
import org.http4k.format.Jackson
import org.http4k.lens.Query
import org.http4k.lens.float
import org.http4k.routing.ResourceLoader
import org.http4k.routing.bind
import org.http4k.routing.routes
import org.http4k.routing.static

object HttpRoutes {
    val latQuery = Query.float().required("lat")
    val lonQuery = Query.float().required("lon")

    operator fun invoke(
        events: (Event) -> Unit,
        apacheHandler: HttpHandler = ApacheClient(),
        marineObservationsPort: MarineObservationsPort = defaultMarineObservationsPort(apacheHandler),
    ): HttpHandler {
        val waveHandlers =
            WaveHandlers(
                wavePort =
                    WaveAdapter(
                        googleMapsClientApi = GoogleMapsClientApi(apacheHandler),
                        marineObservationsPort = marineObservationsPort,
                    ),
            )

        return routes(
            "/ping" bind Method.GET to {
                Response(Status.OK).body("pong")
            },
            "/" bind Method.GET to waveHandlers.getWavePage(),
            "/data" bind Method.GET to waveHandlers.getWaveData(),
            "/css" bind
                static(
                    ResourceLoader.Classpath("/css"),
                ),
            "/api" bind
                contract {
                    renderer = OpenApi3(ApiInfo("Wave Mapper API", "v1.0"), Jackson)
                    routes += "/location" meta {
                        summary = "Get location data from Google API for co-ordinates"
                        queries += latQuery
                        queries += lonQuery
                    } bindContract Method.GET to waveHandlers.getLocationData()
                },
            static(ResourceLoader.Classpath("public")),
        ).withEvents(events)
    }

    private fun defaultMarineObservationsPort(
        apacheHandler: HttpHandler,
        enableIrishMarine: Boolean = EnvSettings.ENABLE_IRISH_MARINE,
        enableNdbc: Boolean = EnvSettings.ENABLE_NDBC,
    ): MarineObservationsPort {
        val sources =
            buildList {
                add(MetOfficeMarineClient(apacheHandler))
                if (enableIrishMarine) {
                    add(IrishMarineClient(apacheHandler))
                }
                if (enableNdbc) {
                    add(NdbcMarineClient(apacheHandler))
                }
            }
        return CompositeMarineObservationsPort(sources)
    }
}
