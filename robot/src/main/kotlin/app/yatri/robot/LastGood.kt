package app.yatri.robot

import app.yatri.core.pack.PackCodec
import app.yatri.core.pack.PackPlace
import java.io.File
import kotlinx.serialization.builtins.ListSerializer

/**
 * Keeps the last good result of each place query (in CI's cache), so a Wikidata outage on one
 * build reuses last time's parks or beaches instead of shipping the app without them.
 */
class LastGood(private val dir: File?) {
    private val serializer = ListSerializer(PackPlace.serializer())

    fun places(kind: String, fetch: () -> List<PackPlace>): List<PackPlace> {
        val fresh = runCatching(fetch).onFailure { System.err.println("$kind query failed: ${it.message}") }.getOrNull()
        if (!fresh.isNullOrEmpty()) {
            runCatching { file(kind)?.apply { parentFile?.mkdirs() }?.writeText(PackCodec.json.encodeToString(serializer, fresh)) }
            return fresh
        }
        val kept = runCatching { file(kind)?.takeIf { it.isFile }?.let { PackCodec.json.decodeFromString(serializer, it.readText()) } }.getOrNull()
        if (!kept.isNullOrEmpty()) println("$kind: using the last good fetch (${kept.size} places)")
        return kept ?: emptyList()
    }

    private fun file(kind: String) = dir?.let { File(it, "$kind.json") }
}
