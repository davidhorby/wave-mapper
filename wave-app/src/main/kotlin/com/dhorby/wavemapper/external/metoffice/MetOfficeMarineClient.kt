package com.dhorby.wavemapper.external.metoffice

import com.dhorby.wavemapper.model.WaveLocation
import com.dhorby.wavemapper.port.MarineObservationsPort
import com.dhorby.wavemapper.wavemapper.Constants.MET_OFFICE_S3_BASE_URL
import org.http4k.core.HttpHandler
import org.http4k.core.Method
import org.http4k.core.Request
import org.http4k.core.Status
import org.slf4j.LoggerFactory
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MetOfficeMarineClient(
    private val http: HttpHandler,
    private val baseUrl: String = MET_OFFICE_S3_BASE_URL,
    private val cacheTtl: Duration = Duration.ofMinutes(15),
    private val clock: Clock = Clock.systemUTC(),
    maxConcurrency: Int = 8,
) : MarineObservationsPort {
    private val log = LoggerFactory.getLogger(MetOfficeMarineClient::class.java)
    private val normalizedBaseUrl = if (baseUrl.endsWith('/')) baseUrl else "$baseUrl/"
    private val executor: ExecutorService =
        Executors.newFixedThreadPool(maxConcurrency) { runnable ->
            Thread(runnable, "met-office-csv-fetcher").apply { isDaemon = true }
        }

    private data class CachedSnapshot(
        val prefix: String,
        val fetchedAt: Instant,
        val locations: List<WaveLocation>,
    )

    @Volatile
    private var cache: CachedSnapshot? = null

    private val refreshLock = Any()

    override fun getWaveLocations(): List<WaveLocation> {
        val now = clock.instant()
        val current = cache
        if (current != null && Duration.between(current.fetchedAt, now) < cacheTtl) {
            return current.locations
        }

        synchronized(refreshLock) {
            val rechecked = cache
            val refreshedNow = clock.instant()
            if (rechecked != null && Duration.between(rechecked.fetchedAt, refreshedNow) < cacheTtl) {
                return rechecked.locations
            }

            return try {
                val latestPrefix = fetchLatestPrefix()
                if (latestPrefix == null) {
                    log.warn("No hourly prefixes found in Met Office S3 bucket {}", normalizedBaseUrl)
                    return rechecked?.locations ?: emptyList()
                }

                if (rechecked != null && rechecked.prefix == latestPrefix) {
                    cache = rechecked.copy(fetchedAt = refreshedNow)
                    return rechecked.locations
                }

                val keys = fetchStationKeys(latestPrefix)
                val locations = fetchAndParseStations(keys)
                cache = CachedSnapshot(prefix = latestPrefix, fetchedAt = refreshedNow, locations = locations)
                log.info("Loaded {} wave observation stations from prefix {}", locations.size, latestPrefix)
                locations
            } catch (ex: Exception) {
                log.error("Failed to refresh Met Office marine observations", ex)
                rechecked?.locations ?: emptyList()
            }
        }
    }

    private fun fetchLatestPrefix(): String? {
        val allPrefixes = mutableListOf<String>()
        var continuationToken: String? = null
        do {
            val url =
                buildString {
                    append(normalizedBaseUrl)
                    append("?list-type=2&delimiter=/&max-keys=1000")
                    if (continuationToken != null) {
                        append("&continuation-token=").append(urlEncode(continuationToken))
                    }
                }
            val response = http(Request(Method.GET, url))
            if (response.status != Status.OK) {
                throw IllegalStateException("S3 prefix listing returned ${response.status} for $url")
            }
            val page = MarineObservationCsvParser.parsePrefixList(response.bodyString())
            allPrefixes.addAll(page.items)
            continuationToken = page.nextContinuationToken
        } while (continuationToken != null)
        return allPrefixes.maxOrNull()
    }

    private fun fetchStationKeys(prefix: String): List<String> {
        val allKeys = mutableListOf<String>()
        var continuationToken: String? = null
        do {
            val url =
                buildString {
                    append(normalizedBaseUrl)
                    append("?list-type=2&prefix=").append(urlEncode(prefix))
                    append("&max-keys=1000")
                    if (continuationToken != null) {
                        append("&continuation-token=").append(urlEncode(continuationToken))
                    }
                }
            val response = http(Request(Method.GET, url))
            if (response.status != Status.OK) {
                throw IllegalStateException("S3 station listing returned ${response.status} for $url")
            }
            val page = MarineObservationCsvParser.parseStationKeys(response.bodyString())
            allKeys.addAll(page.items)
            continuationToken = page.nextContinuationToken
        } while (continuationToken != null)
        return allKeys
    }

    private fun fetchAndParseStations(keys: List<String>): List<WaveLocation> {
        val tasks =
            keys.map { key ->
                Callable<WaveLocation?> {
                    try {
                        val url = "$normalizedBaseUrl$key"
                        val response = http(Request(Method.GET, url))
                        if (response.status != Status.OK) {
                            log.warn("Failed to fetch station CSV {} ({})", key, response.status)
                            return@Callable null
                        }
                        MarineObservationCsvParser.parseStationCsv(key, response.bodyString())
                    } catch (ex: Exception) {
                        log.warn("Error fetching/parsing station CSV {}", key, ex)
                        null
                    }
                }
            }
        return executor.invokeAll(tasks).mapNotNull { future ->
            try {
                future.get()
            } catch (ex: Exception) {
                log.warn("Unexpected error retrieving station parse task result", ex)
                null
            }
        }
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
}
