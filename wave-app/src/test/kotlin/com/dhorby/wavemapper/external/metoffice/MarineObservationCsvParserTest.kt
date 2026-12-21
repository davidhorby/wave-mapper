package com.dhorby.wavemapper.external.metoffice

import com.natpryce.hamkrest.absent
import com.natpryce.hamkrest.assertion.assertThat
import com.natpryce.hamkrest.equalTo
import com.natpryce.hamkrest.present
import org.junit.jupiter.api.Test
import java.time.LocalDate

class MarineObservationCsvParserTest {
    private val e1Csv = FakeMetOfficeS3Handler.resourceText("/wavedata/e1_buoy_sample.csv")
    private val l4MissingCsv = FakeMetOfficeS3Handler.resourceText("/wavedata/l4_buoy_missing_wave.csv")

    @Test
    fun `parses prefix list and handles truncation`() {
        val xml =
            """
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                <IsTruncated>true</IsTruncated>
                <NextContinuationToken>tok-123</NextContinuationToken>
                <CommonPrefixes><Prefix>202612211015_202612210900_202612210959/</Prefix></CommonPrefixes>
            </ListBucketResult>
            """.trimIndent()
        val result = MarineObservationCsvParser.parsePrefixList(xml)
        assertThat(result.items, equalTo(listOf("202612211015_202612210900_202612210959/")))
        assertThat(result.nextContinuationToken, equalTo("tok-123"))
    }

    @Test
    fun `parses station keys xml and filters non-csv entries`() {
        val xml =
            """
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                <IsTruncated>false</IsTruncated>
                <Contents><Key>202612211115/e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv</Key></Contents>
                <Contents><Key>202612211115/readme.txt</Key></Contents>
            </ListBucketResult>
            """.trimIndent()
        val result = MarineObservationCsvParser.parseStationKeys(xml)
        assertThat(result.items, equalTo(listOf("202612211115/e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv")))
        assertThat(result.nextContinuationToken, absent())
    }

    @Test
    fun `extracts stable station id by stripping trailing hourly uuid`() {
        assertThat(
            MarineObservationCsvParser.extractStationId(
                "202612211115_202612211000_202612211059/e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv",
            ),
            equalTo("e1_buoy"),
        )
        assertThat(
            MarineObservationCsvParser.extractStationId("202612211115/custom_station.csv"),
            equalTo("custom_station"),
        )
    }

    @Test
    fun `parses real e1 buoy csv with spectral wave height, speed conversion, and compass direction`() {
        val location =
            MarineObservationCsvParser.parseStationCsv(
                "202612211115_202612211000_202612211059/e1_buoy_329816df-e7f6-4b69-a00f-482aec9ec4d6.csv",
                e1Csv,
            )
        assertThat(location, present())
        assertThat(location!!.id, equalTo("e1_buoy"))
        assertThat(location.name, equalTo("E1 Buoy"))
        assertThat(location.geoLocation.lat, equalTo(50.04))
        assertThat(location.geoLocation.lon, equalTo(-4.37))
        val reading = location.waveDataReadings.single()
        assertThat(reading.date, equalTo(LocalDate.of(2026, 12, 21)))
        assertThat(reading.waveHeight, equalTo(2.0f))
        assertThat(reading.windSpeed, equalTo(40))
        assertThat(reading.windDirection, equalTo("SW"))
    }

    @Test
    fun `falls back to h_third when hm_0 is blank and accepts suspect qc records`() {
        val csv =
            """
            timestep|name|longitude|latitude|significant_wave_height_hm_0|significant_wave_height_h_third|significant_wave_height_h_third_qc|wind_speed_marine|wind_direction_marine
            2026-12-21T10:00:00Z|K2 Buoy|-13.29|51.05||4.6|{"suspect": []}|10.0|257.4
            """.trimIndent()
        val location = MarineObservationCsvParser.parseStationCsv("prefix/k2_buoy.csv", csv)
        assertThat(location, present())
        val reading = location!!.waveDataReadings.single()
        assertThat(reading.waveHeight, equalTo(4.6f))
        assertThat(reading.windSpeed, equalTo(36))
        assertThat(reading.windDirection, equalTo("WSW"))
    }

    @Test
    fun `returns null when both wave height columns are blank`() {
        val location =
            MarineObservationCsvParser.parseStationCsv(
                "202612211115_202612211000_202612211059/l4_buoy_e23dfa0b-4c2d-4ccf-88ef-a7b59af93d89.csv",
                l4MissingCsv,
            )
        assertThat(location, absent())
    }

    @Test
    fun `handles malformed numeric wind values gracefully`() {
        val csv =
            """
            timestep|name|longitude|latitude|significant_wave_height_hm_0|wind_speed_marine|wind_direction_marine
            2026-12-21T10:00:00Z|Test Buoy|-4.0|50.0|1.5|bad|nope
            """.trimIndent()
        val location = MarineObservationCsvParser.parseStationCsv("prefix/test_buoy.csv", csv)
        assertThat(location, present())
        val reading = location!!.waveDataReadings.single()
        assertThat(reading.waveHeight, equalTo(1.5f))
        assertThat(reading.windSpeed, equalTo(0))
        assertThat(reading.windDirection, equalTo(""))
    }

    @Test
    fun `converts degrees to 16-point compass strings`() {
        assertThat(MarineObservationCsvParser.degreesToCompass(0.0), equalTo("N"))
        assertThat(MarineObservationCsvParser.degreesToCompass(359.0), equalTo("N"))
        assertThat(MarineObservationCsvParser.degreesToCompass(90.0), equalTo("E"))
        assertThat(MarineObservationCsvParser.degreesToCompass(180.0), equalTo("S"))
        assertThat(MarineObservationCsvParser.degreesToCompass(257.4), equalTo("WSW"))
    }

    @Test
    fun `splits pipe delimited values without splitting inside quotes`() {
        val fields = MarineObservationCsvParser.splitPipeDelimited("a|\"b|c\"|d")
        assertThat(fields, equalTo(listOf("a", "b|c", "d")))
    }
}
