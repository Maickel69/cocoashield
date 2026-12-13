package com.cocoashield.app.classifier

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class LocalDiagnosisResult(
    val disease: String,
    val scientificName: String,
    val certainty: Int,
    val severity: String,
    val treatment: String
)

data class BotanicalFeatureRatios(
    val whiteSporeRatio: Float,
    val blackRotRatio: Float,
    val witheredBrownRatio: Float,
    val healthyGreenRatio: Float,
    val healthyYellowRatio: Float,
    val edgeDensity: Float
)

object LocalBotanicalClassifier {

    fun analyze(bitmap: Bitmap): LocalDiagnosisResult {
        val sampleSize = 128
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleSize, sampleSize, true)
        val pixels = IntArray(sampleSize * sampleSize)
        scaled.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)

        var whiteSpores = 0
        var blackRot = 0
        var witheredBrown = 0
        var healthyGreen = 0
        var healthyYellow = 0
        var highEdges = 0

        val hsv = FloatArray(3)
        val total = pixels.size

        for (y in 0 until sampleSize) {
            for (x in 0 until sampleSize) {
                val idx = y * sampleSize + x
                val pixel = pixels[idx]
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)

                Color.RGBToHSV(r, g, b, hsv)
                val hue = hsv[0]        // 0..360
                val sat = hsv[1]        // 0..1
                val value = hsv[2]      // 0..1

                val isWhiteSpore = ((r > 155 && g > 155 && sat < 0.32f && value > 0.52f) ||
                    (r > 175 && g > 175 && b > 140 && sat < 0.38f))
                if (isWhiteSpore) whiteSpores++

                val isBlackRot = value < 0.22f && r < 68 && g < 62 && b < 62
                if (isBlackRot) blackRot++

                val isWitheredBrown = hue in 10f..44f && sat in 0.16f..0.75f && value in 0.16f..0.72f
                if (isWitheredBrown) witheredBrown++

                val isHealthyGreen = hue in 65f..160f && sat > 0.20f && value > 0.20f
                if (isHealthyGreen) healthyGreen++

                val isHealthyYellow = hue in 36f..64f && sat > 0.36f && value > 0.38f
                if (isHealthyYellow) healthyYellow++

                if (x + 1 < sampleSize && y + 1 < sampleSize) {
                    val right = pixels[idx + 1]
                    val down = pixels[idx + sampleSize]
                    val lum = (r * 30 + g * 59 + b * 11) / 100
                    val lumR = (Color.red(right) * 30 + Color.green(right) * 59 + Color.blue(right) * 11) / 100
                    val lumD = (Color.red(down) * 30 + Color.green(down) * 59 + Color.blue(down) * 11) / 100
                    if (abs(lum - lumR) + abs(lum - lumD) > 28) {
                        highEdges++
                    }
                }
            }
        }

        val ratios = BotanicalFeatureRatios(
            whiteSporeRatio = whiteSpores.toFloat() / total,
            blackRotRatio = blackRot.toFloat() / total,
            witheredBrownRatio = witheredBrown.toFloat() / total,
            healthyGreenRatio = healthyGreen.toFloat() / total,
            healthyYellowRatio = healthyYellow.toFloat() / total,
            edgeDensity = highEdges.toFloat() / total
        )

        return classifyFromRatios(ratios)
    }

    fun classifyFromRatios(ratios: BotanicalFeatureRatios): LocalDiagnosisResult {
        val botanicalSignal = ratios.healthyGreenRatio + ratios.healthyYellowRatio +
            ratios.witheredBrownRatio + ratios.whiteSporeRatio
        if (botanicalSignal < 0.08f && ratios.blackRotRatio < 0.14f) {
            return buildResult("No es cacao", 90)
        }

        var moniliaScore = ratios.whiteSporeRatio * 380f
        if (ratios.whiteSporeRatio > 0.045f) {
            moniliaScore += 45f
        }

        var blackPodScore = ratios.blackRotRatio * 200f
        if (ratios.blackRotRatio > 0.14f && ratios.edgeDensity < 0.34f) {
            blackPodScore += 25f
        }
        if (ratios.whiteSporeRatio > 0.045f) {
            blackPodScore = max(0f, blackPodScore - 25f)
        }

        var witchesBroomScore = ratios.witheredBrownRatio * 145f
        if (ratios.edgeDensity > 0.24f) {
            witchesBroomScore += (ratios.edgeDensity - 0.24f) * 115f
        }

        var healthyScore = ratios.healthyGreenRatio * 55f + ratios.healthyYellowRatio * 85f
        if (ratios.whiteSporeRatio < 0.025f && ratios.blackRotRatio < 0.07f && ratios.edgeDensity < 0.22f) {
            healthyScore += 30f
        }

        val scores = mapOf(
            "Monilia" to moniliaScore,
            "Mazorca Negra" to blackPodScore,
            "Escoba de Bruja" to witchesBroomScore,
            "Sano" to healthyScore
        )

        val best = scores.maxByOrNull { it.value } ?: return buildResult("Sano", 82)
        val totalScore = scores.values.sum().coerceAtLeast(1e-5f)
        val rawConfidence = ((best.value / totalScore) * 100f + 30f).roundToInt()
        val boundedConfidence = min(94, max(72, rawConfidence))

        return buildResult(best.key, boundedConfidence)
    }

    fun buildResult(disease: String, certainty: Int): LocalDiagnosisResult {
        return when (disease) {
            "Monilia" -> LocalDiagnosisResult(
                disease = "Monilia",
                scientificName = "Moniliophthora roreri",
                certainty = certainty,
                severity = "Crítica",
                treatment = "Paso 1: Retira la mazorca infectada antes de que libere esporas blancas.\n" +
                    "Paso 2: Colócala en el suelo del lote y cúbrela totalmente con hojarasca seca.\n" +
                    "Paso 3: Desinfecta herramientas de corte con alcohol al 70%."
            )
            "Mazorca Negra" -> LocalDiagnosisResult(
                disease = "Mazorca Negra",
                scientificName = "Phytophthora spp.",
                certainty = certainty,
                severity = "Alta",
                treatment = "Paso 1: Cosecha y retira todas las mazorcas con manchas oscuras necróticas.\n" +
                    "Paso 2: Realiza podas de saneamiento en ramas bajas para mejorar aireación y luz solar.\n" +
                    "Paso 3: Limpia canales de drenaje para evitar estancamiento de humedad."
            )
            "Escoba de Bruja" -> LocalDiagnosisResult(
                disease = "Escoba de Bruja",
                scientificName = "Moniliophthora perniciosa",
                certainty = certainty,
                severity = "Alta",
                treatment = "Paso 1: Corta la rama o brote afectado 25-30 cm por debajo de la deformación.\n" +
                    "Paso 2: Entierra o incinera los restos vegetales fuera del área de cultivo.\n" +
                    "Paso 3: Desinfecta las herramientas con alcohol al 70% y aplica cicatrizante."
            )
            "No es cacao" -> LocalDiagnosisResult(
                disease = "No es cacao",
                scientificName = "Imagen fuera de dominio botánico",
                certainty = certainty,
                severity = "No aplica",
                treatment = "No se detectó fruto, hoja ni rama de cacao en la fotografía.\n" +
                    "Enfoca directamente la mazorca o el brote de cacao con buena iluminación y vuelve a escanear."
            )
            else -> LocalDiagnosisResult(
                disease = "Sano",
                scientificName = "Theobroma cacao (Saludable)",
                certainty = certainty,
                severity = "Ninguna",
                treatment = "Paso 1: Continúa realizando inspecciones semanales en tus lotes.\n" +
                    "Paso 2: Mantén los pasillos limpios de maleza excesiva.\n" +
                    "Paso 3: Aplica fertilización balanceada y buenas prácticas agrícolas (BPA)."
            )
        }
    }
}
