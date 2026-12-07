package br.com.nexusroyale

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class CardMatch(val name: String, val confidence: Int)
data class GameSnapshot(
    val cards: List<CardMatch>,
    val elixir: Int?,
    val alert: String,
    val suggestion: String,
    val position: String,
    val reason: String,
    val confidence: Int
)

/**
 * Reconhecimento leve por hash perceptual. É uma aproximação: os PNGs em assets/cards
 * precisam ser recortes semelhantes aos ícones das cartas exibidos na mão.
 */
class GameAnalyzer(private val context: Context) {
    private data class Template(val name: String, val hash: Long)
    private val templates = mutableListOf<Template>()

    init {
        loadTemplates()
    }

    private fun loadTemplates() {
        try {
            val names = context.assets.list("cards") ?: emptyArray()
            names.filter { it.lowercase(Locale.ROOT).endsWith(".png") }.take(220).forEach { file ->
                try {
                    val bitmap = context.assets.open("cards/$file").use {
                        android.graphics.BitmapFactory.decodeStream(it)
                    } ?: return@forEach
                    templates.add(Template(file.substringBeforeLast('.'), averageHash(bitmap)))
                    bitmap.recycle()
                } catch (_: Exception) {
                    // Um template inválido não impede o carregamento dos demais.
                }
            }
        } catch (_: Exception) {
            // Pasta de assets ainda não adicionada.
        }
    }

    fun analyze(bitmap: Bitmap): GameSnapshot {
        val width = bitmap.width
        val height = bitmap.height
        val prefs = context.getSharedPreferences("calibration", Context.MODE_PRIVATE)
        val handY = prefs.getInt("hand_y", 79) / 100f
        val left = (width * 0.19f).toInt().coerceIn(0, width - 1)
        val top = (height * handY).toInt().coerceIn(0, height - 1)
        val right = (width * 0.81f).toInt().coerceAtLeast(left + 1).coerceAtMost(width)
        val bottom = (height * 0.98f).toInt().coerceAtLeast(top + 1).coerceAtMost(height)
        val slotWidth = max(1, (right - left) / 4)
        val matches = mutableListOf<CardMatch>()

        for (i in 0 until 4) {
            val x1 = left + i * slotWidth
            val x2 = if (i == 3) right else min(right, x1 + slotWidth)
            val cardBitmap = safeCrop(bitmap, x1, top, x2, bottom)
            val match = cardBitmap?.let { identify(it) } ?: CardMatch("Não reconhecida", 0)
            matches.add(match)
            cardBitmap?.recycle()
        }

        val elixir = estimateElixir(bitmap)
        val recognized = matches.filter { it.confidence >= 55 }
        val chosen = recognized.maxByOrNull { it.confidence }
        val suggestion = chosen?.name ?: "Aguardar nova leitura"
        val position = if (chosen == null) "Preserve o elixir" else "Posição defensiva segura"
        val reason = if (chosen == null) {
            "Não houve reconhecimento confiável das cartas da mão."
        } else {
            "Carta identificada com ${chosen.confidence}% de semelhança; confirme a situação da arena."
        }
        val alert = when {
            templates.isEmpty() -> "Adicione PNGs recortados em assets/cards."
            recognized.isEmpty() -> "Cartas não reconhecidas; confira a calibração."
            elixir != null && elixir >= 9 -> "Elixir alto: avalie uma jogada sem comprometer a defesa."
            else -> "Análise visual parcial; confira tropas e torres no jogo."
        }
        return GameSnapshot(matches, elixir, alert, suggestion, position, reason, chosen?.confidence ?: 0)
    }

    private fun safeCrop(src: Bitmap, l: Int, t: Int, r: Int, b: Int): Bitmap? {
        return try {
            val width = (r - l).coerceAtLeast(1)
            val height = (b - t).coerceAtLeast(1)
            Bitmap.createBitmap(src, l, t, width, height)
        } catch (_: Exception) { null }
    }

    private fun identify(bitmap: Bitmap): CardMatch {
        if (templates.isEmpty()) return CardMatch("Sem catálogo", 0)
        val hash = averageHash(bitmap)
        var bestName = "Não reconhecida"
        var best = 0
        for (template in templates) {
            val distance = java.lang.Long.bitCount(hash xor template.hash)
            val score = ((64 - distance) * 100 / 64).coerceIn(0, 100)
            if (score > best) {
                best = score
                bestName = template.name
            }
        }
        return if (best >= 45) CardMatch(bestName, best) else CardMatch("Não reconhecida", best)
    }

    private fun averageHash(bitmap: Bitmap): Long {
        val w = 8
        val h = 8
        val pixels = IntArray(w * h)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        small.recycle()
        val gray = IntArray(64) { i ->
            val c = pixels[i]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        val avg = gray.average().toInt()
        var hash = 0L
        gray.forEach { value ->
            hash = (hash shl 1) or if (value >= avg) 1L else 0L
        }
        return hash
    }

    private fun estimateElixir(bitmap: Bitmap): Int? {
        return try {
            // Barra aproximada na parte inferior. O preenchimento roxo varia com o tema/resolução.
            val y = (bitmap.height * 0.965f).toInt().coerceIn(0, bitmap.height - 1)
            val x1 = (bitmap.width * 0.30f).toInt()
            val x2 = (bitmap.width * 0.70f).toInt().coerceAtMost(bitmap.width - 1)
            var purple = 0
            val total = max(1, x2 - x1)
            for (x in x1 until x2 step max(1, total / 120)) {
                val color = bitmap.getPixel(x, y)
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)
                if (r > 65 && b > 90 && b > r * 1.05 && b > g * 0.85) purple++
            }
            (purple * 10 / max(1, min(120, total))).coerceIn(0, 10)
        } catch (_: Exception) { null }
    }
}
