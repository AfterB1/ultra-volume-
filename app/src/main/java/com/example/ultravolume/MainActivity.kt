package com.example.ultravolume

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var valueText: TextView
    private lateinit var statusText: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var toggleButton: Button
    private var effectEnabled = false
    private var selectedPercent = 10
    private var globalEffect: DynamicsProcessing? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080A0D.toInt()
        window.navigationBarColor = 0xFF080A0D.toInt()
        buildInterface()
        updateToggle()
        updateValueLabel()
        statusText.text = "Нажми «Включить», чтобы попробовать системное снижение звука."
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
        root.addView(text("SYSTEM-WIDE QUIET MODE", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        root.addView(space(10))
        valueText = text("10%", 54f, 0xFFFFFFFF.toInt(), true)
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
                    if (effectEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) applyGlobalEffect()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(volumeBar, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(space(6))
        root.addView(text("0% — почти без звука     100% — без снижения", 11f, 0xFF9299A3.toInt()), matchWrap())
        root.addView(space(24))

        toggleButton = Button(this).apply {
            isAllCaps = false
            textSize = 15f
            setOnClickListener {
                if (effectEnabled) disableGlobalEffect()
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) enableGlobalEffect()
                else statusText.text = "Для этого эффекта требуется Android 9 или новее."
            }
        }
        root.addView(toggleButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        root.addView(space(20))
        statusText = text("Готово к запуску", 13f, 0xFFB7BDC6.toInt())
        root.addView(statusText, matchWrap())
        root.addView(space(22))
        root.addView(text(
            "Экспериментальный системный аудиоэффект. Android и прошивка Honor могут не разрешить обработку общего звукового выхода. Если эффект не поддерживается, приложение покажет сообщение. Совместимость со всеми приложениями не гарантируется.",
            12f, 0xFF858D98.toInt()
        ), matchWrap())
        setContentView(root)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun enableGlobalEffect() {
        try {
            val effect = DynamicsProcessing(0, 0)
            effect.setInputGainAllChannelsTo(gainDbForPercent(selectedPercent))
            effect.enabled = true
            if (!effect.hasControl()) {
                effect.enabled = false
                effect.release()
                statusText.text = "Система не передала приложению управление общим аудиоэффектом. Универсальный режим недоступен на этой прошивке."
                effectEnabled = false
                updateToggle()
                return
            }
            globalEffect?.release()
            globalEffect = effect
            effectEnabled = true
            statusText.text = "Эффект создан. Проверь звук в другом приложении; работа зависит от прошивки Honor."
            updateToggle()
        } catch (e: Exception) {
            globalEffect?.release()
            globalEffect = null
            effectEnabled = false
            updateToggle()
            statusText.text = "Android/Honor не разрешил системный эффект (" + e.javaClass.simpleName + "). Другие приложения не изменены."
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyGlobalEffect() {
        try {
            val effect = globalEffect
            if (effect == null || !effect.hasControl()) {
                statusText.text = "Нет управления системным эффектом. Попробуй выключить и включить его снова."
                return
            }
            effect.setInputGainAllChannelsTo(gainDbForPercent(selectedPercent))
            statusText.text = "Уровень эффекта обновлён. Проверь звук в другом приложении."
        } catch (e: Exception) {
            statusText.text = "Не удалось изменить системный эффект: " + e.javaClass.simpleName + "."
        }
    }

    private fun disableGlobalEffect() {
        try {
            globalEffect?.enabled = false
            globalEffect?.release()
        } catch (_: Exception) {}
        globalEffect = null
        effectEnabled = false
        statusText.text = "Эффект выключен."
        updateToggle()
    }

    private fun gainDbForPercent(percent: Int): Float =
        -60f + (percent.coerceIn(0, 100) / 100f) * 60f

    private fun updateValueLabel() { valueText.text = "$selectedPercent%" }

    private fun updateToggle() {
        toggleButton.text = if (effectEnabled) "ВЫКЛЮЧИТЬ ЭФФЕКТ" else "ВКЛЮЧИТЬ ЭФФЕКТ"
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

    override fun onDestroy() {
        try {
            globalEffect?.enabled = false
            globalEffect?.release()
        } catch (_: Exception) {}
        globalEffect = null
        super.onDestroy()
    }
}
