package com.example.ultravolume

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.MediaStore
import java.security.MessageDigest
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.content.ComponentName
import android.graphics.BitmapFactory
import android.widget.ImageView
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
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
    private lateinit var artworkView: ImageView
    private lateinit var playbackInfoText: TextView
    private lateinit var playPauseButton: Button
    private lateinit var queueContainer: LinearLayout
    private lateinit var playlistSummaryText: TextView
    private lateinit var libraryContent: View
    private var largeArtworkView: ImageView? = null
    private var largeTitleView: TextView? = null
    private var renderedTrackCount = 0
    private var player: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var sleepTimer: CountDownTimer? = null
    private var sleepTimerEndAt = 0L
    private val playbackSpeeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f)
    private var playbackSpeedIndex = 2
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

    private val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private val requestAudioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scanDeviceMusic() else statusText.text = "Разреши доступ к аудио, чтобы найти музыку на телефоне."
    }

    private val openAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            }
            statusText.text = "Проверяю выбранные файлы на дубликаты…"
            deduplicateUris(uris) { unique ->
                playlist.clear()
                playlist.addAll(unique)
                startPlaylist()
                statusText.text = "Добавлено уникальных файлов: ${unique.size}"
            }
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
        window.statusBarColor = 0xFF100B18.toInt()
        window.navigationBarColor = 0xFF100B18.toInt()
        selectedDbTenths = soundPrefs.getInt("digital_attenuation_db_tenths", 0).coerceIn(-600, 0)
        buildInterface()
        syncSystemVolumeSlider()
        updateVolume()
        statusText.text = "Подготавливаю медиатеку…"
        requestMusicAccessAndScan()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(0xFF100B18.toInt())
        }

        root.addView(text("ENHANCED SOUND", 24f, 0xFFFFFFFF.toInt(), true), matchWrap())
        root.addView(space(6))
        root.addView(text("MUSIC PLAYER • ULTRA LOW", 12f, 0xFFB78CFF.toInt(), true), matchWrap())
        root.addView(space(10))
        root.addView(Button(this).apply {
            text = "☷ Все разделы"
            isAllCaps = false
            setOnClickListener { showAllSectionsScreen() }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(space(10))

        val addMusic = Button(this).apply {
            text = "＋ Добавить музыку"
            isAllCaps = false
            setOnClickListener { openAudio.launch(arrayOf("audio/*")) }
        }
        root.addView(addMusic, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        root.addView(space(6))
        root.addView(Button(this).apply {
            text = "⌕ Найти музыку на телефоне"
            isAllCaps = false
            setOnClickListener { requestMusicAccessAndScan() }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        root.addView(Button(this).apply {
            text = "⌕ Поиск музыки онлайн"
            isAllCaps = false
            setOnClickListener { startActivity(android.content.Intent(this@MainActivity, MusicSearchActivity::class.java)) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(50))
        root.addView(Button(this).apply {
            text = "✦ Вайолет — ИИ-помощник"
            isAllCaps = false
            setOnClickListener { startActivity(android.content.Intent(this@MainActivity, VioletActivity::class.java)) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        root.addView(space(8))
        val openVideoButton = Button(this).apply {
            text = "Открыть видео"
            isAllCaps = false
            setOnClickListener { openVideo.launch(arrayOf("video/*")) }
        }
        root.addView(openVideoButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        root.addView(space(18))

        artworkView = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF241832.toInt()); setImageResource(R.drawable.ic_music_placeholder) }
        root.addView(artworkView, LinearLayout.LayoutParams(dp(160), dp(160)))
        artworkView.visibility = View.GONE
        root.addView(space(10))
        nowPlayingText = text("Ничего не воспроизводится", 16f, 0xFFFFFFFF.toInt(), true)
        root.addView(nowPlayingText, matchWrap())
        nowPlayingText.visibility = View.GONE
        playbackInfoText = text("Скорость: 1.0×", 12f, 0xFFB7BDC6.toInt())
        root.addView(playbackInfoText, matchWrap())
        playbackInfoText.visibility = View.GONE
        root.addView(space(10))

        playerView = PlayerView(this).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setBackgroundColor(0xFF1A1324.toInt())
        }
        root.addView(playerView, LinearLayout.LayoutParams.MATCH_PARENT, dp(190))
        playerView.visibility = View.GONE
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
            text = "▶ Играть"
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
        controls.visibility = View.GONE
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
        modes.visibility = View.GONE
        val extraControls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        extraControls.addView(Button(this).apply {
            text = "Скорость 1.0×"
            isAllCaps = false
            setOnClickListener {
                playbackSpeedIndex = (playbackSpeedIndex + 1) % playbackSpeeds.size
                val speed = playbackSpeeds[playbackSpeedIndex]
                player?.setPlaybackSpeed(speed)
                text = "Скорость ${speed}×"
                playbackInfoText.text = "Скорость: ${speed}×"
            }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        extraControls.addView(Button(this).apply {
            text = "Таймер сна"
            isAllCaps = false
            setOnClickListener { showSleepTimerDialog() }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(extraControls, matchWrap())
        extraControls.visibility = View.GONE
        root.addView(space(14))

        root.addView(Button(this).apply { text = "▶ Открыть плеер"; isAllCaps = false; setOnClickListener { showPlayerScreen() } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        root.addView(space(10))
        root.addView(text("ПЛЕЙЛИСТ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        playlistSummaryText = text("Треков пока нет", 12f, 0xFFB78CFF.toInt())
        root.addView(playlistSummaryText, matchWrap())
        queueContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(queueContainer, matchWrap())
        root.addView(space(16))

        root.addView(text("ЦИФРОВОЕ ПРИГЛУШЕНИЕ", 12f, 0xFFB7BDC6.toInt(), true), matchWrap())
        valueText = text(formatDecibels(selectedDbTenths), 42f, 0xFFFFFFFF.toInt(), true)
        root.addView(valueText, matchWrap())
        volumeBar = SeekBar(this).apply {
            max = 600
            progress = selectedDbTenths + 600
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt())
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
            progressTintList = android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt())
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

        stylePurpleSpotify(root)
        libraryContent = ScrollView(this).apply { isFillViewport = true; addView(root); setBackgroundColor(0xFF100B18.toInt()) }
        setContentView(libraryContent)
    }



    // Dark, Spotify-inspired visual theme with violet as the only accent.
    private fun stylePurpleSpotify(view: View) {
        if (view is Button) {
            view.isFocusable = true
            view.isClickable = true
            val label = view.text?.toString().orEmpty()
            val primary = label.contains("Добавить музыку") || label.contains("Найти музыку")
            val color = if (primary) 0xFF7C3AED.toInt() else 0xFF291B38.toInt()
            val shape = android.graphics.drawable.GradientDrawable().apply {
                setColor(color)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), if (primary) 0xFF9B6BFF.toInt() else 0xFF49345F.toInt())
            }
            view.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x66D8BFFF.toInt()), shape, null
            )
            view.setTextColor(0xFFF7F1FF.toInt())
            view.textSize = 14f
            view.isAllCaps = false
            view.elevation = dp(2).toFloat()
        } else if (view is SeekBar) {
            val accent = android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt())
            view.progressTintList = accent
            view.thumbTintList = accent
            view.progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF49345F.toInt())
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) stylePurpleSpotify(view.getChildAt(i))
        }
    }

    private fun requestMusicAccessAndScan() {
        if (checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED) {
            scanDeviceMusic()
        } else {
            requestAudioPermission.launch(audioPermission)
        }
    }

    private fun scanDeviceMusic() {
        statusText.text = "Сканирую медиатеку телефона и проверяю повторы…"
        Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val found = mutableListOf<Uri>()
            try {
                val projection = arrayOf(MediaStore.Audio.Media._ID)
                contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    " ${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idColumn)
                        found.add(Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { statusText.text = "Не удалось просканировать медиатеку: ${e.javaClass.simpleName}" }
                return@Thread
            }
            val unique = uniqueByContent(found)
            runOnUiThread {
                playlist.clear()
                playlist.addAll(unique)
                renderPlaylist()
                if (unique.isNotEmpty()) {
                    startPlaylist()
                    statusText.text = "Найдено аудио: ${found.size}, уникальных: ${unique.size}"
                } else {
                    statusText.text = "Аудиофайлы не найдены. Проверь разрешение или добавь файлы вручную."
                }
            }
        }.start()
    }

    private fun deduplicateUris(candidates: List<Uri>, onComplete: (List<Uri>) -> Unit) {
        Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            val unique = uniqueByContent(candidates)
            runOnUiThread { onComplete(unique) }
        }.start()
    }

    private fun uniqueByContent(candidates: List<Uri>): List<Uri> {
        // Most files have a unique size. Only read and hash files when another
        // candidate has the same size, avoiding unnecessary full-file scans.
        val sizes = HashMap<Uri, Long>()
        val sizeCounts = HashMap<Long, Int>()
        candidates.forEach { uri ->
            try {
                contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) {
                        val size = cursor.getLong(0)
                        sizes[uri] = size
                        sizeCounts[size] = (sizeCounts[size] ?: 0) + 1
                    }
                }
            } catch (_: Exception) { }
        }
        val hashesBySize = HashMap<Long, HashSet<String>>()
        val unique = ArrayList<Uri>()
        candidates.forEach { uri ->
            val size = sizes[uri]
            if (size != null && sizeCounts[size] == 1) {
                unique.add(uri)
                return@forEach
            }
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                } ?: return@forEach
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                val key = size ?: -1L
                if (hashesBySize.getOrPut(key) { HashSet() }.add(hash)) unique.add(uri)
            } catch (_: Exception) {
                // Skip unreadable files rather than risk adding an unverified duplicate.
            }
        }
        return unique
    }

    private fun startPlaylist() {
        if (playlist.isEmpty()) return
        try {
            releasePlayer()
            val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(this, token).buildAsync()
            controllerFuture!!.addListener({
                try {
                    val controller = controllerFuture!!.get()
                    player = controller
                    playerView.player = controller
                    controller.volume = gainForDecibels(selectedDbTenths)
                    controller.setMediaItems(playlist.map { uri ->
                        val title = displayName(uri)
                        MediaItem.Builder().setUri(uri).setMediaMetadata(
                            androidx.media3.common.MediaMetadata.Builder().setTitle(title).build()
                        ).build()
                    })
                    controller.addListener(object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            updateNowPlaying(); renderPlaylist(); loadArtwork()
                        }
                        override fun onIsPlayingChanged(isPlaying: Boolean) { updatePlayButton() }
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) { updateNowPlaying(); loadArtwork() }
                        }
                    })
                    controller.prepare()
                    controller.playWhenReady = true
                    renderPlaylist(); updateNowPlaying(); updatePlayButton(); loadArtwork()
                    statusText.text = "Загружено треков: ${playlist.size}"
                } catch (e: Exception) {
                    statusText.text = "Не удалось запустить плеер: ${e.javaClass.simpleName}"
                }
            }, MoreExecutors.directExecutor())
        } catch (e: Exception) {
            statusText.text = "Не удалось открыть файлы: ${e.javaClass.simpleName}"
        }
    }

    private fun renderPlaylist() {
        if (!::queueContainer.isInitialized) return
        queueContainer.removeAllViews()
        playlistSummaryText.text = "Всего треков: ${playlist.size}"
        val end = minOf(maxOf(50, renderedTrackCount), playlist.size)
        for (index in 0 until end) {
            val uri = playlist[index]
            val title = displayName(uri)
            val item = Button(this).apply {
                text = "${index + 1}. $title"
                isAllCaps = false
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(18), dp(10), dp(18), dp(10))
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    player?.seekTo(index, 0L); player?.play()
                    statusText.text = "Воспроизводится: $title"
                    showPlayerScreen()
                }
            }
            stylePurpleSpotify(item)
            queueContainer.addView(item, LinearLayout.LayoutParams.MATCH_PARENT, dp(68))
        }
        renderedTrackCount = end
        if (renderedTrackCount < playlist.size) {
            val more = Button(this).apply { text = "Показать ещё (${playlist.size - renderedTrackCount})"; isAllCaps = false; setOnClickListener { renderedTrackCount += 50; renderPlaylist() } }
            stylePurpleSpotify(more)
            queueContainer.addView(more, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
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

    private fun loadArtwork() {
        val uri = playlist.getOrNull(player?.currentMediaItemIndex ?: -1) ?: return
        Thread {
            val bitmap = try {
                val retriever = android.media.MediaMetadataRetriever()
                retriever.setDataSource(this, uri)
                val bytes = retriever.embeddedPicture
                retriever.release()
                if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
            } catch (_: Exception) { null }
            runOnUiThread {
                if (bitmap != null) { artworkView.setImageBitmap(bitmap); largeArtworkView?.setImageBitmap(bitmap) }
                else { artworkView.setImageResource(R.drawable.ic_music_placeholder); largeArtworkView?.setImageResource(R.drawable.ic_music_placeholder) }
            }
        }.start()
    }

    private fun showSleepTimerDialog() {
        val options = arrayOf("Выключить таймер", "Через 15 минут", "Через 30 минут", "Через 45 минут", "Через 60 минут")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Таймер сна")
            .setItems(options) { _, which ->
                sleepTimer?.cancel(); sleepTimer = null; sleepTimerEndAt = 0L
                val minutes = when (which) { 1 -> 15L; 2 -> 30L; 3 -> 45L; 4 -> 60L; else -> 0L }
                if (minutes > 0) {
                    sleepTimerEndAt = System.currentTimeMillis() + minutes * 60_000L
                    sleepTimer = object : CountDownTimer(minutes * 60_000L, 1000L) {
                        override fun onTick(millisUntilFinished: Long) { statusText.text = "Таймер сна: ${millisUntilFinished / 60_000} мин ${millisUntilFinished % 60_000 / 1000} сек" }
                        override fun onFinish() { player?.pause(); statusText.text = "Таймер сна завершён"; sleepTimerEndAt = 0L }
                    }.start()
                } else statusText.text = "Таймер сна выключен"
            }.show()
    }

    private fun updateNowPlaying() {
        val p = player ?: return
        val index = p.currentMediaItemIndex
        val metadataTitle = p.currentMediaItem?.mediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
        val title = metadataTitle ?: if (index in playlist.indices) displayName(playlist[index]) else "Ничего не воспроизводится"
        nowPlayingText.text = title
        largeTitleView?.text = title
    }

    private fun updatePlayButton() {
        if (::playPauseButton.isInitialized) playPauseButton.text = if (player?.isPlaying == true) "Ⅱ Пауза" else "▶ Играть"
    }

    private fun showAllSectionsScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(0xFF100B18.toInt())
        }
        page.addView(text("ВСЕ РАЗДЕЛЫ", 23f, 0xFFFFFFFF.toInt(), true), matchWrap())
        page.addView(space(8))
        page.addView(text("Выбери нужный раздел Enhanced Sound", 13f, 0xFFB7BDC6.toInt()), matchWrap())
        page.addView(space(22))
        page.addView(Button(this).apply {
            text = "♫ Музыкальная библиотека"
            isAllCaps = false
            setOnClickListener { setContentView(libraryContent) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        page.addView(space(10))
        page.addView(Button(this).apply {
            text = "▶ Музыкальный плеер"
            isAllCaps = false
            setOnClickListener { showPlayerScreen() }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        page.addView(space(10))
        page.addView(Button(this).apply {
            text = "⌕ Поиск музыки онлайн"
            isAllCaps = false
            setOnClickListener { startActivity(android.content.Intent(this@MainActivity, MusicSearchActivity::class.java)) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        page.addView(space(10))
        page.addView(Button(this).apply {
            text = "✦ Вайолет — ИИ-помощник"
            isAllCaps = false
            setOnClickListener { startActivity(android.content.Intent(this@MainActivity, VioletActivity::class.java)) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        page.addView(space(22))
        page.addView(Button(this).apply {
            text = "‹ Назад"
            isAllCaps = false
            setOnClickListener { setContentView(libraryContent) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        stylePurpleSpotify(page)
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(page)
            setBackgroundColor(0xFF100B18.toInt())
        })
    }

    private fun showPlayerScreen() {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(22), dp(20), dp(22), dp(24)); setBackgroundColor(0xFF100B18.toInt()) }
        page.addView(Button(this).apply { text = "‹ Библиотека"; isAllCaps = false; setOnClickListener { setContentView(libraryContent) } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        page.addView(space(24))
        largeArtworkView = ImageView(this).apply { setImageResource(R.drawable.ic_music_placeholder); scaleType = ImageView.ScaleType.CENTER_CROP }
        page.addView(largeArtworkView, LinearLayout.LayoutParams.MATCH_PARENT, dp(300))
        page.addView(space(22))
        largeTitleView = text("Выбери трек", 20f, 0xFFFFFFFF.toInt(), true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        page.addView(largeTitleView, matchWrap())
        page.addView(space(8))
        page.addView(text("ENHANCED SOUND", 13f, 0xFFB78CFF.toInt()), matchWrap())
        page.addView(space(24))
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER }
        controls.addView(Button(this).apply { text = "⏮"; setOnClickListener { player?.seekToPreviousMediaItem() } }, LinearLayout.LayoutParams(0, dp(64), 1f))
        controls.addView(Button(this).apply { text = if (player?.isPlaying == true) "Ⅱ" else "▶"; textSize = 22f; setOnClickListener { player?.let { if (it.isPlaying) it.pause() else it.play() }; text = if (player?.isPlaying == true) "Ⅱ" else "▶" } }, LinearLayout.LayoutParams(0, dp(64), 1.3f))
        controls.addView(Button(this).apply { text = "⏭"; setOnClickListener { player?.seekToNextMediaItem() } }, LinearLayout.LayoutParams(0, dp(64), 1f))
        page.addView(controls, matchWrap())
        page.addView(space(18))
        page.addView(Button(this).apply { text = "Перемешать"; isAllCaps = false; setOnClickListener { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(56))
        page.addView(Button(this).apply { text = "Повтор"; isAllCaps = false; setOnClickListener { player?.let { it.repeatMode = if (it.repeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF } } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(56))
        page.addView(Button(this).apply { text = "Скорость"; isAllCaps = false; setOnClickListener { playbackSpeedIndex = (playbackSpeedIndex + 1) % playbackSpeeds.size; val speed = playbackSpeeds[playbackSpeedIndex]; player?.setPlaybackSpeed(speed); text = "Скорость ${speed}×" } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(56))
        page.addView(Button(this).apply { text = "Таймер сна"; isAllCaps = false; setOnClickListener { showSleepTimerDialog() } }, LinearLayout.LayoutParams.MATCH_PARENT, dp(56))
        stylePurpleSpotify(page)
        setContentView(ScrollView(this).apply { isFillViewport = true; addView(page); setBackgroundColor(0xFF100B18.toInt()) })
        loadArtwork(); updateNowPlaying()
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
        // Playback is owned by PlaybackService and continues while this screen is backgrounded.
    }

    override fun onDestroy() {
        sleepTimer?.cancel()
        releasePlayer()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}
