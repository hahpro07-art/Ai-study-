package com.example.core

import androidx.compose.runtime.mutableStateOf

/** Legacy composables pass an Arabic flag. Keep their other branch reactive to locale changes.
 * Background work and widgets pass their own saved AppLanguage explicitly. */
internal object UiLocaleState {
    private val active = mutableStateOf(AppLanguage.EN)
    val current: AppLanguage get() = active.value

    fun set(language: AppLanguage) {
        active.value = language.resolved()
    }
}

/** Only app-owned copy is eligible for lookup. Arguments and document text stay untouched. */
internal fun uiLabel(source: String, language: AppLanguage = UiLocaleState.current): String {
    val locale = language.resolved()
    if (locale == AppLanguage.EN || locale == AppLanguage.AR) return source
    val index = UiCatalog.index
    val labels = UiCatalog.rows(locale)
    index[source]?.let { return labels[it] }
    // Diagnostics and model labels can include punctuation in the supplied string.
    val start = source.indexOfFirst { it.isLetterOrDigit() }
    if (start < 0) return source
    val end = source.indexOfLast { it.isLetterOrDigit() } + 1
    val key = source.substring(start, end)
    val id = index[key] ?: return source
    return source.replaceRange(start, end, labels[id])
}

/** Source chips use the compact English citation form, e.g. p.4. */
internal fun sourcePagePrefix(): String = when (val language = UiLocaleState.current) {
    AppLanguage.AR, AppLanguage.EN -> "p."
    else -> uiLabel("Page", language) + " "
}
