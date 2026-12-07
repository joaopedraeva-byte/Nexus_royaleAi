package br.com.nexusroyale

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Estado local simplificado: estimativa de elixir e tabela de valores por estado/ação. */
class GameMemory(context: Context) {
    private val prefs = context.getSharedPreferences("match_memory", Context.MODE_PRIVATE)
    private var enemyElixir = prefs.getFloat("enemy_elixir", 5f).toDouble()
    private var lastUpdate = System.currentTimeMillis()
    private val revealed = mutableListOf<String>()

    fun updateEnemyElixir(opponentCardCost: Int? = null): Int {
        val now = System.currentTimeMillis()
        val elapsed = max(0L, now - lastUpdate) / 1000.0
        enemyElixir = min(10.0, enemyElixir + elapsed / 2.8)
        if (opponentCardCost != null) enemyElixir = max(0.0, enemyElixir - opponentCardCost)
        lastUpdate = now
        prefs.edit().putFloat("enemy_elixir", enemyElixir.toFloat()).apply()
        return enemyElixir.toInt()
    }

    fun addRevealedCard(name: String) {
        if (name.isNotBlank() && !revealed.contains(name)) revealed.add(name)
    }

    fun archetype(): String {
        val text = revealed.joinToString(" ").lowercase()
        val scores = mapOf(
            "Ciclo rápido" to listOf("esqueleto", "espírito", "corredor", "mineiro"),
            "Bait" to listOf("barril", "princesa", "gangue", "goblin"),
            "Beatdown" to listOf("golem", "gigante", "lava", "pekka"),
            "Controle" to listOf("veneno", "tornado", "cemitério", "foguete")
        ).mapValues { (_, keys) -> keys.count { text.contains(it) } }
        val best = scores.maxByOrNull { it.value }
        return if (best != null && best.value >= 2) best.key else "Desconhecido"
    }

    fun learn(state: String, action: String, reward: Float) {
        val key = "q_${state}_${action}".replace(Regex("[^A-Za-z0-9_]"), "_")
        val old = prefs.getFloat(key, 0f)
        val updated = old + 0.12f * (reward - old)
        prefs.edit()
            .putFloat(key, updated)
            .putInt("decisions", prefs.getInt("decisions", 0) + 1)
            .apply()
    }

    fun value(state: String, action: String): Float {
        val key = "q_${state}_${action}".replace(Regex("[^A-Za-z0-9_]"), "_")
        return prefs.getFloat(key, 0f)
    }

    fun saveResult(won: Boolean) {
        val wins = prefs.getInt("wins", 0) + if (won) 1 else 0
        val losses = prefs.getInt("losses", 0) + if (won) 0 else 1
        val history = try { JSONArray(prefs.getString("history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        history.put(JSONObject().put("time", System.currentTimeMillis()).put("won", won).put("archetype", archetype()))
        while (history.length() > 100) history.remove(0)
        prefs.edit().putInt("wins", wins).putInt("losses", losses).putString("history", history.toString()).apply()
    }

    fun report(): String {
        val wins = prefs.getInt("wins", 0)
        val losses = prefs.getInt("losses", 0)
        val total = wins + losses
        val rate = if (total == 0) 0 else wins * 100 / total
        val decisions = prefs.getInt("decisions", 0)
        val exploration = max(0.02, 0.15 / sqrt(1.0 + decisions / 20.0))
        return "Partidas: $total | Vitórias: $wins | Derrotas: $losses | Aproveitamento: $rate% | Decisões aprendidas: $decisions | Exploração: %.2f".format(exploration)
    }
}
