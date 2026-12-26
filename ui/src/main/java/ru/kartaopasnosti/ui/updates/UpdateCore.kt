package ru.kartaopasnosti.ui.updates

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val UPDATE_REPOSITORY = "Podrivnik42/karta-opasnosti-snapshot"
const val UPDATE_API_URL = "https://api.github.com/repos/$UPDATE_REPOSITORY/releases/latest"
/** v0.10.23: основной канал обновлений — статический манифест на Pages, без API rate limit. */
const val UPDATE_MANIFEST_URL = "https://podrivnik42.github.io/karta-opasnosti-snapshot/latest.json"
const val UPDATE_DOWNLOAD_PREFIX = "https://github.com/$UPDATE_REPOSITORY/releases/download/"

data class UpdateRelease(
    val tagName: String,
    val code: Int?,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String?,
    val notes: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: UpdateRelease) : UpdateState
    data class Downloading(val downloaded: Long, val total: Long) : UpdateState {
        val percent: Int get() = if (total > 0) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
    }
    data object Verifying : UpdateState
    data class PermissionRequired(val release: UpdateRelease) : UpdateState
    data object Installing : UpdateState
    data class Error(val message: String) : UpdateState
}

fun parseReleaseCode(notes: String): Int? =
    Regex("""(?:^|\s)code=(\d+)(?:\s|$)""").find(notes)?.groupValues?.get(1)?.toIntOrNull()

fun parseLatestRelease(raw: String): UpdateRelease {
    val root = Json.parseToJsonElement(raw).jsonObject
    val tag = root["tag_name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        ?: error("В ответе нет tag_name")
    val notes = root["body"]?.jsonPrimitive?.content ?: ""
    val asset = root["assets"]?.jsonArray?.firstOrNull()?.jsonObject
        ?: error("В релизе нет APK")
    val url = asset["browser_download_url"]?.jsonPrimitive?.content.orEmpty()
    require(isAllowedUpdateUrl(url)) { "Недопустимый адрес загрузки" }
    val size = asset["size"]?.jsonPrimitive?.content?.toLongOrNull()
        ?: error("Не указан размер APK")
    require(size > 0L) { "Некорректный размер APK" }
    val digest = asset["digest"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
    return UpdateRelease(tag, parseReleaseCode(notes), url, size, digest, notes)
}

fun isAllowedUpdateUrl(url: String): Boolean =
    url.startsWith(UPDATE_DOWNLOAD_PREFIX) && !url.contains("..") && url.endsWith(".apk")

/** Строгий парсер latest.json со schema code/versionName/url/sha256/size_bytes/notes. */
fun parseUpdateManifest(raw: String): UpdateRelease {
    val root = Json.parseToJsonElement(raw).jsonObject
    val code = root["code"]?.jsonPrimitive?.content?.toIntOrNull()
        ?: error("В latest.json нет code")
    require(code > 0) { "Некорректный code" }
    val version = root["versionName"]?.jsonPrimitive?.content?.trim()?.removePrefix("v").orEmpty()
    require(version.isNotBlank()) { "В latest.json нет versionName" }
    val url = root["url"]?.jsonPrimitive?.content.orEmpty()
    require(isAllowedUpdateUrl(url)) { "Недопустимый адрес загрузки" }
    val hex = root["sha256"]?.jsonPrimitive?.content?.trim()?.lowercase().orEmpty()
    require(hex.length == 64 && hex.all { it in "0123456789abcdef" }) { "Некорректный sha256" }
    val size = root["size_bytes"]?.jsonPrimitive?.content?.toLongOrNull() ?: error("В latest.json нет size_bytes")
    require(size > 0L) { "Некорректный размер APK" }
    val notes = root["notes"]?.jsonPrimitive?.content.orEmpty()
    return UpdateRelease("v$version", code, url, size, "sha256:$hex", notes)
}

/** Основной канал latest.json; при любой сетевой/HTTP/parse-ошибке — старый releases/latest. */
fun loadLatestWithFallback(
    manifest: () -> UpdateRelease,
    apiFallback: () -> UpdateRelease,
): UpdateRelease = try {
    manifest()
} catch (e: CancellationException) {
    throw e
} catch (_: Throwable) {
    apiFallback()
}

fun isUpdateAvailable(release: UpdateRelease, currentCode: Int): Boolean =
    release.code != null && release.code > currentCode

fun isCurrentRelease(release: UpdateRelease, currentCode: Int, currentName: String): Boolean =
    (release.code != null && release.code <= currentCode) ||
        (release.code == null && versionAtMost(release.tagName.removePrefix("v"), currentName))

private fun versionAtMost(tagVersion: String, currentName: String): Boolean {
    val a = tagVersion.split('.').map { it.toIntOrNull() ?: return false }
    val b = currentName.split('.').map { it.toIntOrNull() ?: return false }
    val n = maxOf(a.size, b.size)
    for (i in 0 until n) {
        val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
        if (x != y) return x < y
    }
    return true
}

fun parseDigestHex(digest: String?): String? {
    val value = digest?.trim()?.lowercase() ?: return null
    if (!value.startsWith("sha256:")) return null
    val hex = value.removePrefix("sha256:")
    return hex.takeIf { it.length == 64 && it.all { c -> c in "0123456789abcdef" } }
}

fun sha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

fun verifyApkSha256(file: File, digest: String?): Boolean {
    val expected = parseDigestHex(digest) ?: return false
    return file.isFile && sha256Hex(file) == expected
}

fun updateErrorMessage(error: Throwable): String = when (error) {
    is IOException -> "Нет соединения"
    else -> "Ошибка: ${error.message ?: error.javaClass.simpleName}"
}

fun updateStatusText(state: UpdateState, currentLabel: String): String = when (state) {
    UpdateState.Idle -> "Проверьте наличие новой версии"
    UpdateState.Checking -> "Проверка обновлений…"
    UpdateState.UpToDate -> "Вы последней версии"
    is UpdateState.Available -> "Доступно: ${state.release.tagName} (сборка ${state.release.code ?: "?"}), " +
        "${"%.1f".format(java.util.Locale.US, state.release.sizeBytes / 1_048_576.0)} МБ"
    is UpdateState.Downloading -> "Скачивание… ${state.percent}%"
    UpdateState.Verifying -> "Проверка SHA-256…"
    is UpdateState.PermissionRequired -> "Установка не разрешена. Нажмите «Разрешить установку»."
    UpdateState.Installing -> "Установка запущена"
    is UpdateState.Error -> state.message
}
