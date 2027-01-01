package com.example.core

import org.junit.Assert.*
import org.junit.Test

class UiCatalogTest {
    @Test fun allSupportedLocalesHaveCompleteRows() {
        val supported = AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }
        assertEquals(30, supported.size)
        for (locale in supported) {
            val strings = stringsFor(locale)
            val name = "المقرر-漢字-42.pdf"
            val last = strings.lastReadLabel(name, 183)
            assertTrue(locale.code, last.contains(name) && last.contains("183"))
            assertTrue(locale.code, strings.pageIndicator(37, 984).contains("984"))
            if (locale == AppLanguage.EN || locale == AppLanguage.AR) continue
            val rows = UiCatalog.rows(locale)
            assertEquals(locale.code, UiCatalog.index.size, rows.size)
            assertTrue(locale.code, rows.none { it.isBlank() || it.contains("***") })
            assertEquals(locale.code, strings.cancel, uiLabel("Cancel", locale))
            assertEquals(locale.code, strings.save, uiLabel("Save", locale))
            assertNotEquals(locale.code, uiLabel("Delete account permanently", locale),
                uiLabel("Cancel deletion and keep account", locale))
            assertTrue(locale.code, uiLabel("Check your key and Gemini permissions", locale).contains("Gemini"))
            assertEquals(name, uiLabel(name, locale))
        }
    }

    @Test fun readerActionsAreLocalizedAndDistinct() {
        for (locale in AppLanguage.entries.filterNot { it == AppLanguage.SYSTEM }) {
            val labels = ReaderCopy.entries.map { readerCopy(it, locale) }
            assertTrue(locale.code, labels.all { it.isNotBlank() })
            assertEquals(locale.code, labels.size, labels.distinct().size)
        }
        assertEquals("إيماءات القلم", readerCopy(ReaderCopy.PEN_GESTURES, AppLanguage.AR))
        assertEquals("Capture page", readerCopy(ReaderCopy.PAGE_SNAPSHOT, AppLanguage.EN))
    }

    @Test fun languageChangesRefreshDialogsWithoutChangingOriginalEnglish() {
        val saved = UiLocaleState.current
        try {
            UiLocaleState.set(AppLanguage.ZH_HANT)
            assertEquals("關閉", uiLabel("Close"))
            UiLocaleState.set(AppLanguage.ES)
            assertEquals("Cerrar", uiLabel("Close"))
            assertEquals("Close", uiLabel("Close", AppLanguage.EN))
            assertEquals("取消", uiLabel("Cancel", AppLanguage.ZH_HANT))
        } finally {
            UiLocaleState.set(saved)
        }
    }
}
