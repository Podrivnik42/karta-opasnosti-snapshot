package ru.kartaopasnosti.bootstrap

import java.io.File
import java.security.MessageDigest

data class BootstrapRelease(
    val code: Int,
    val tagName: String,
    val assetName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String,
    val notes: String,
)

private fun extractString(json: String, key: String, from: Int = 0): String? {
    val marker = "\"$key\""
    var at = json.indexOf(marker, from)
    if (at < 0) return null
    at = json.indexOf(':', at + marker.length)
    if (at < 0) return null
    at++
    while (at < json.length && json[at].isWhitespace()) at++
    if (at >= json.length || json[at] != '"') return null
    at++
    val out = StringBuilder()
    while (at < json.length) {
        val c = json[at++]
        if (c == '"') return out.toString()
        if (c == '\\') {
            if (at >= json.length) return null
            when (val e = json[at++]) {
                '"' -> out.append('"')
                '\\' -> out.append('\\')
                '/' -> out.append('/')
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> {
                    if (at + 4 > json.length) return null
                    val code = json.substring(at, at + 4).toIntOrNull(16) ?: return null
                    out.append(code.toChar())
                    at += 4
                }
                else -> return null
            }
        } else out.append(c)
    }
    return null
}

private fun extractLong(json: String, key: String, from: Int): Long? {
    val marker = "\"$key\""
    val at = json.indexOf(marker, from)
    if (at < 0) return null
    val colon = json.indexOf(':', at + marker.length)
    if (colon < 0) return null
    return Regex("\\d+").find(json, colon + 1)?.value?.toLongOrNull()
}

fun parseReleaseCode(notes: String): Int? =
    Regex("""(?:^|\s)code=(\d+)(?:\s|$)""").find(notes)?.groupValues?.get(1)?.toIntOrNull()

fun parseBootstrapRelease(json: String): BootstrapRelease? {
    val tag = extractString(json, "tag_name") ?: return null
    val notes = extractString(json, "body") ?: return null
    val code = parseReleaseCode(notes) ?: return null
    val assetsAt = json.indexOf("\"assets\"")
    if (assetsAt < 0) return null
    val assetName = extractString(json, "name", assetsAt) ?: return null
    val url = extractString(json, "browser_download_url", assetsAt) ?: return null
    val size = extractLong(json, "size", assetsAt) ?: return null
    val digest = extractString(json, "digest", assetsAt) ?: return null
    val allowed = Regex("""^karta-opasnosti_v\d+_\d{4}-\d{2}-\d{2}\.apk$""").matches(assetName)
    val allowedUrl = url.startsWith("https://github.com/Podrivnik42/karta-opasnosti-snapshot/releases/download/")
    val validDigest = Regex("""^sha256:[0-9a-fA-F]{64}$""").matches(digest)
    if (!allowed || !allowedUrl || size <= 0 || !validDigest) return null
    return BootstrapRelease(code, tag, assetName, url, size, digest, notes)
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
    if (!normalized.startsWith("sha256:")) return false
    val expected = normalized.removePrefix("sha256:")
    if (!Regex("[0-9a-f]{64}").matches(expected)) return false
    return file.isFile && sha256Hex(file) == expected
}

enum class BootstrapFailure { NETWORK, SHA_MISMATCH, INSTALL_DENIED, NOT_FOUND, OTHER }

sealed interface BootstrapState {
    data object Idle : BootstrapState
    data class Downloading(val downloaded: Long, val total: Long) : BootstrapState {
        val percent: Int get() = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
    }
    data object Verifying : BootstrapState
    data object Ready : BootstrapState
    data class Error(val kind: BootstrapFailure) : BootstrapState
}

fun bootstrapButtonLabel(state: BootstrapState): String = when (state) {
    BootstrapState.Idle -> BootstrapText.BUTTON
    is BootstrapState.Downloading -> "СКАЧИВАНИЕ… ${state.percent}%"
    BootstrapState.Verifying -> "ПРОВЕРКА SHA-256…"
    BootstrapState.Ready -> "ГОТОВО К УСТАНОВКЕ"
    is BootstrapState.Error -> if (state.kind == BootstrapFailure.NOT_FOUND) BootstrapText.BUTTON else "ПОВТОРИТЬ"
}

fun bootstrapStatusText(state: BootstrapState): String = when (state) {
    BootstrapState.Idle -> ""
    is BootstrapState.Downloading -> "Загрузка: ${state.downloaded / 1024} / ${state.total / 1024} КБ"
    BootstrapState.Verifying -> "Проверка целостности APK…"
    BootstrapState.Ready -> "Готово к установке"
    is BootstrapState.Error -> when (state.kind) {
        BootstrapFailure.NETWORK -> "Ошибка сети. Проверьте соединение и повторите."
        BootstrapFailure.SHA_MISMATCH -> "SHA не совпал. Повторите загрузку."
        BootstrapFailure.INSTALL_DENIED -> "Установка отклонена. Разрешите установку в настройках."
        BootstrapFailure.NOT_FOUND -> "Ничего не найдено, попробуйте позже"
        BootstrapFailure.OTHER -> "Не удалось получить приложение. Повторите попытку."
    }
}
