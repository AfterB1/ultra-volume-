package com.example.ultravolume

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var audioManager: AudioManager
    private lateinit var valueText: TextView
    private lateinit var statusText: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var toggleButton: Button
    private var effectEnabled = false
    private var selectedPercent = 100
    private var originalVolume = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        window.statusBarColor = 0xFF080A0D.toInt()
        window.navigationBarColor = 0xFF080A0D.toInt()
        selectedPercent = currentMediaPercent()
        buildInterface()
        updateValueLabel()
        updateToggle()
        statusText.text = "Готово. Регулятор меняет системную громкость мультимедиа."
    }

    private fun currentMediaPercent(): Int {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (current * 100f / max).roundToInt()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(28), dp(24), dp(20))
            setBackgroundColor(0xFF080A0D.toInt())
        }
        root.addView(text("ULTRA VOLUME", 22f, 0xFFFFFFFF.toInt(), true), matchWrap())
        root.addView(space(30))
        root.addView(text("MEDIA VOLUME", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        root.addView(space(10))
        valueText = text("$selectedPercent%", 54f, 0xFFFFFFFF.toInt(), true)
        root.addView(valueText, matchWrap())
        root.addView(space(12))
        volumeBar = SeekBar(this).apply {
            max = 100
            progress = selectedPercent
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    selectedPercent = progress
                    updateValueLabel()
                    if (fromUser && effectEnabled) applySystemVolume()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(volumeBar, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(space(6))
        root.addView(text("Управляет общей громкостью музыки и видео Android", 11f, 0xFF9299A3.toInt()), matchWrap())
        root.addView(space(24))
        toggleButton = Button(this).apply {
            isAllCaps = false
            textSize = 15f
            setOnClickListener {
                if (effectEnabled) {
                    effectEnabled = false
                    statusText.text = "Ручное управление выключено. Текущая громкость сохранена."
                } else {
                    effectEnabled = true
                    applySystemVolume()
                    statusText.text = "Системная громкость мультимедиа изменена."
                }
                updateToggle()
            }
        }
        root.addView(toggleButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        root.addView(space(20))
        statusText = text("Готово", 13f, 0xFFB7BDC6.toInt())
        root.addView(statusText, matchWrap())
        root.addView(space(22))
        root.addView(text(
            "Ограничение Android: это меняет системную громкость мультимедиа для приложений, которые используют стандартный аудиопоток. Ползунок не может опустить звук ниже минимального аппаратного уровня. Дополнительное программное ослабление звука других приложений без поддержки системы, root или специального аудиомаршрута недоступно.",
            12f, 0xFF858D98.toInt()
        ), matchWrap())
        setContentView(root)
    }

    private fun applySystemVolume() {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (selectedPercent * max / 100f).roundToInt().coerceIn(0, max)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun updateValueLabel() { valueText.text = "$selectedPercent%" }

    private fun updateToggle() {
        toggleButton.text = if (effectEnabled) "ВЫКЛЮЧИТЬ УПРАВЛЕНИЕ" else "ВКЛЮЧИТЬ УПРАВЛЕНИЕ"
        toggleButton.setTextColor(if (effectEnabled) 0xFF35D07F.toInt() else 0xFFFFFFFF.toInt())
        toggleButton.setBackgroundColor(0xFF1B2026.toInt())
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onResume() {
        super.onResume()
        if (::volumeBar.isInitialized && !effectEnabled) {
            selectedPercent = currentMediaPercent()
            volumeBar.progress = selectedPercent
            updateValueLabel()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}
