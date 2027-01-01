package com.example.doer.feed.soccer.internal.adapter.outbound.file

import com.example.doer.feed.soccer.internal.domain.SchemaVariant
import com.example.doer.feed.soccer.internal.domain.SourceFile
import com.example.doer.shared.Ids
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.Properties

/**
 * Файловое хранилище неизменяемого сырья и его provenance (REQ-FEED-001).
 *
 * Байты адресуются по sha256 и не перезаписываются; метаданные — по file_id.
 * Один URL может иметь несколько версий (разные sha256) — обе сохраняются.
 * Повторная загрузка того же (url, sha256) идемпотентна.
 */
class SourceFileStore(private val root: Path) {
    private val rawDir: Path = root.resolve("raw")
    private val metaDir: Path = root.resolve("meta")
    private val byId = LinkedHashMap<String, SourceFile>()
    private val byUrlAndSha = HashMap<Pair<String, String>, SourceFile>()

    init {
        Files.createDirectories(rawDir)
        Files.createDirectories(metaDir)
        loadMetadata()
    }

    @Synchronized
    fun save(
        url: String,
        bytes: ByteArray,
        retrievedAt: Instant,
        schemaVariant: SchemaVariant,
        parserVersion: String,
        leagueCode: String? = null,
        season: String? = null,
    ): SourceFile {
        val normalizedUrl = url.trim()
        val sha = sha256(bytes)
        val key = normalizedUrl to sha
        byUrlAndSha[key]?.let { return it }

        val fileId = Ids.newId().toString()
        val rawPath = rawPath(sha)
        if (!Files.exists(rawPath)) {
            Files.write(rawPath, bytes)
        } else {
            val existingSha = sha256(Files.readAllBytes(rawPath))
            check(existingSha == sha) { "повреждено сырьё $rawPath: sha256 не совпадает" }
        }

        val source = SourceFile(
            fileId = fileId,
            url = normalizedUrl,
            sha256 = sha,
            retrievedAt = retrievedAt,
            schemaVariant = schemaVariant,
            parserVersion = parserVersion,
            leagueCode = leagueCode?.trim()?.ifEmpty { null },
            season = season?.trim()?.ifEmpty { null },
        )
        writeMetadata(source)
        byId[fileId] = source
        byUrlAndSha[key] = source
        return source
    }

    @Synchronized
    fun get(fileId: String): SourceFile =
        byId[fileId] ?: throw NoSuchElementException("сырьё не найдено: $fileId")

    @Synchronized
    fun load(fileId: String): ByteArray {
        val source = get(fileId)
        val path = rawPath(source.sha256)
        check(Files.exists(path)) { "байты сырья отсутствуют: $path" }
        return Files.readAllBytes(path)
    }

    /** Все версии сырья для URL в порядке получения. */
    @Synchronized
    fun versions(url: String): List<SourceFile> =
        byId.values.filter { it.url == url.trim() }.sortedBy { it.retrievedAt }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun rawPath(sha256: String): Path = rawDir.resolve("$sha256.csv")

    private fun metaPath(fileId: String): Path = metaDir.resolve("$fileId.properties")

    private fun writeMetadata(source: SourceFile) {
        val props = Properties()
        props["fileId"] = source.fileId
        props["url"] = source.url
        props["sha256"] = source.sha256
        props["retrievedAt"] = source.retrievedAt.toString()
        props["schemaVariant"] = source.schemaVariant.name
        props["parserVersion"] = source.parserVersion
        source.leagueCode?.let { props["leagueCode"] = it }
        source.season?.let { props["season"] = it }
        val tmp = metaDir.resolve("${source.fileId}.tmp")
        Files.newBufferedWriter(tmp, StandardCharsets.UTF_8).use { writer ->
            props.store(writer, null)
        }
        Files.move(tmp, metaPath(source.fileId), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private fun loadMetadata() {
        val files = Files.list(metaDir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".properties") }.sorted().toList()
        }
        files.forEach { path ->
            val props = Properties()
            Files.newBufferedReader(path, StandardCharsets.UTF_8).use { props.load(it) }
            val source = SourceFile(
                fileId = props.getProperty("fileId") ?: error("нет fileId в $path"),
                url = props.getProperty("url") ?: error("нет url в $path"),
                sha256 = props.getProperty("sha256") ?: error("нет sha256 в $path"),
                retrievedAt = Instant.parse(props.getProperty("retrievedAt") ?: error("нет retrievedAt в $path")),
                schemaVariant = SchemaVariant.valueOf(props.getProperty("schemaVariant") ?: error("нет schemaVariant в $path")),
                parserVersion = props.getProperty("parserVersion") ?: error("нет parserVersion в $path"),
                leagueCode = props.getProperty("leagueCode"),
                season = props.getProperty("season"),
            )
            byId[source.fileId] = source
            byUrlAndSha[source.url to source.sha256] = source
        }
    }
}
