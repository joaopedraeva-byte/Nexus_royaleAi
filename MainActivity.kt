package br.com.nexusroyale

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val requestCapture = 4102
    private lateinit var projectionManager: MediaProjectionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        renderHome()
    }

    private fun renderHome() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 24)
        }

        val title = TextView(this).apply {
            text = "NEXUS ROYALE"
            textSize = 26f
            setTextColor(0xFFB71C1C.toInt())
        }
        val description = TextView(this).apply {
            text = "Assistente de análise que apenas sugere jogadas.\n\n" +
                "Para funcionar, precisa de duas permissões:\n" +
                "• Exibir sobre outros apps: mostra a pequena janela flutuante.\n" +
                "• Captura de tela: permite analisar os pixels do jogo enquanto a sessão estiver ativa.\n\n" +
                "A captura é processada localmente. O app não toca na tela, não usa serviço de acessibilidade " +
                "e não envia imagens para servidores."
            textSize = 15f
            setTextColor(0xFF222222.toInt())
            setPadding(0, 24, 0, 24)
        }
        val start = Button(this).apply {
            text = "Iniciar análise"
            setOnClickListener { requestRequiredPermissions() }
        }
        val calibration = Button(this).apply {
            text = "Calibrar regiões"
            setOnClickListener { showCalibration() }
        }
        val stop = Button(this).apply {
            text = "Parar sobreposição"
            setOnClickListener {
                stopService(Intent(this@MainActivity, CaptureService::class.java))
                Toast.makeText(this@MainActivity, "Análise parada.", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(title)
        layout.addView(description)
        layout.addView(start, matchWidth())
        layout.addView(calibration, matchWidth())
        layout.addView(stop, matchWidth())
        setContentView(layout)
    }

    private fun matchWidth(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = 12
        }

    private fun requestRequiredPermissions() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            Toast.makeText(this, "Ative 'Permitir sobreposição' e volte ao app.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivityForResult(projectionManager.createScreenCaptureIntent(), requestCapture)
        } catch (e: Exception) {
            Toast.makeText(this, "Não foi possível solicitar captura: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("API de resultado compatível com Android 8+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != requestCapture) return
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Permissão de captura negada. A análise não foi iniciada.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val serviceIntent = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.ACTION_START
                putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(CaptureService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
            Toast.makeText(this, "Captura iniciada. Abra o Clash Royale.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Falha ao iniciar serviço: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showCalibration() {
        val prefs = getSharedPreferences("calibration", Context.MODE_PRIVATE)
        val current = prefs.getInt("hand_y", 79)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 10)
        }
        val label = TextView(this).apply { text = "Início vertical da mão: $current%" }
        val slider = SeekBar(this).apply {
            max = 35
            progress = (current - 65).coerceIn(0, 35)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = "Início vertical da mão: ${progress + 65}%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        container.addView(label)
        container.addView(slider)
        android.app.AlertDialog.Builder(this)
            .setTitle("Calibração rápida")
            .setMessage("Ajuste a altura aproximada da faixa das quatro cartas. O reconhecimento depende do layout e da resolução do jogo.")
            .setView(container)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Salvar") { _, _ ->
                prefs.edit().putInt("hand_y", slider.progress + 65).apply()
                Toast.makeText(this, "Calibração salva.", Toast.LENGTH_SHORT).show()
            }
            .show()
    }
}
