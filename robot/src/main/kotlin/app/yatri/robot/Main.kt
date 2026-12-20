package app.yatri.robot

import java.io.File
import java.time.Instant
import java.util.zip.GZIPOutputStream
import app.yatri.core.pack.Pack
import app.yatri.core.pack.PackCodec

/** Usage: robot <output.json.gz> [text-cache.json]. Runs on every app build and weekly on GitHub Actions. */
fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "out/pack.json.gz").apply { parentFile?.mkdirs() }
    val wd = Wikidata()
    // Photo credits are cached beside the description text.
    val commons = Commons(cacheFile = args.getOrNull(1)?.let { File(it).resolveSibling("commons.json") })
    // Dishes first: there are few, so their photo credits always fit in the time budget.
    val sweets = runCatching { Sweets.parse(wd.run(Sweets.QUERY, "SWEETS")) }
        .onFailure { System.err.println("skip SWEETS: ${it.message}") }
        .getOrDefault(emptyList())
    println("SWEETS: ${sweets.size}")
    val packaged = OpenFoodFacts(cacheFile = args.getOrNull(1)?.let { File(it).resolveSibling("off-sweets.json") }).sweets()
    val dishes = runCatching { Dishes.parse(wd.run(Dishes.QUERY, "DISHES")) }
        .onFailure { System.err.println("skip DISHES: ${it.message}") }
        .getOrDefault(emptyList())
        .let { d -> (sweets + packaged + d).distinctBy { it.id } }
        .let { all -> runCatching { commons.creditDishes(all) }.onFailure { System.err.println("skip dish photo credits: ${it.message}") }.getOrDefault(all) }
    println("DISHES: ${dishes.size}")
    val lastGood = LastGood(args.getOrNull(1)?.let { File(it).resolveSibling("places") })
    val places = Categories.ALL.flatMap { c ->
        lastGood.places(c.key) { Wikidata.parse(wd.fetch(c), c) }.also { println("${c.key}: ${it.size}") }
    }.distinctBy { it.id }
        .let { all ->
            val cache = args.getOrNull(1)?.let { File(it).resolveSibling("states.json") }
            runCatching { States(wd, cache).resolve(all) }.onFailure { System.err.println("skip states: ${it.message}") }
                .getOrDefault(all.map { States.apply(it, emptyMap()) })
        }
        .let { all -> runCatching { Wikitext(cacheFile = args.getOrNull(1)?.let(::File)).enrich(all, wd) }.onFailure { System.err.println("skip descriptions: ${it.message}") }.getOrDefault(all) }
        .let { all ->
            val cache = args.getOrNull(1)?.let { File(it).resolveSibling("photofill2.json") }
            runCatching { PhotoFill(cacheFile = cache).fill(all, wd) }.onFailure { System.err.println("skip photo fill: ${it.message}") }.getOrDefault(all)
        }
        .let { all ->
            val cache = args.getOrNull(1)?.let { File(it).resolveSibling("unsplash.json") }
            runCatching { UnsplashFill(System.getenv("UNSPLASH_ACCESS_KEY"), cacheFile = cache).fill(all) }
                .onFailure { System.err.println("skip Unsplash: ${it.message}") }.getOrDefault(all)
        }
        .let { all -> runCatching { commons.credit(all) }.onFailure { System.err.println("skip photo credits: ${it.message}") }.getOrDefault(all) }
        .let { all ->
            val cache = args.getOrNull(1)?.let { File(it).resolveSibling("climate.json") }
            runCatching { Climate(cacheFile = cache).bestMonths(all) }.onFailure { System.err.println("skip best months: ${it.message}") }.getOrDefault(all)
        }
    check(places.isNotEmpty()) { "No places fetched; keeping last week's pack" }
    val pack = Pack(generatedAt = Instant.now().toString(), places = places, dishes = dishes)
    GZIPOutputStream(out.outputStream()).bufferedWriter().use { it.write(PackCodec.encode(pack)) }
    println("Wrote ${places.size} places and ${dishes.size} dishes to $out")
}
