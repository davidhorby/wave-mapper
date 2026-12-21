package com.dhorby.wavemapper.external.metoffice

import org.http4k.chaos.ChaoticHttpHandler
import org.http4k.core.ContentType
import org.http4k.core.HttpHandler
import org.http4k.core.Response
import org.http4k.core.Status
import org.http4k.core.with
import org.http4k.lens.Header.CONTENT_TYPE
import java.util.concurrent.atomic.AtomicInteger

class FakeMetOfficeS3Handler(
    private val prefixXml: String = resourceText("/wavedata/s3-prefixes.xml"),
    private val stationKeysXml: String = resourceText("/wavedata/s3-station-keys.xml"),
    private val csvByKeySuffix: Map<String, String> =
        mapOf(
            "e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv" to resourceText("/wavedata/e1_buoy_sample.csv"),
            "l4_buoy_e23dfa0b-4c2d-4ccf-88ef-a7b59af93d89.csv" to resourceText("/wavedata/l4_buoy_missing_wave.csv"),
            "alert_automatic_weather_station_6026bd7b-e1dd-4dc1-8f39-d9fbbe19f40f.csv" to
                resourceText("/wavedata/l4_buoy_missing_wave.csv"),
        ),
    private val statusByKeySuffix: Map<String, Status> = emptyMap(),
) : ChaoticHttpHandler() {
    val requestCount = AtomicInteger(0)

    override val app: HttpHandler = { request ->
        requestCount.incrementAndGet()
        val query = request.uri.query
        val path = request.uri.path
        when {
            query.contains("delimiter=") ->
                Response(Status.OK)
                    .with(CONTENT_TYPE of ContentType.APPLICATION_XML)
                    .body(prefixXml)
            query.contains("prefix=") ->
                Response(Status.OK)
                    .with(CONTENT_TYPE of ContentType.APPLICATION_XML)
                    .body(stationKeysXml)
            else -> {
                val matchingStatus = statusByKeySuffix.entries.firstOrNull { path.endsWith(it.key) }?.value
                val matchingCsv = csvByKeySuffix.entries.firstOrNull { path.endsWith(it.key) }?.value
                when {
                    matchingStatus != null -> Response(matchingStatus)
                    matchingCsv != null ->
                        Response(Status.OK)
                            .with(CONTENT_TYPE of ContentType.TEXT_PLAIN)
                            .body(matchingCsv)
                    else -> Response(Status.NOT_FOUND)
                }
            }
        }
    }

    companion object {
        fun resourceText(path: String): String =
            FakeMetOfficeS3Handler::class.java.getResource(path)?.readText()
                ?: error("Missing test resource: $path")
    }
}
