package ru.kartaopasnosti.bootstrap

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

data class BootstrapRelease(
    val code: Int,
    val tagName: String,
    val versionName: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String,
    val notes: String,
)

/** SHA-256 и версия из публичного Pages latest.json — независимая сверка после скачивания. */
data class BootstrapManifest(
    val code: Int?,
    val versionName: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
)

private val bootstrapJson = Json { ignoreUnknownKeys = true }
private val SHA256_HEX = Regex("""^[0-9a-fA-F]{64}$""")
private val DOWNLOAD_PREFIX = "https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/"

private fun JsonObject.string(name: String): String? {
    val p = this[name] as? JsonPrimitive ?: return null
    if (p is JsonNull || !p.isString) return null
    return p.content.trim()
}

private fun JsonObject.long(name: String): Long? {
    val p = this[name] as? JsonPrimitive ?: return null
    if (p is JsonNull || p.isString) return null
    return p.longOrNull
}

private fun JsonObject.int(name: String): Int? {
    val p = this[name] as? JsonPrimitive ?: return null
    if (p is JsonNull || p.isString) return null
    return p.intOrNull
}

fun parseReleaseCode(notes: String): Int? =
    Regex("""(?:^|\s)code=(\d+)(?:\s|$)""").find(notes)?.groupValues?.get(1)?.toIntOrNull()

/** Имя полного APK по шаблону владельца; installer исключается независимо от регистра. */
fun isFullApkAssetName(name: String): Boolean {
    val lower = name.lowercase()
    return lower.startsWith("karta-opasnosti_") &&
        lower.endsWith(".apk") &&
        !lower.contains("installer")
}

/**
 * Разбор GET /repos/.../releases/latest. Среди всех assets выбирается только полный APK
 * по шаблону; installer и посторонние файлы игнорируются. При нескольких подходящих
 * берётся самый крупный (полный APK), затем имя — детерминированно.
 */
fun parseBootstrapRelease(json: String, codeOverride: Int? = null): BootstrapRelease? {
    val root = runCatching { bootstrapJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return null
    val tag = root.string("tag_name")?.takeIf { it.isNotEmpty() } ?: return null
    val notes = root.string("body").orEmpty()
    val assets = root["assets"] as? JsonArray ?: return null
    val eligible = assets.mapNotNull { element ->
        val asset = element as? JsonObject ?: return@mapNotNull null
        val name = asset.string("name") ?: return@mapNotNull null
        if (!isFullApkAssetName(name)) return@mapNotNull null
        val url = asset.string("browser_download_url") ?: return@mapNotNull null
        if (!url.startsWith(DOWNLOAD_PREFIX)) return@mapNotNull null
        val size = asset.long("size") ?: return@mapNotNull null
        if (size <= 0) return@mapNotNull null
        val digest = asset.string("digest").orEmpty()
        if (digest.isNotEmpty() && !Regex("""^sha256:[0-9a-fA-F]{64}$""").matches(digest)) return@mapNotNull null
        name to (url to (size to digest))
    }.sortedWith(compareByDescending<Pair<String, Pair<String, Pair<Long, String>>>> { it.second.second.first }.thenBy { it.first })
    val chosen = eligible.firstOrNull() ?: return null
    val (assetName, rest) = chosen
    val (url, sizeDigest) = rest
    val (size, digest) = sizeDigest
    val version = tag.removePrefix("v").ifBlank { tag }
    val code = codeOverride ?: parseReleaseCode(notes) ?: 0
    return BootstrapRelease(code, tag, version, assetName, url, size, digest, notes)
}

/** Разбор публичного latest.json Pages; принимает sha256 как hex, так и с префиксом sha256:. */
fun parseBootstrapManifest(json: String): BootstrapManifest? {
    val root = runCatching { bootstrapJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return null
    val version = root.string("versionName")?.takeIf { it.isNotEmpty() } ?: return null
    val url = root.string("url")?.takeIf { it.isNotEmpty() } ?: return null
    val rawSha = root.string("sha256")?.takeIf { it.isNotEmpty() } ?: return null
    val sha = rawSha.removePrefix("sha256:").removePrefix("sha256=").lowercase()
    if (!SHA256_HEX.matches(sha)) return null
    val size = root.long("size_bytes")?.takeIf { it > 0 } ?: return null
    return BootstrapManifest(root.int("code"), version, url, sha, size)
}

/** Сверка выбранного API-релиза с latest.json до скачивания; null — всё согласовано. */
fun manifestMismatch(release: BootstrapRelease, manifest: BootstrapManifest): BootstrapFailure? {
    if (release.versionName != manifest.versionName) return BootstrapFailure.MANIFEST_MISMATCH
    if (release.downloadUrl != manifest.url) return BootstrapFailure.MANIFEST_MISMATCH
    if (release.sizeBytes != manifest.sizeBytes) return BootstrapFailure.MANIFEST_MISMATCH
    val apiSha = release.digest.removePrefix("sha256:").lowercase()
    if (apiSha.isNotEmpty() && apiSha != manifest.sha256) return BootstrapFailure.MANIFEST_MISMATCH
    return null
}

fun sha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

fun verifySha256(file: File, digest: String): Boolean {
    val normalized = digest.trim().lowercase()
    val expected = if (normalized.startsWith("sha256:")) normalized.removePrefix("sha256:") else normalized
    if (!Regex("[0-9a-f]{64}").matches(expected)) return false
    return file.isFile && sha256Hex(file) == expected
}

fun verifyDownloadedAgainstManifest(file: File, manifest: BootstrapManifest): Boolean =
    file.isFile && file.length() == manifest.sizeBytes && verifySha256(file, manifest.sha256)

enum class BootstrapFailure { NETWORK, NOT_FOUND, DOWNLOAD_INTERRUPTED, SHA_MISMATCH, MANIFEST_MISMATCH, INSTALL_DENIED, OTHER }

sealed interface BootstrapState {
    data object Idle : BootstrapState
    data object Resolving : BootstrapState
    data class Downloading(val downloaded: Long, val total: Long, val release: BootstrapRelease? = null) : BootstrapState {
        val percent: Int get() = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
    }
    data class Verifying(val release: BootstrapRelease? = null) : BootstrapState
    data class Ready(val release: BootstrapRelease? = null, val sha256: String? = null) : BootstrapState
    data class Error(val kind: BootstrapFailure, val release: BootstrapRelease? = null) : BootstrapState
}

enum class BootstrapUserAction { NONE, DOWNLOAD, INSTALL }

/** Единое правило кнопки: ошибка/Idle → новая загрузка, Ready/INSTALL_DENIED с файлом → установка. */
fun bootstrapUserAction(state: BootstrapState, hasPendingFile: Boolean): BootstrapUserAction = when (state) {
    is BootstrapState.Resolving, is BootstrapState.Downloading, is BootstrapState.Verifying -> BootstrapUserAction.NONE
    is BootstrapState.Ready -> if (hasPendingFile) BootstrapUserAction.INSTALL else BootstrapUserAction.DOWNLOAD
    is BootstrapState.Error -> if (state.kind == BootstrapFailure.INSTALL_DENIED && hasPendingFile) BootstrapUserAction.INSTALL else BootstrapUserAction.DOWNLOAD
    BootstrapState.Idle -> BootstrapUserAction.DOWNLOAD
}

fun bootstrapButtonLabel(state: BootstrapState): String = when (state) {
    BootstrapState.Idle -> BootstrapText.BUTTON
    BootstrapState.Resolving -> "ПОИСК РЕЛИЗА…"
    is BootstrapState.Downloading -> "СКАЧИВАНИЕ… ${state.percent}%"
    is BootstrapState.Verifying -> "ПРОВЕРКА SHA-256…"
    is BootstrapState.Ready -> "УСТАНОВИТЬ"
    is BootstrapState.Error -> "ПОВТОРИТЬ"
}

fun bootstrapReleaseInfo(state: BootstrapState): String? {
    val release = when (state) {
        is BootstrapState.Downloading -> state.release
        is BootstrapState.Verifying -> state.release
        is BootstrapState.Ready -> state.release
        is BootstrapState.Error -> state.release
        else -> null
    } ?: return null
    return "${release.tagName} · ${release.assetName}"
}

fun bootstrapStatusText(state: BootstrapState): String = when (state) {
    BootstrapState.Idle -> ""
    BootstrapState.Resolving -> "Проверка актуального релиза…"
    is BootstrapState.Downloading -> "Загрузка: ${state.downloaded / 1024} / ${state.total / 1024} КБ"
    is BootstrapState.Verifying -> "Проверка SHA-256 по latest.json…"
    is BootstrapState.Ready -> state.sha256?.let { "SHA-256 совпал с latest.json: $it" } ?: "Готово к установке"
    is BootstrapState.Error -> when (state.kind) {
        BootstrapFailure.NETWORK -> "нет сети"
        BootstrapFailure.NOT_FOUND -> "релиз не найден"
        BootstrapFailure.DOWNLOAD_INTERRUPTED -> "скачивание прервано"
        BootstrapFailure.SHA_MISMATCH -> "SHA-256 не совпал с latest.json"
        BootstrapFailure.MANIFEST_MISMATCH -> "latest.json не соответствует выбранному релизу"
        BootstrapFailure.INSTALL_DENIED -> "установка не разрешена"
        BootstrapFailure.OTHER -> "не удалось получить приложение. Повторите."
    }
}

/** HTTP статус получения метаданных: 404 → «релиз не найден», остальное — сеть. */
fun metadataFailureForHttp(code: Int): BootstrapFailure = if (code == 404) BootstrapFailure.NOT_FOUND else BootstrapFailure.NETWORK

/** Проверка полноты потока: недобор байт — это именно «скачивание прервано». */
fun downloadFailureFor(expected: Long, received: Long, completedNormally: Boolean): BootstrapFailure? =
    if (!completedNormally || expected <= 0 || received != expected) BootstrapFailure.DOWNLOAD_INTERRUPTED else null
