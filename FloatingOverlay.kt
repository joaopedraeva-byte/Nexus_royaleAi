
package br.com.nexusroyale

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Janela pequena e arrastável. Não injeta eventos nem interage com o jogo. */
class FloatingOverlay(
    private val context: Context,
    private val memory: GameMemory
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var content: TextView? = null

    fun show() {
        if (root != null) return

        val type =
            if (Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

        val text = TextView(context).apply {
            text = "NEXUS ROYALE\nAguardando quadro..."
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(14, 12, 14, 12)
            setBackgroundColor(0xE6202020.toInt())
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            setOnTouchListener(DragTouchListener())
        }

        val layoutParams = WindowManager.LayoutParams(
            (context.resources.displayMetrics.widthPixels * 0.72f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 12
            y = 120
        }

        try {
            windowManager.addView(container, layoutParams)
            root = container
            content = text
            params = layoutParams
        } catch (e: Exception) {
            android.util.Log.e(
                "NexusRoyale",
                "Não foi possível mostrar sobreposição",
                e
            )
        }
    }

    fun update(
        snapshot: GameSnapshot,
        enemyElixir: Int,
        archetype: String
    ) {
        val cardText = snapshot.cards.joinToString(" | ") {
            "${it.name} ${it.confidence}%"
        }

        val value = "NEXUS ROYALE\n" +
            "Sugestão: ${snapshot.suggestion}\n" +
            "Posição: ${snapshot.position}\n" +
            "Motivo: ${snapshot.reason}\n" +
            "Confiança: ${snapshot.confidence}%\n" +
            "Elixir: ${snapshot.elixir ?: "?"} | Oponente: ~$enemyElixir\n" +
            "Deck: $archetype\n" +
            "Mão: $cardText\n" +
            "Alerta: ${snapshot.alert}"

        content?.post {
            content?.text = value
        }
    }

    fun hide() {
        try {
            root?.let {
                windowManager.removeView(it)
            }
        } catch (_: Exception) {
        }

        root = null
        content = null
        params = null
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f

        override fun onTouch(
            view: View,
            event: MotionEvent
        ): Boolean {
            val p = params ?: return false

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x
                    startY = p.y
                    touchX = event.rawX
                    touchY = event.rawY
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    p.x = startX + (event.rawX - touchX).toInt()
                    p.y = startY + (event.rawY - touchY).toInt()

                    try {
                        // Correção: root pode ser nulo.
                        root?.let {
                            windowManager.updateViewLayout(it, p)
                        }
                    } catch (_: Exception) {
                    }

                    return true
                }
            }

            return true
        }
    }
}
