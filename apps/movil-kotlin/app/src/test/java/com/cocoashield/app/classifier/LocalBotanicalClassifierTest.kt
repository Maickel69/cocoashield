package com.cocoashield.app.classifier

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalBotanicalClassifierTest {

    @Test
    fun `high white spore ratio classifies as Monilia`() {
        val result = LocalBotanicalClassifier.classifyFromRatios(
            BotanicalFeatureRatios(
                whiteSporeRatio = 0.25f,
                blackRotRatio = 0.02f,
                witheredBrownRatio = 0.05f,
                healthyGreenRatio = 0.10f,
                healthyYellowRatio = 0.02f,
                edgeDensity = 0.12f
            )
        )
        assertEquals("Monilia", result.disease)
        assertEquals("Crítica", result.severity)
        assertTrue(result.certainty in 72..94)
    }

    @Test
    fun `high black rot ratio classifies as Mazorca Negra`() {
        val result = LocalBotanicalClassifier.classifyFromRatios(
            BotanicalFeatureRatios(
                whiteSporeRatio = 0.01f,
                blackRotRatio = 0.42f,
                witheredBrownRatio = 0.05f,
                healthyGreenRatio = 0.08f,
                healthyYellowRatio = 0.01f,
                edgeDensity = 0.15f
            )
        )
        assertEquals("Mazorca Negra", result.disease)
        assertEquals("Alta", result.severity)
        assertTrue(result.certainty in 72..94)
    }

    @Test
    fun `high withered brown and edge density classifies as Escoba de Bruja`() {
        val result = LocalBotanicalClassifier.classifyFromRatios(
            BotanicalFeatureRatios(
                whiteSporeRatio = 0.01f,
                blackRotRatio = 0.03f,
                witheredBrownRatio = 0.35f,
                healthyGreenRatio = 0.10f,
                healthyYellowRatio = 0.02f,
                edgeDensity = 0.42f
            )
        )
        assertEquals("Escoba de Bruja", result.disease)
        assertEquals("Alta", result.severity)
        assertTrue(result.certainty in 72..94)
    }

    @Test
    fun `high healthy green and yellow without lesions classifies as Sano`() {
        val result = LocalBotanicalClassifier.classifyFromRatios(
            BotanicalFeatureRatios(
                whiteSporeRatio = 0.005f,
                blackRotRatio = 0.01f,
                witheredBrownRatio = 0.02f,
                healthyGreenRatio = 0.55f,
                healthyYellowRatio = 0.20f,
                edgeDensity = 0.10f
            )
        )
        assertEquals("Sano", result.disease)
        assertEquals("Ninguna", result.severity)
        assertTrue(result.certainty in 72..94)
    }

    @Test
    fun `non botanical object like laptop classifies as No es cacao`() {
        val result = LocalBotanicalClassifier.classifyFromRatios(
            BotanicalFeatureRatios(
                whiteSporeRatio = 0.01f,
                blackRotRatio = 0.05f,
                witheredBrownRatio = 0.01f,
                healthyGreenRatio = 0.01f,
                healthyYellowRatio = 0.0f,
                edgeDensity = 0.25f
            )
        )
        assertEquals("No es cacao", result.disease)
        assertEquals("No aplica", result.severity)
    }
}
