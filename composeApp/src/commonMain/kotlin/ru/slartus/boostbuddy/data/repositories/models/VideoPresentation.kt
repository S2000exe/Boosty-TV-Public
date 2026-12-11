package ru.slartus.boostbuddy.data.repositories.models

private val whitespace = Regex("\\s+")
private val fileExtension = Regex("(?i)\\.(mp4|mov|mkv|m4v|avi|webm|mts|m2ts|mxf)$")
private val technicalName = Regex("(?i)^(?:vid(?:eo)?|img|dsc|dji|pxl|gopr|gx|gh)[ _-]*[0-9][0-9_ -]*$")

internal fun videoDisplayTitle(postTitle: String?, videoTitle: String, index: Int = 0, count: Int = 1): String {
    val title = postTitle.orEmpty().compactText().takeIf { it.isNotBlank() && !it.looksLikeFileName() }
    val clip = videoTitle.compactText().takeIf { it.isNotBlank() && !it.looksLikeFileName() }
    return when {
        title != null && count > 1 -> "$title · Видео ${index + 1}"
        title != null -> title
        clip != null -> clip
        count > 1 -> "Видео ${index + 1}"
        else -> "Видео"
    }
}

internal fun Post.videoDescription(): String? {
    if (!hasAccess) return null
    return sequenceOf(data, teaser).map { blocks ->
        blocks.asSequence().mapNotNull {
            when (it) {
                is Content.Text -> it.content?.text
                is Content.AnnotatedText -> it.content.text
                else -> null
            }
        }.map { it.compactText() }
            .filter { it.isNotBlank() && !it.equals(title.compactText(), ignoreCase = true) }
            .joinToString(" ")
    }.firstOrNull { it.isNotBlank() }?.let {
        if (it.length <= 250) it else it.take(249).substringBeforeLast(" ", it.take(249)).trimEnd() + "…"
    }
}

private fun String.compactText(): String = trim().replace(whitespace, " ")

private fun String.looksLikeFileName(): Boolean = fileExtension.containsMatchIn(this) || technicalName.matches(this)
