package com.example.ultravolume

import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    private lateinit var valueText: TextView
    private lateinit var statusText: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var playerView: PlayerView
    private lateinit var systemVolumeText: TextView
    private lateinit var systemVolumeBar: SeekBar
    private lateinit var nowPlayingText: TextView
    private lateinit var playPauseButton: Button
    private lateinit var queueContainer: LinearLayout
    private var player: ExoPlayer? = null
    // Stored in tenths of a decibel: -600 = -60.0 dB, 0 = 0 dB.
    private var selectedDbTenths = 0
    private val soundPrefs by lazy { getSharedPreferences("sound_settings", MODE_PRIVATE) }
    private val playlist = mutableListOf<Uri>()
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val systemStreams = intArrayOf(
        AudioManager.STREAM_MUSIC, AudioManager.STREAM_RING,
        AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_SYSTEM, AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_DTMF
    )

    private val openAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            playlist.clear()
            uris.forEach { uri ->
                try {
                    contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) { }
                playlist.add(uri)
            }
            startPlaylist()
        }
    }

    private val openVideo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) { }
            playlist.clear()
            playlist.add(uri)
            startPlaylist()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF080A0D.toInt()
        window.navigationBarColor = 0xFF080A0D.toInt()
        selectedDbTenths = soundPrefs.getInt("digital_attenuation_db_tenths", 0).coerceIn(-600, 0)
        buildInterface()
        syncSystemVolumeSlider()
        updateVolume()
        statusText.text = "Добавь музыку из памяти телефона — можно выбрать сразу несколько треков."
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(0xFF080A0D.toInt())
        }

        root.addView(text("ENHANCED SOUND", 24f, 0xFFFFFFFF.toInt(), true), matchWrap())
        root.addView(space(6))
        root.addView(text("MUSIC PLAYER • ULTRA LOW", 12f, 0xFFB58CFF.toInt(), true), matchWrap())
        root.addView(space(18))

        val addMusic = Button(this).apply {
            text = "＋ Добавить музыку"
            isAllCaps = false
            setOnClickListener { openAudio.launch(arrayOf("audio/*")) }
        }
        root.addView(addMusic, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        root.addView(space(8))
        val openVideoButton = Button(this).apply {
            text = "Открыть видео"
            isAllCaps = false
            setOnClickListener { openVideo.launch(arrayOf("video/*")) }
        }
        root.addView(openVideoButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        root.addView(space(18))

        nowPlayingText = text("Ничего не воспроизводится", 16f, 0xFFFFFFFF.toInt(), true)
        root.addView(nowPlayingText, matchWrap())
        root.addView(space(10))

        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(0xFF11131A.toInt())
        }
        root.addView(playerView, LinearLayout.LayoutParams.MATCH_PARENT, dp(190))
        root.addView(space(10))

        val controls = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        controls.addView(Button(this).apply {
            text = "⏮"
            contentDescription = "Предыдущий трек"
            setOnClickListener { player?.seekToPreviousMediaItem() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        playPauseButton = Button(this).apply {
            text = "▶"
            contentDescription = "Воспроизвести или поставить на паузу"
            setOnClickListener {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
                updatePlayButton()
            }
        }
        controls.addView(playPauseButton, LinearLayout.LayoutParams(0, dp(48), 1.2f))
        controls.addView(Button(this).apply {
            text = "⏭"
            contentDescription = "Следующий трек"
            setOnClickListener { player?.seekToNextMediaItem() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(controls, matchWrap())
        root.addView(space(6))

        val modes = LinearLayout(this).apply { gravity = Gravity.CENTER }
        modes.addView(Button(this).apply {
            text = "Перемешать"
            isAllCaps = false
            setOnClickListener {
                player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
                statusText.text = if (player?.shuffleModeEnabled == true) "Перемешивание включено" else "Обычный порядок"
            }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        modes.addView(Button(this).apply {
            text = "Повтор"
            isAllCaps = false
            setOnClickListener {
                player?.let {
                    it.repeatMode = when (it.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    statusText.text = when (it.repeatMode) {
                        Player.REPEAT_MODE_ALL -> "Повтор всего плейлиста"
                        Player.REPEAT_MODE_ONE -> "Повтор одного трека"
                        else -> "Повтор выключен"
                    }
                }
            }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(modes, matchWrap())
        root.addView(space(14))

        root.addView(text("ПЛЕЙЛИСТ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        queueContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(queueContainer, matchWrap())
        root.addView(space(16))

        root.addView(text("ЦИФРОВОЕ ПРИГЛУШЕНИЕ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        valueText = text(formatDecibels(selectedDbTenths), 42f, 0xFFFFFFFF.toInt(), true)
        root.addView(valueText, matchWrap())
        volumeBar = SeekBar(this).apply {
            max = 600
            progress = selectedDbTenths + 600
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFB58CFF.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFFB58CFF.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    selectedDbTenths = (progress - 600).coerceIn(-600, 0)
                    if (fromUser) soundPrefs.edit().putInt("digital_attenuation_db_tenths", selectedDbTenths).apply()
                    updateVolume()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(volumeBar, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(text("−60 dB — почти тишина • 0 dB — исходный звук", 11f, 0xFF9299A3.toInt()), matchWrap())
        root.addView(space(18))

        root.addView(text("СИСТЕМНАЯ ГРОМКОСТЬ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        systemVolumeText = text("Загрузка…", 28f, 0xFFFFFFFF.toInt(), true)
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
        root.addView(text("Этот ползунок меняет доступные системные уровни, но не опускает их ниже нуля.", 11f, 0xFF9299A3.toInt()), matchWrap())
        root.addView(space(12))

        statusText = text("Готово", 12f, 0xFFB7BDC6.toInt())
        root.addView(statusText, matchWrap())
        root.addView(space(12))
        root.addView(text("Музыкальный плеер воспроизводит выбранные локальные файлы. Цифровое приглушение работает только внутри Enhanced Sound, а не в других приложениях.", 11f, 0xFF858D98.toInt()), matchWrap())

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
            setBackgroundColor(0xFF080A0D.toInt())
        })
    }

    private fun startPlaylist() {
        if (playlist.isEmpty()) return
        try {
            releasePlayer()
            val newPlayer = ExoPlayer.Builder(this).build()
            player = newPlayer
            playerView.player = newPlayer
            newPlayer.volume = gainForDecibels(selectedDbTenths)
            newPlayer.setMediaItems(playlist.map { MediaItem.fromUri(it) })
            newPlayer.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    updateNowPlaying()
                    renderPlaylist()
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePlayButton()
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) updateNowPlaying()
                }
            })
            newPlayer.prepare()
            newPlayer.playWhenReady = true
            renderPlaylist()
            updateNowPlaying()
            updatePlayButton()
            statusText.text = "Загружено треков: ${playlist.size}"
        } catch (e: Exception) {
            statusText.text = "Не удалось открыть файлы: ${e.javaClass.simpleName}"
        }
    }

    private fun renderPlaylist() {
        if (!::queueContainer.isInitialized) return
        queueContainer.removeAllViews()
        playlist.forEachIndexed { index, uri ->
            val title = displayName(uri)
            val item = Button(this).apply {
                text = "${index + 1}. $title"
                isAllCaps = false
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { player?.seekTo(index, 0L); player?.play() }
            }
            queueContainer.addView(item, LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        }
    }

    private fun displayName(uri: Uri): String {
        var name: String? = null
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) name = cursor.getString(0)
            }
        } catch (_: Exception) { }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Аудиофайл"
    }

    private fun updateNowPlaying() {
        val p = player ?: return
        val index = p.currentMediaItemIndex
        nowPlayingText.text = if (index in playlist.indices) {
            "СЕЙЧАС ИГРАЕТ\n${index + 1}. ${displayName(playlist[index])}"
        } else "Ничего не воспроизводится"
    }

    private fun updatePlayButton() {
        if (::playPauseButton.isInitialized) playPauseButton.text = if (player?.isPlaying == true) "Ⅱ" else "▶"
    }

    private fun syncSystemVolumeSlider() {
        val levels = mutableListOf<Float>()
        for (stream in systemStreams) {
            try {
                val max = audioManager.getStreamMaxVolume(stream)
                if (max > 0) levels.add(audioManager.getStreamVolume(stream).toFloat() / max.toFloat())
            } catch (_: Exception) { }
        }
        val percent = if (levels.isNotEmpty()) ((levels.sum() / levels.size) * 100f).roundToInt() else 0
        systemVolumeBar.progress = percent
        systemVolumeText.text = "$percent%"
    }

    private fun setAllSystemVolumes(percent: Int) {
        systemStreams.forEach { stream ->
            try {
                val max = audioManager.getStreamMaxVolume(stream)
                audioManager.setStreamVolume(stream, (max * percent.coerceIn(0, 100) / 100f).roundToInt(), 0)
            } catch (_: Exception) { }
        }
    }

    private fun updateVolume() {
        if (::valueText.isInitialized) valueText.text = formatDecibels(selectedDbTenths)
        player?.volume = gainForDecibels(selectedDbTenths)
    }

    private fun formatDecibels(dbTenths: Int): String {
        val db = dbTenths.coerceIn(-600, 0) / 10f
        return if (dbTenths == 0) "0 dB" else String.format(java.util.Locale.getDefault(), "%.1f dB", db)
    }

    private fun gainForDecibels(dbTenths: Int): Float {
        val decibels = dbTenths.coerceIn(-600, 0) / 10.0
        return 10.0.pow(decibels / 20.0).toFloat().coerceIn(0f, 1f)
    }

    private fun releasePlayer() {
        if (::playerView.isInitialized) playerView.player = null
        player?.release()
        player = null
        updatePlayButton()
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
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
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
