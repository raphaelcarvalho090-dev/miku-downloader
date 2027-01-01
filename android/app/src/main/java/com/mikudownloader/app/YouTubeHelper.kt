package com.mikudownloader.app

import android.net.Uri

object YouTubeHelper {

    const val DEFAULT_QUALITY = "Melhor qualidade"

    val STANDARD_QUALITIES = listOf(
        DEFAULT_QUALITY,
        "1080p",
        "720p",
        "480p",
        "360p"
    )

    private val YOUTUBE_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com"
    )

    private val ANSI_REGEX = Regex("\\u001B\\[[0-9;]*[a-zA-Z]")
    private val HEIGHT_REGEX = Regex("(\\d{3,4})p")

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun isValidYouTubeUrl(rawUrl: String): Boolean {
        val normalized = normalizeUrl(rawUrl)
        if (normalized.isEmpty()) return false

        val uri = try {
            Uri.parse(normalized)
        } catch (_: Exception) {
            return false
        }

        val host = uri.host?.lowercase() ?: return false
        if (host !in YOUTUBE_HOSTS) return false

        val path = uri.path?.lowercase() ?: return false
        if (host == "youtu.be" || host == "www.youtu.be") {
            return path.trim('/').isNotEmpty()
        }

        return when {
            path == "/watch" -> !uri.getQueryParameter("v").isNullOrBlank()
            path.startsWith("/shorts/") ||
                path.startsWith("/live/") ||
                path.startsWith("/embed/") ||
                path.startsWith("/v/") -> path.trim('/').split('/').size >= 2
            else -> false
        }
    }

    fun parseHeight(qualityLabel: String): Int? {
        return HEIGHT_REGEX.find(qualityLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun buildFormatSelector(audioOnly: Boolean, qualityLabel: String, hasFfmpeg: Boolean): String {
        if (audioOnly) {
            return if (hasFfmpeg) {
                "bestaudio/best"
            } else {
                "bestaudio[ext=m4a]/bestaudio/best"
            }
        }

        val height = parseHeight(qualityLabel)
        return if (hasFfmpeg) {
            if (height != null) {
                "bestvideo[height<=$height][ext=mp4]+bestaudio[ext=m4a]/" +
                    "bestvideo[height<=$height]+bestaudio/" +
                    "best[height<=$height]/best"
            } else {
                "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
            }
        } else {
            if (height != null) {
                "best[height<=$height][ext=mp4][vcodec!=none][acodec!=none]/" +
                    "best[height<=$height][vcodec!=none][acodec!=none]/" +
                    "best[ext=mp4]/best"
            } else {
                "best[ext=mp4][vcodec!=none][acodec!=none]/best[vcodec!=none][acodec!=none]/best"
            }
        }
    }

    fun friendlyErrorMessage(throwable: Throwable): String {
        val raw = ANSI_REGEX.replace(throwable.message.orEmpty(), "").trim()
        val low = raw.lowercase()

        return when {
            "private video" in low || "this video is private" in low ->
                "Este vídeo é privado e não pode ser baixado."
            "video unavailable" in low || "unavailable" in low || "has been removed" in low ->
                "Vídeo indisponível ou removido do YouTube."
            "sign in to confirm your age" in low || "age-restricted" in low || "not a bot" in low ->
                "O YouTube exigiu login ou verificação para este vídeo."
            "not available in your country" in low || "geo" in low ->
                "Este vídeo não está disponível na sua região."
            "is not a valid url" in low || "unsupported url" in low || "no video formats" in low ->
                "Link inválido ou vídeo não suportado."
            listOf(
                "unknownhost",
                "unable to resolve",
                "connection",
                "timed out",
                "timeout",
                "network is unreachable",
                "ssl",
                "unable to download webpage",
                "failed to connect"
            ).any { it in low } ->
                "Falha de conexão. Verifique sua internet e tente novamente."
            "no space left" in low ->
                "Espaço insuficiente no celular para salvar o arquivo."
            "permission denied" in low ->
                "Sem permissão para salvar na pasta Downloads."
            raw.isNotEmpty() -> {
                val clean = raw
                    .replace(Regex("^ERROR:\\s*(\\[[^\\]]+\\]\\s*[^:]*:\\s*)?", RegexOption.IGNORE_CASE), "")
                    .lineSequence()
                    .firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (clean.length > 90) clean.take(87).trimEnd() + "…"
                else clean.ifEmpty { "Não foi possível concluir o download." }
            }
            else -> "Não foi possível concluir o download. Tente novamente."
        }
    }

    fun shorten(text: String, maxLen: Int = 58): String {
        return if (text.length <= maxLen) text else text.take(maxLen - 1).trimEnd() + "…"
    }
}
