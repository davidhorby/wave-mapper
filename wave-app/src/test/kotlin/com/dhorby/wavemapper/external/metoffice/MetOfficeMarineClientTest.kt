package com.dhorby.wavemapper.external.metoffice

import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import org.http4k.core.ContentType
import org.http4k.core.HttpHandler
import org.http4k.core.Response
import org.http4k.core.Status
import org.http4k.core.with
import org.http4k.lens.Header.CONTENT_TYPE
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

class MetOfficeMarineClientTest {
    private class MutableClock(
        var current: Instant,
    ) : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: java.time.ZoneId?) = this

        override fun instant(): Instant = current
    }

    @Test
    fun `fetches latest prefix, parses all stations, and drops those without wave height`() {
        val fakeHandler = FakeMetOfficeS3Handler()
        val client =
            MetOfficeMarineClient(
                http = fakeHandler,
                baseUrl = "https://example.test/",
                cacheTtl = Duration.ofMinutes(15),
            )

        val locations = client.getWaveLocations()
        assertThat(locations.size, equalTo(1))
        assertThat(locations.single().id, equalTo("e1_buoy"))
        assertThat(locations.single().name, equalTo("E1 Buoy"))
    }

    @Test
    fun `tolerates individual station fetch failures`() {
        val fakeHandler =
            FakeMetOfficeS3Handler(
                statusByKeySuffix =
                    mapOf(
                        "l4_buoy_e23dfa0b-4c2d-4ccf-88ef-a7b59af93d89.csv" to Status.INTERNAL_SERVER_ERROR,
                        "alert_automatic_weather_station_6026bd7b-e1dd-4dc1-8f39-d9fbbe19f40f.csv" to Status.NOT_FOUND,
                    ),
            )
        val client =
            MetOfficeMarineClient(
                http = fakeHandler,
                baseUrl = "https://example.test/",
            )

        val locations = client.getWaveLocations()
        assertThat(locations.size, equalTo(1))
        assertThat(locations.single().id, equalTo("e1_buoy"))
    }

    @Test
    fun `caches results within ttl and skips csv downloads when prefix is unchanged`() {
        val clock = MutableClock(Instant.parse("2026-12-21T11:20:00Z"))
        val fakeHandler = FakeMetOfficeS3Handler()
        val client =
            MetOfficeMarineClient(
                http = fakeHandler,
                baseUrl = "https://example.test/",
                cacheTtl = Duration.ofMinutes(15),
                clock = clock,
            )

        // First call: 1 prefix listing + 1 station listing + 3 station CSVs = 5 requests
        assertThat(client.getWaveLocations().size, equalTo(1))
        assertThat(fakeHandler.requestCount.get(), equalTo(5))

        // Within TTL: 0 additional requests
        clock.current = clock.current.plus(Duration.ofMinutes(5))
        assertThat(client.getWaveLocations().size, equalTo(1))
        assertThat(fakeHandler.requestCount.get(), equalTo(5))

        // Past TTL with same prefix: 1 prefix listing only, no CSV re-downloads
        clock.current = clock.current.plus(Duration.ofMinutes(15))
        assertThat(client.getWaveLocations().size, equalTo(1))
        assertThat(fakeHandler.requestCount.get(), equalTo(6))
    }

    @Test
    fun `retains last good cached result when S3 returns errors`() {
        val clock = MutableClock(Instant.parse("2026-12-21T11:20:00Z"))
        val fakeHandler = FakeMetOfficeS3Handler()
        var fail = false
        val flakyHttp: HttpHandler = { req ->
            if (fail) Response(Status.SERVICE_UNAVAILABLE) else fakeHandler(req)
        }
        val client =
            MetOfficeMarineClient(
                http = flakyHttp,
                baseUrl = "https://example.test/",
                cacheTtl = Duration.ofMinutes(15),
                clock = clock,
            )

        assertThat(client.getWaveLocations().size, equalTo(1))

        fail = true
        clock.current = clock.current.plus(Duration.ofMinutes(20))
        val fallback = client.getWaveLocations()
        assertThat(fallback.size, equalTo(1))
        assertThat(fallback.single().id, equalTo("e1_buoy"))
    }

    @Test
    fun `follows continuation token when prefix listing is truncated`() {
        val pageCalls = AtomicInteger(0)
        val e1Csv = FakeMetOfficeS3Handler.resourceText("/wavedata/e1_buoy_sample.csv")
        val handler: HttpHandler = { req ->
            val query = req.uri.query
            when {
                query.contains("delimiter=") && !query.contains("continuation-token=") -> {
                    pageCalls.incrementAndGet()
                    Response(Status.OK)
                        .with(CONTENT_TYPE of ContentType.APPLICATION_XML)
                        .body(
                            """
                            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                                <IsTruncated>true</IsTruncated>
                                <NextContinuationToken>page2</NextContinuationToken>
                                <CommonPrefixes><Prefix>202612211015_202612210900_202612210959/</Prefix></CommonPrefixes>
                            </ListBucketResult>
                            """.trimIndent(),
                        )
                }
                query.contains("continuation-token=page2") -> {
                    pageCalls.incrementAndGet()
                    Response(Status.OK)
                        .with(CONTENT_TYPE of ContentType.APPLICATION_XML)
                        .body(
                            """
                            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                                <IsTruncated>false</IsTruncated>
                                <CommonPrefixes><Prefix>202612211215_202612211100_202612211159/</Prefix></CommonPrefixes>
                            </ListBucketResult>
                            """.trimIndent(),
                        )
                }
                query.contains("prefix=202612211215_202612211100_202612211159%2F") ->
                    Response(Status.OK)
                        .with(CONTENT_TYPE of ContentType.APPLICATION_XML)
                        .body(
                            """
                            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                                <IsTruncated>false</IsTruncated>
                                <Contents><Key>202612211215_202612211100_202612211159/e1_buoy_11111111-1111-1111-1111-111111111111.csv</Key></Contents>
                            </ListBucketResult>
                            """.trimIndent(),
                        )
                req.uri.path.endsWith(".csv") ->
                    Response(Status.OK).body(e1Csv)
                else -> Response(Status.NOT_FOUND)
            }
        }
        val client = MetOfficeMarineClient(http = handler, baseUrl = "https://example.test/")
        val locations = client.getWaveLocations()
        assertThat(pageCalls.get(), equalTo(2))
        assertThat(locations.single().id, equalTo("e1_buoy"))
    }
}
