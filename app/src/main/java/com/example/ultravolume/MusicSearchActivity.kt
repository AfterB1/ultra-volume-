package com.example.ultravolume

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import android.content.ComponentName

class MusicSearchActivity : AppCompatActivity() {
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private lateinit var query: EditText
    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    data class Track(
        val title: String,
        val artist: String,
        val album: String,
        val preview: String,
        val artwork: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF100B18.toInt()
        window.navigationBarColor = 0xFF100B18.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            setBackgroundColor(0xFF100B18.toInt())
        }
        root.addView(Button(this).apply {
            text = "‹ Назад"
            isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
        root.addView(TextView(this).apply {
            text = "ПОИСК МУЗЫКИ"
            textSize = 22f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, dp(16), 0, dp(12))
        })
        query = EditText(this).apply {
            hint = "Название песни или исполнитель"
            setSingleLine(true)
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFB7A9C8.toInt())
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt()))
        }
        root.addView(query, LinearLayout.LayoutParams.MATCH_PARENT, dp(54))
        root.addView(Button(this).apply {
            text = "Найти"
            isAllCaps = false
            setOnClickListener { search(query.text.toString().trim()) }
        }, LinearLayout.LayoutParams.MATCH_PARENT, dp(52))
        status = TextView(this).apply {
            text = "Ищи песни по названию или исполнителю."
            textSize = 13f
            setTextColor(0xFFB7BDC6.toInt())
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(status)
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(results); isFillViewport = true }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            try { controller = controllerFuture?.get() } catch (_: Exception) { status.text = "Не удалось подключить плеер." }
        }, MoreExecutors.directExecutor())
    }

    private fun search(term: String) {
        if (term.isBlank()) {
            status.text = "Введи название песни или исполнителя."
            return
        }
        status.text = "Ищу музыку…"
        results.removeAllViews()
        Thread {
            var connection: HttpURLConnection? = null
            try {
                val encoded = URLEncoder.encode(term, "UTF-8")
                val endpoint = "https://itunes.apple.com/search?term=$encoded&entity=song&media=music&limit=30"
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    requestMethod = "GET"
                }
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val array = JSONObject(body).optJSONArray("results")
                val tracks = ArrayList<Track>()
                if (array != null) {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val preview = item.optString("previewUrl")
                        if (preview.isBlank() || preview == "null") continue
                        tracks.add(
                            Track(
                                item.optString("trackName", "Без названия"),
                                item.optString("artistName", "Неизвестный исполнитель"),
                                item.optString("collectionName", ""),
                                preview,
                                item.optString("artworkUrl100", "")
                            )
                        )
                    }
                }
                runOnUiThread {
                    status.text = if (tracks.isEmpty()) "Ничего не найдено с доступным аудиофрагментом." else "Найдено: ${tracks.size}. Доступны короткие ознакомительные фрагменты."
                    tracks.forEach { addTrackRow(it) }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Ошибка поиска. Проверь интернет и попробуй ещё раз." }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun addTrackRow(track: Track) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setBackgroundColor(0xFF21172D.toInt())
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(R.drawable.ic_music_placeholder)
        }
        card.addView(cover, LinearLayout.LayoutParams(dp(64), dp(64)))
        if (track.artwork.isNotBlank()) {
            Thread {
                try {
                    val bitmap = URL(track.artwork).openStream().use { BitmapFactory.decodeStream(it) }
                    if (bitmap != null) runOnUiThread { cover.setImageBitmap(bitmap) }
                } catch (_: Exception) { }
            }.start()
        }
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        info.addView(TextView(this).apply {
            text = track.title
            textSize = 14f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(0xFFFFFFFF.toInt())
        })
        info.addView(TextView(this).apply {
            text = track.artist
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(0xFFB7A9C8.toInt())
        })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        actions.addView(Button(this).apply {
            text = "▶ Слушать"
            isAllCaps = false
            setOnClickListener { playTrack(track) }
        }, LinearLayout.LayoutParams(dp(112), dp(42)))
        actions.addView(Button(this).apply {
            text = "+ В очередь"
            isAllCaps = false
            setOnClickListener { enqueueTrack(track) }
        }, LinearLayout.LayoutParams(dp(112), dp(42)))
        card.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(actions)
        style(card)
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(92))
        params.bottomMargin = dp(8)
        results.addView(card, params)
    }

    private fun mediaItem(track: Track): MediaItem =
        MediaItem.Builder()
            .setUri(track.preview)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(if (track.artwork.isNotBlank()) Uri.parse(track.artwork) else null)
                    .build()
            )
            .build()

    private fun playTrack(track: Track) {
        val p = controller
        if (p == null) {
            status.text = "Плеер ещё подключается. Попробуй через секунду."
            return
        }
        p.setMediaItem(mediaItem(track))
        p.prepare()
        p.play()
        status.text = "Воспроизводится ознакомительный фрагмент: ${track.title}"
    }

    private fun enqueueTrack(track: Track) {
        val p = controller
        if (p == null) {
            status.text = "Плеер ещё подключается. Попробуй через секунду."
            return
        }
        p.addMediaItem(mediaItem(track))
        status.text = "Добавлено в очередь: ${track.title}"
    }

    private fun style(view: View) {
        if (view is Button) {
            val shape = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF39234F.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0xFF76509A.toInt())
            }
            view.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x66D8BFFF.toInt()), shape, null
            )
            view.setTextColor(0xFFFFFFFF.toInt())
            view.textSize = 12f
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) style(view.getChildAt(i))
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        controller?.release()
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}
