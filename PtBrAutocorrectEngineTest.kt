package com.example.teclado

import com.example.teclado.autocorrect.PtBrAutocorrectEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PtBrAutocorrectEngineTest {

    private val engine = PtBrAutocorrectEngine()

    @Test
    fun `restores common pt-BR accents while preserving case`() {
        val ola = engine.analyzeCurrentWord("ola")
        assertEquals("olá", ola.autoCorrection)

        val lower = engine.analyzeCurrentWord("voce")
        assertEquals("você", lower.autoCorrection)

        val capitalized = engine.analyzeCurrentWord("Nao")
        assertEquals("Não", capitalized.autoCorrection)

        val allCaps = engine.analyzeCurrentWord("AMANHA")
        assertEquals("AMANHÃ", allCaps.autoCorrection)

        val missingTail = engine.analyzeCurrentWord("comig")
        assertEquals("comigo", missingTail.autoCorrection)
    }

    @Test
    fun `fixes transposed and adjacent QWERTY typos in Portuguese`() {
        assertEquals("você", engine.analyzeCurrentWord("vcoe").autoCorrection)
        assertEquals("porque", engine.analyzeCurrentWord("poruqe").autoCorrection)
        assertEquals("obrigado", engine.analyzeCurrentWord("obirgado").autoCorrection)
        assertEquals("que", engine.analyzeCurrentWord("qeu").autoCorrection)
    }

    @Test
    fun `does not force-replace ambiguous valid words but suggests accents`() {
        val res = engine.analyzeCurrentWord("esta")
        assertNull(res.autoCorrection)
        assertTrue(res.suggestions.contains("está"))

        val eRes = engine.analyzeCurrentWord("e")
        assertNull(eRes.autoCorrection)
        assertTrue(eRes.suggestions.contains("é"))
    }

    @Test
    fun `respects user learned words without autocorrecting`() {
        val res = engine.analyzeCurrentWord("nadson", userWords = setOf("nadson"))
        assertNull(res.autoCorrection)
        assertEquals("nadson", res.suggestions.first())
    }

    @Test
    fun `predicts next words for common Portuguese bigrams`() {
        val afterBom = engine.predictNextWords("bom")
        assertTrue(afterBom.contains("dia"))

        val afterTudo = engine.predictNextWords("Tudo")
        assertTrue(afterTudo.contains("bem"))
    }
}
