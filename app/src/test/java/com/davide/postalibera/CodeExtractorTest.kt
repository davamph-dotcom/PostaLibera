package com.davide.postalibera

import com.davide.postalibera.core.CodeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeExtractorTest {
    @Test fun findsVerificationCodeFirst() {
        val codes = CodeExtractor.extract(
            "Ordine 88123456 confermato. Il tuo codice di verifica e' 482913, valido 10 minuti."
        )
        assertEquals("482913", codes.first())
    }

    @Test fun findsGroupedAndAlnum() {
        val codes = CodeExtractor.extract("Codice: 123-456 oppure usa AB12CD34 per accedere.")
        assertTrue(codes.contains("123-456"))
        assertTrue(codes.contains("AB12CD34"))
    }

    @Test fun ignoresYearsAndRepeats() {
        val codes = CodeExtractor.extract("Copyright 2026, telefono 0000, nessun codice qui.")
        assertTrue(codes.isEmpty())
    }

    @Test fun htmlToTextStripsTagsAndScripts() {
        val text = CodeExtractor.htmlToText(
            "<style>.a{}</style><p>Il codice &egrave; <b>135790</b></p><script>var x=999999;</script>"
        )
        assertTrue(text.contains("135790"))
        assertTrue(!text.contains("999999"))
    }
}
