package com.dhorby.wavemapper.external.metoffice

import com.dhorby.wavemapper.model.GeoLocation
import com.dhorby.wavemapper.model.WaveDataReading
import com.dhorby.wavemapper.model.WaveLocation
import com.fasterxml.jackson.dataformat.xml.XmlMapper
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.roundToInt

object MarineObservationCsvParser {
    private val xmlMapper = XmlMapper()
    private val trailingUuidRegex =
        Regex("_[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\.csv$")
    private val compassPoints =
        arrayOf(
            "N",
            "NNE",
            "NE",
            "ENE",
            "E",
            "ESE",
            "SE",
            "SSE",
            "S",
            "SSW",
            "SW",
            "WSW",
            "W",
            "WNW",
            "NW",
            "NNW",
        )
    private const val MS_TO_KMH = 3.6

    data class S3ListResult<T>(
        val items: List<T>,
        val nextContinuationToken: String?,
    )

    fun parsePrefixList(xml: String): S3ListResult<String> {
        val root = xmlMapper.readTree(xml)
        val prefixesNode = root.path("CommonPrefixes")
        val prefixes =
            when {
                prefixesNode.isArray -> prefixesNode.mapNotNull { it.path("Prefix").textValue()?.takeIf(String::isNotBlank) }
                prefixesNode.isObject -> listOfNotNull(prefixesNode.path("Prefix").textValue()?.takeIf(String::isNotBlank))
                else -> emptyList()
            }
        val isTruncated = root.path("IsTruncated").asBoolean(false)
        val token =
            if (isTruncated) {
                root.path("NextContinuationToken").textValue()?.takeIf(String::isNotBlank)
            } else {
                null
            }
        return S3ListResult(items = prefixes, nextContinuationToken = token)
    }

    fun parseStationKeys(xml: String): S3ListResult<String> {
        val root = xmlMapper.readTree(xml)
        val contentsNode = root.path("Contents")
        val keys =
            when {
                contentsNode.isArray -> contentsNode.mapNotNull { it.path("Key").textValue()?.takeIf { k -> k.endsWith(".csv") } }
                contentsNode.isObject ->
                    listOfNotNull(
                        contentsNode.path("Key").textValue()?.takeIf { k -> k.endsWith(".csv") },
                    )
                else -> emptyList()
            }
        val isTruncated = root.path("IsTruncated").asBoolean(false)
        val token =
            if (isTruncated) {
                root.path("NextContinuationToken").textValue()?.takeIf(String::isNotBlank)
            } else {
                null
            }
        return S3ListResult(items = keys, nextContinuationToken = token)
    }

    fun extractStationId(key: String): String {
        val fileName = key.substringAfterLast('/')
        return fileName
            .replace(trailingUuidRegex, "")
            .removeSuffix(".csv")
    }

    fun degreesToCompass(degrees: Double): String {
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val index = ((normalized / 22.5).roundToInt()) % compassPoints.size
        return compassPoints[index]
    }

    fun parseStationCsv(
        key: String,
        csv: String,
    ): WaveLocation? {
        val lines =
            csv
                .lineSequence()
                .map { it.trimEnd('\r') }
                .filter { it.isNotBlank() }
                .toList()
        if (lines.size < 2) return null

        val headers = splitPipeDelimited(lines.first())
        val indexByName = headers.withIndex().associate { (index, name) -> name.trim() to index }

        val dataRows = lines.drop(1).map { splitPipeDelimited(it) }
        val row =
            dataRows
                .filter { it.isNotEmpty() }
                .maxByOrNull { row ->
                    row.valueAt(indexByName, "timestep")?.let { parseInstantOrNull(it) } ?: Instant.EPOCH
                } ?: return null

        val lat = row.valueAt(indexByName, "latitude")?.toDoubleOrNull() ?: return null
        val lon = row.valueAt(indexByName, "longitude")?.toDoubleOrNull() ?: return null

        val waveHeight =
            row.valueAt(indexByName, "significant_wave_height_hm_0")?.toFloatOrNull()
                ?: row.valueAt(indexByName, "significant_wave_height_h_third")?.toFloatOrNull()
                ?: return null

        val timestamp = row.valueAt(indexByName, "timestep")?.let { parseInstantOrNull(it) } ?: return null
        val date = timestamp.atZone(ZoneOffset.UTC).toLocalDate()

        val windSpeed =
            row
                .valueAt(indexByName, "wind_speed_marine")
                ?.toDoubleOrNull()
                ?.let { (it * MS_TO_KMH).roundToInt() }
                ?: 0

        val windDirection =
            row
                .valueAt(indexByName, "wind_direction_marine")
                ?.toDoubleOrNull()
                ?.let(::degreesToCompass)
                ?: ""

        val stationId = extractStationId(key)
        val name = row.valueAt(indexByName, "name")?.takeIf(String::isNotBlank) ?: stationId

        return WaveLocation(
            id = stationId,
            name = name,
            geoLocation = GeoLocation(lat = lat, lon = lon),
            waveDataReadings =
                listOf(
                    WaveDataReading(
                        date = date,
                        waveHeight = waveHeight,
                        windSpeed = windSpeed,
                        windDirection = windDirection,
                    ),
                ),
        )
    }

    private fun List<String>.valueAt(
        indexByName: Map<String, Int>,
        column: String,
    ): String? {
        val index = indexByName[column] ?: return null
        return getOrNull(index)?.trim()?.takeIf(String::isNotEmpty)
    }

    private fun parseInstantOrNull(value: String): Instant? =
        try {
            Instant.parse(value)
        } catch (_: Exception) {
            null
        }

    internal fun splitPipeDelimited(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == '|' && !inQuotes -> {
                    fields.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }
}
