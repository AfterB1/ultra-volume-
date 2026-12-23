package com.example.ultravolume

import android.net.Uri
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var valueText: TextView
    private lateinit var statusText: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var playerView: PlayerView
    private var player: ExoPlayer? = null
    private var selectedPercent = 20
    private lateinit var systemVolumeText: TextView
    private lateinit var systemVolumeBar: SeekBar
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val systemStreams = intArrayOf(
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_ALARM,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_DTMF
    )

    private val openMedia = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Some document providers do not offer persistable permissions.
            }
            playMedia(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080A0D.toInt()
        window.navigationBarColor = 0xFF080A0D.toInt()
        buildInterface()
        updateVolume()
        syncSystemVolumeSlider()
        statusText.text = "Открой аудио- или видеофайл, чтобы слушать его тише обычного минимума."
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(0xFF080A0D.toInt())
        }

        root.addView(text("ULTRA VOLUME", 24f, 0xFFFFFFFF.toInt(), true), matchWrap())
        root.addView(space(8))
        root.addView(text("ULTRA LOW PLAYER", 12f, 0xFF35D07F.toInt(), true), matchWrap())
        root.addView(space(18))

        val openButton = Button(this).apply {
            text = "ОТКРЫТЬ МУЗЫКУ ИЛИ ВИДЕО"
            isAllCaps = false
            setOnClickListener { openMedia.launch(arrayOf("audio/*", "video/*")) }
        }
        root.addView(openButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        root.addView(space(22))

        root.addView(text("ОБЩАЯ ГРОМКОСТЬ ТЕЛЕФОНА", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        root.addView(space(6))
        systemVolumeText = text("Загрузка…", 34f, 0xFFFFFFFF.toInt(), true)
        root.addView(systemVolumeText, matchWrap())
        systemVolumeBar = SeekBar(this).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    systemVolumeText.text = "$progress%"
                    if (fromUser) setAllSystemVolumes(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(systemVolumeBar, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(text(
            "Меняет системные уровни музыки, звонка, уведомлений, будильника и других доступных каналов. 0% — беззвучно; ниже аппаратного нуля Android опустить нельзя.",
            11f, 0xFF9299A3.toInt()
        ), matchWrap())
        root.addView(space(18))

        playerView = PlayerView(this).apply {
            useController = true
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(0xFF000000.toInt())
        }
        root.addView(playerView, LinearLayout.LayoutParams.MATCH_PARENT, dp(220))
        root.addView(space(22))

        root.addView(text("ДОПОЛНИТЕЛЬНОЕ СНИЖЕНИЕ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        root.addView(space(8))
        valueText = text("20%", 48f, 0xFFFFFFFF.toInt(), true)
        root.addView(valueText, matchWrap())
        root.addView(space(6))

        volumeBar = SeekBar(this).apply {
            max = 100
            progress = selectedPercent
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFF35D07F.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    selectedPercent = progress
                    updateVolume()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(volumeBar, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(space(4))
        root.addView(text("0% — почти тишина     100% — исходная громкость", 11f, 0xFF9299A3.toInt()), matchWrap())
        root.addView(space(18))

        statusText = text("Готово", 13f, 0xFFB7BDC6.toInt())
        root.addView(statusText, matchWrap())
        root.addView(space(16))
        root.addView(text(
            "Важно: Ultra Low обрабатывает только файлы, которые воспроизводятся внутри этого плеера. Звук YouTube, TikTok, Spotify и других отдельных приложений эта версия не меняет. Файл выбирается через системное окно Android; доступ к нему предоставляешь ты сам.",
            12f, 0xFF858D98.toInt()
        ), matchWrap())

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
            setBackgroundColor(0xFF080A0D.toInt())
        }
        setContentView(scroll)
    }

    private fun playMedia(uri: Uri) {
        try {
            releasePlayer()
            val newPlayer = ExoPlayer.Builder(this).build()
            player = newPlayer
            playerView.player = newPlayer
            newPlayer.volume = gainForPercent(selectedPercent)
            newPlayer.setMediaItem(MediaItem.fromUri(uri))
            newPlayer.prepare()
            newPlayer.playWhenReady = true
            statusText.text = "Файл открыт. Ползунок меняет громкость только этого плеера."
        } catch (e: Exception) {
            statusText.text = "Не удалось открыть файл: ${e.javaClass.simpleName}"
        }
    }

    private fun syncSystemVolumeSlider() {
        val levels = mutableListOf<Float>()
        for (stream in systemStreams) {
            try {
                val max = audioManager.getStreamMaxVolume(stream)
                if (max > 0) {
                    levels.add(audioManager.getStreamVolume(stream).toFloat() / max.toFloat())
                }
            } catch (_: Exception) {
                // Ignore streams unavailable on this device.
            }
        }
        val percent = if (levels.isNotEmpty()) {
            ((levels.sum() / levels.size.toFloat()) * 100f).roundToInt()
        } else {
            0
        }
        systemVolumeBar.progress = percent
        systemVolumeText.text = "$percent%"
    }

    private fun setAllSystemVolumes(percent: Int) {
        systemStreams.forEach { stream ->
            try {
                val max = audioManager.getStreamMaxVolume(stream)
                val target = (max * percent.coerceIn(0, 100) / 100f).roundToInt()
                audioManager.setStreamVolume(stream, target, 0)
            } catch (_: Exception) {
                // Android/OEM may restrict individual streams.
            }
        }
    }

    private fun updateVolume() {
        valueText.text = "$selectedPercent%"
        player?.volume = gainForPercent(selectedPercent)
    }

    // Slider maps to -60 dB .. 0 dB, attenuating audio inside this player.
    private fun gainForPercent(percent: Int): Float {
        val decibels = -60f + (percent.coerceIn(0, 100) * 0.6f)
        return 10.0.pow((decibels / 20.0).toDouble()).toFloat().coerceIn(0f, 1f)
    }

    private fun releasePlayer() {
        playerView.player = null
        player?.release()
        player = null
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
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
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onStop() {
        super.onStop()
        releasePlayer()
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }
}
