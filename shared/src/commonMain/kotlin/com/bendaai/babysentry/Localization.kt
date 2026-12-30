package com.bendaai.babysentry

import androidx.compose.runtime.*

enum class AppLanguage(val tag: String, val nativeName: String) {
    EN("en-US", "English (US)"),
    ZH("zh-Hans", "简体中文"),
    HI("hi", "हिन्दी"),
    ES("es", "Español"),
    AR("ar", "العربية"),
    RU("ru", "Русский");

    companion object {
        fun resolve(tag: String?): AppLanguage {
            val language = tag?.substringBefore('-')?.substringBefore('_')?.lowercase()
            return entries.firstOrNull { it.tag.substringBefore('-') == language } ?: EN
        }
    }
}

object Languages {
    var current by mutableStateOf(AppLanguage.EN)
        private set
    var preference by mutableStateOf<AppLanguage?>(null)
        private set

    fun configure(systemTag: String, preferredTag: String?) {
        preference = AppLanguage.entries.firstOrNull { it.tag == preferredTag }
        current = preference ?: AppLanguage.resolve(systemTag)
    }
}
