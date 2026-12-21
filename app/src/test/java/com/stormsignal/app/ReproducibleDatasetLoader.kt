package com.stormsignal.app

import com.stormsignal.app.domain.model.Candle
import java.io.File
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset

enum class DatasetLoadStatus {
    OK,
    MISSING_DATASET,
    HASH_MISMATCH,
    INVALID_SCHEMA
}

data class DatasetManifestEntry(
    val exchange: String,
    val symbol: String,
    val timeframe: String,
    val relativePath: String,
    val sha256: String,
    val barCount: Int,
    val firstTimeSec: Long,
    val lastTimeSec: Long,
    val missingVolumeCount: Int,
    val zeroVolumeCount: Int,
    val weeklyAligned: Boolean?
)

data class LoadedSeries(
    val entry: DatasetManifestEntry,
    val candles: List<Candle>,
    val computedSha256: String,
    val actualZeroVolumeCount: Int,
    val actualWeeklyAligned: Boolean?
)

data class DatasetLoadResult(
    val status: DatasetLoadStatus,
    val message: String,
    val schemaVersion: Int = 0,
    val createdAtUtc: String = "",
    val manifestSha256: String = "",
    val series: List<LoadedSeries> = emptyList()
)

/**
 * Pure-JVM strict loader for SHA-256-pinned multi-exchange OHLCV snapshots.
 * Zero dependency on Android org.json or third-party JSON libraries.
 *
 * Guarantees:
 * - Missing manifest/file fails closed as MISSING_DATASET (never substitutes synthetic data)
 * - Byte-level SHA-256 mismatch fails closed as HASH_MISMATCH
 * - Non-monotonic/duplicate timestamps, invalid OHLC, non-finite or negative volume fail as INVALID_SCHEMA
 * - Genuine 0.0 volume is preserved verbatim (NEVER coerced to 1.0)
 */
object ReproducibleDatasetLoader {

    private val SUPPORTED_TFS = setOf("15m", "1h", "4h", "1d", "1w")

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(digest.size * 2) {
            for (b in digest) append("%02x".format(b))
        }
    }

    fun sha256Hex(file: File): String = sha256Hex(file.readBytes())

    fun isWeeklyAlignedUtcMonday(candles: List<Candle>): Boolean {
        if (candles.isEmpty()) return false
        return candles.all { c ->
            val dt = Instant.ofEpochSecond(c.timeSec).atZone(ZoneOffset.UTC)
            dt.dayOfWeek == DayOfWeek.MONDAY && (c.timeSec % 86_400L == 0L)
        }
    }

    fun loadManifest(manifestPath: String?): DatasetLoadResult {
        if (manifestPath.isNullOrBlank()) {
            return DatasetLoadResult(
                status = DatasetLoadStatus.MISSING_DATASET,
                message = "No dataset manifest path supplied (-DdatasetManifest=<path>)."
            )
        }
        val manifestFile = File(manifestPath)
        if (!manifestFile.exists() || !manifestFile.isFile) {
            return DatasetLoadResult(
                status = DatasetLoadStatus.MISSING_DATASET,
                message = "Dataset manifest not found: $manifestPath"
            )
        }

        val root = try {
            SimpleJsonParser(manifestFile.readText(Charsets.UTF_8)).parseObject()
        } catch (e: Exception) {
            return DatasetLoadResult(
                status = DatasetLoadStatus.INVALID_SCHEMA,
                message = "Failed to parse manifest JSON: ${e.message}"
            )
        }

        val schemaVersion = (root["schemaVersion"] as? Number)?.toInt()
            ?: return DatasetLoadResult(DatasetLoadStatus.INVALID_SCHEMA, "Missing schemaVersion in manifest.")
        if (schemaVersion != 1) {
            return DatasetLoadResult(DatasetLoadStatus.INVALID_SCHEMA, "Unsupported schemaVersion=$schemaVersion (expected 1).")
        }
        val createdAtUtc = (root["createdAtUtc"] as? String).orEmpty()
        val manifestSha = (root["manifestSha256"] as? String).orEmpty().lowercase()
        val rawFiles = root["files"] as? List<*>
            ?: return DatasetLoadResult(DatasetLoadStatus.INVALID_SCHEMA, "Missing 'files' array in manifest.")
        if (rawFiles.isEmpty()) {
            return DatasetLoadResult(DatasetLoadStatus.INVALID_SCHEMA, "Manifest contains zero dataset files.")
        }

        val baseDir = manifestFile.parentFile ?: File(".")
        val loaded = ArrayList<LoadedSeries>(rawFiles.size)

        for (item in rawFiles) {
            val obj = item as? Map<*, *>
                ?: return DatasetLoadResult(DatasetLoadStatus.INVALID_SCHEMA, "Invalid non-object entry in manifest 'files'.")
            val exchange = (obj["exchange"] as? String)?.trim()?.lowercase().orEmpty()
            val symbol = (obj["symbol"] as? String)?.trim()?.uppercase().orEmpty()
            val timeframe = (obj["timeframe"] as? String)?.trim()?.lowercase().orEmpty()
            val relPath = (obj["relativePath"] as? String)?.trim().orEmpty()
            val expectedSha = (obj["sha256"] as? String)?.trim()?.lowercase().orEmpty()
            val barCount = (obj["barCount"] as? Number)?.toInt() ?: -1
            val firstTimeSec = (obj["firstTimeSec"] as? Number)?.toLong() ?: -1L
            val lastTimeSec = (obj["lastTimeSec"] as? Number)?.toLong() ?: -1L
            val missingVolCount = (obj["missingVolumeCount"] as? Number)?.toInt() ?: 0
            val zeroVolCount = (obj["zeroVolumeCount"] as? Number)?.toInt() ?: 0
            val weeklyAlignedMeta = obj["weeklyAligned"] as? Boolean

            if (exchange.isEmpty() || symbol.isEmpty() || timeframe !in SUPPORTED_TFS ||
                relPath.isEmpty() || expectedSha.length != 64 || barCount <= 0
            ) {
                return DatasetLoadResult(
                    DatasetLoadStatus.INVALID_SCHEMA,
                    "Malformed manifest entry: exchange=$exchange symbol=$symbol tf=$timeframe path=$relPath"
                )
            }
            if (relPath.contains("..") || File(relPath).isAbsolute) {
                return DatasetLoadResult(
                    DatasetLoadStatus.INVALID_SCHEMA,
                    "Rejected unsafe relativePath in manifest: $relPath"
                )
            }

            val csvFile = File(baseDir, relPath)
            if (!csvFile.exists() || !csvFile.isFile) {
                return DatasetLoadResult(
                    DatasetLoadStatus.MISSING_DATASET,
                    "Referenced snapshot file missing: ${csvFile.path}"
                )
            }

            val actualSha = sha256Hex(csvFile)
            if (actualSha != expectedSha) {
                return DatasetLoadResult(
                    DatasetLoadStatus.HASH_MISMATCH,
                    "SHA-256 mismatch for $relPath: expected=${expectedSha.take(12)} actual=${actualSha.take(12)}"
                )
            }

            val candles = try {
                parseStrictCandleCsv(csvFile)
            } catch (e: Exception) {
                return DatasetLoadResult(
                    DatasetLoadStatus.INVALID_SCHEMA,
                    "Invalid CSV schema in $relPath: ${e.message}"
                )
            }

            if (candles.size != barCount) {
                return DatasetLoadResult(
                    DatasetLoadStatus.INVALID_SCHEMA,
                    "Bar count mismatch in $relPath: manifest=$barCount actual=${candles.size}"
                )
            }
            if (candles.first().timeSec != firstTimeSec || candles.last().timeSec != lastTimeSec) {
                return DatasetLoadResult(
                    DatasetLoadStatus.INVALID_SCHEMA,
                    "Timestamp bounds mismatch in $relPath."
                )
            }

            val actualZeroVol = candles.count { it.volume == 0.0 }
            val actualWeeklyAligned = if (timeframe == "1w") isWeeklyAlignedUtcMonday(candles) else null
            val entry = DatasetManifestEntry(
                exchange = exchange,
                symbol = symbol,
                timeframe = timeframe,
                relativePath = relPath,
                sha256 = expectedSha,
                barCount = barCount,
                firstTimeSec = firstTimeSec,
                lastTimeSec = lastTimeSec,
                missingVolumeCount = missingVolCount,
                zeroVolumeCount = zeroVolCount,
                weeklyAligned = weeklyAlignedMeta
            )
            loaded.add(LoadedSeries(entry, candles, actualSha, actualZeroVol, actualWeeklyAligned))
        }

        return DatasetLoadResult(
            status = DatasetLoadStatus.OK,
            message = "Loaded and SHA-256 verified ${loaded.size} series.",
            schemaVersion = schemaVersion,
            createdAtUtc = createdAtUtc,
            manifestSha256 = manifestSha,
            series = loaded
        )
    }

    internal fun parseStrictCandleCsv(file: File): List<Candle> {
        val lines = file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
        if (lines.size < 2) error("CSV must contain header and at least 1 candle row.")
        val header = lines[0].trim().lowercase().split(",").map { it.trim() }
        require(header == listOf("time_sec", "open", "high", "low", "close", "volume")) {
            "Unexpected header: $header"
        }
        val out = ArrayList<Candle>(lines.size - 1)
        var prevTime = Long.MIN_VALUE
        for (i in 1 until lines.size) {
            val cols = lines[i].split(",").map { it.trim() }
            require(cols.size == 6) { "Line ${i + 1}: expected 6 columns, got ${cols.size}" }
            val t = cols[0].toLongOrNull() ?: error("Line ${i + 1}: invalid time_sec '${cols[0]}'")
            val o = cols[1].toDoubleOrNull() ?: error("Line ${i + 1}: invalid open '${cols[1]}'")
            val h = cols[2].toDoubleOrNull() ?: error("Line ${i + 1}: invalid high '${cols[2]}'")
            val l = cols[3].toDoubleOrNull() ?: error("Line ${i + 1}: invalid low '${cols[3]}'")
            val c = cols[4].toDoubleOrNull() ?: error("Line ${i + 1}: invalid close '${cols[4]}'")
            val v = cols[5].toDoubleOrNull() ?: error("Line ${i + 1}: invalid volume '${cols[5]}'")

            require(t > 0L) { "Line ${i + 1}: non-positive timestamp $t" }
            require(t > prevTime) { "Line ${i + 1}: non-monotonic or duplicate timestamp $t (prev=$prevTime)" }
            require(o.isFinite() && h.isFinite() && l.isFinite() && c.isFinite()) {
                "Line ${i + 1}: non-finite OHLC"
            }
            require(o > 0.0 && h > 0.0 && l > 0.0 && c > 0.0) {
                "Line ${i + 1}: non-positive OHLC"
            }
            require(h >= l && h >= maxOf(o, c) && l <= minOf(o, c)) {
                "Line ${i + 1}: broken OHLC bounds (o=$o h=$h l=$l c=$c)"
            }
            require(v.isFinite() && v >= 0.0) {
                "Line ${i + 1}: invalid/negative volume $v"
            }
            prevTime = t
            out.add(Candle(timeSec = t, open = o, high = h, low = l, close = c, volume = v))
        }
        return out
    }

    /** Tiny strict RFC 8259 subset parser for manifest.json in pure JVM unit tests. */
    internal class SimpleJsonParser(private val src: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') { pos++; return map }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    '}' -> { pos++; return map }
                    else -> error("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWs()
            if (peek() == ']') { pos++; return list }
            while (true) {
                list.add(parseValue())
                skipWs()
                when (peek()) {
                    ',' -> pos++
                    ']' -> { pos++; return list }
                    else -> error("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseValue(): Any? {
            skipWs()
            return when (val ch = peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { consumeLiteral("true"); true }
                'f' -> { consumeLiteral("false"); false }
                'n' -> { consumeLiteral("null"); null }
                '-', in '0'..'9' -> parseNumber()
                else -> error("Unexpected char '$ch' at index $pos")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= src.length) error("Unterminated escape at index $pos")
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            require(pos + 4 <= src.length) { "Truncated unicode escape at index $pos" }
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> error("Invalid escape '\\$esc'")
                    }
                } else {
                    sb.append(ch)
                }
            }
            error("Unterminated string literal")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true; pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true; pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun consumeLiteral(lit: String) {
            require(src.startsWith(lit, pos)) { "Expected '$lit' at index $pos" }
            pos += lit.length
        }

        private fun expect(expected: Char) {
            require(pos < src.length && src[pos] == expected) { "Expected '$expected' at index $pos" }
            pos++
        }

        private fun peek(): Char = if (pos < src.length) src[pos] else '\u0000'

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}
