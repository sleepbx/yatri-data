package app.yatri.robot

import app.yatri.core.pack.PackPlace
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.math.floor
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Best months to visit from NASA POWER's long-term monthly climate (mean temperature and rain).
 * Places are grouped into 1-degree cells, one request per cell, busiest cells first; the climate
 * doesn't change, so every cell is kept in the cache and later builds only ask for new ones.
 * Each month gets 0 (poor), 1 (fine) or 2 (best), the same scale the app already shows.
 */
class Climate(
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build(),
    budget: Duration = Duration.ofMinutes(4),
    private val cacheFile: java.io.File? = null,
) {
    /** Cell key to "t1,…,t12;r1,…,r12" (°C and mm a day); empty when POWER had no data. */
    private val cache: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap(loadCache())
    private val deadline = System.nanoTime() + budget.toNanos()
    private fun inTime() = System.nanoTime() < deadline
    private val errorsShown = java.util.concurrent.atomic.AtomicInteger()

    fun bestMonths(places: List<PackPlace>): List<PackPlace> {
        val cells = places.groupBy { cell(it.lat, it.lon) }
        val wanted = cells.entries.sortedByDescending { e -> e.value.sumOf { it.popularity } }.map { it.key }.filter { it !in cache }
        // Two requests at a time, as POWER asks of scripted use.
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        wanted.map { key ->
            pool.submit {
                if (!inTime()) return@submit
                val (lat, lon) = centre(key)
                runCatching { parse(get(query(lat, lon))) }
                    .onSuccess { cache[key] = it?.let(::encode) ?: "" }
                    .onFailure { if (errorsShown.getAndIncrement() < 5) System.err.println("climate failed: ${it::class.simpleName}: ${it.message}") }
            }
        }.forEach { it.get() }
        pool.shutdown()
        saveCache()
        var scored = 0
        val out = places.map { p ->
            val c = cache[cell(p.lat, p.lon)]?.takeIf { it.isNotEmpty() }?.let(::decode) ?: return@map p
            scored++
            p.copy(months = score(c))
        }
        println("Best months: $scored places from ${cache.count { it.value.isNotEmpty() }} climate cells (${cells.size} cells in all)")
        return out
    }

    private fun loadCache(): Map<String, String> = runCatching {
        val f = cacheFile?.takeIf { it.isFile } ?: return@runCatching emptyMap()
        json.decodeFromString<Map<String, String>>(f.readText())
    }.getOrDefault(emptyMap())

    private fun saveCache() {
        val f = cacheFile ?: return
        runCatching { f.parentFile?.mkdirs(); f.writeText(json.encodeToString(cache.toMap())) }
    }

    private fun get(url: String): String {
        val req = HttpRequest.newBuilder(URI(url))
            .header("User-Agent", "YatriRobot/0.1 (personal non-commercial app)")
            .timeout(Duration.ofMinutes(1)).GET().build()
        repeat(3) { attempt ->
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() == 200) return res.body()
            if (res.statusCode() != 429 && res.statusCode() < 500) error("HTTP ${res.statusCode()}: ${res.body().take(200)}")
            Thread.sleep(3000L shl attempt)
        }
        error("no answer after retries")
    }

    data class Normals(val tempC: List<Double>, val rainMmPerDay: List<Double>)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val MONTH_KEYS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

        fun cell(lat: Double, lon: Double) = "${floor(lat).toInt()},${floor(lon).toInt()}"
        fun centre(key: String): Pair<Double, Double> = key.split(',').let { it[0].toInt() + 0.5 to it[1].toInt() + 0.5 }

        fun query(lat: Double, lon: Double) =
            "https://power.larc.nasa.gov/api/temporal/climatology/point?parameters=T2M,PRECTOTCORR&community=AG" +
                "&longitude=$lon&latitude=$lat&format=JSON"

        /** POWER's JSON: properties.parameter.T2M.JAN … DEC (and ANN); -999 marks missing data. */
        fun parse(body: String): Normals? {
            val params = json.parseToJsonElement(body).jsonObject["properties"]?.jsonObject?.get("parameter")?.jsonObject ?: return null
            fun months(name: String): List<Double>? {
                val o = params[name]?.jsonObject ?: return null
                val v = MONTH_KEYS.map { k -> o[k]?.jsonPrimitive?.doubleOrNull?.takeIf { it > -900 } ?: return null }
                return v
            }
            return Normals(months("T2M") ?: return null, months("PRECTOTCORR") ?: return null)
        }

        fun encode(n: Normals) = n.tempC.joinToString(",") { "%.1f".format(java.util.Locale.ROOT, it) } + ";" +
            n.rainMmPerDay.joinToString(",") { "%.1f".format(java.util.Locale.ROOT, it) }

        fun decode(s: String): Normals? = runCatching {
            val (t, r) = s.split(';')
            Normals(t.split(',').map(String::toDouble), r.split(',').map(String::toDouble)).takeIf { it.tempC.size == 12 && it.rainMmPerDay.size == 12 }
        }.getOrNull()

        /**
         * Twelve digits. Mild (15–28 °C) and fairly dry months are 2; very hot, cold or wet ones 0.
         * Somewhere with no mild month still gets its three most pleasant months as 2.
         */
        fun score(n: Normals): String {
            val comfort = (0 until 12).map { m ->
                val t = n.tempC[m]
                val r = n.rainMmPerDay[m]
                val temp = when {
                    t in 15.0..28.0 -> 2
                    t in 8.0..15.0 || t in 28.0..33.0 -> 1
                    else -> 0
                }
                val rain = when {
                    r > 8.0 -> 2
                    r > 4.0 -> 1
                    else -> 0
                }
                (temp - rain).coerceIn(0, 2)
            }.toMutableList()
            if (2 !in comfort) {
                // Rank by distance from 22 °C plus a rain penalty, and lift the best three.
                (0 until 12).sortedBy { m -> kotlin.math.abs(n.tempC[m] - 22.0) + n.rainMmPerDay[m] * 1.5 }.take(3).forEach { comfort[it] = 2 }
            }
            return comfort.joinToString("")
        }

    }
}
