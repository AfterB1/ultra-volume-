package com.example.ultravolume

import android.content.ComponentName
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors

class VioletActivity : AppCompatActivity() {
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private var player: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF100B18.toInt()
        window.navigationBarColor = 0xFF100B18.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setBackgroundColor(0xFF100B18.toInt())
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        header.addView(TextView(this).apply {
            text = "Вайолет"
            textSize = 25f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(TextView(this).apply {
            text = "● Помощник Enhanced Sound"
            textSize = 11f
            setTextColor(0xFFB78CFF.toInt())
        })
        root.addView(header)
        status = TextView(this).apply {
            text = "Команды плеера доступны. Свободный ИИ-диалог подключим через защищённый сервер."
            textSize = 12f
            setTextColor(0xFFB7A9C8.toInt())
            setPadding(0, dp(5), 0, dp(10))
        }
        root.addView(status)

        scroll = ScrollView(this).apply { isFillViewport = true }
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(12))
        }
        scroll.addView(messages)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val suggestions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        listOf("Включи музыку", "Пауза", "Следующий трек").forEach { label ->
            suggestions.addView(Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 10f
                setOnClickListener { handleMessage(label) }
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(4) })
        }
        root.addView(suggestions)

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        input = EditText(this).apply {
            hint = "Напиши Вайолет..."
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFB7A9C8.toInt())
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt()))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendCurrentMessage(); true } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(54), 1f))
        composer.addView(Button(this).apply {
            text = "➤"
            contentDescription = "Отправить сообщение"
            setOnClickListener { sendCurrentMessage() }
        }, LinearLayout.LayoutParams(dp(54), dp(50)))
        root.addView(composer)
        setContentView(root)
        style(root)

        addMessage("Вайолет", "Привет! Я Вайолет. Уже могу выполнять команды музыкального плеера. Попробуй написать: «включи музыку», «пауза» или «следующий трек».", false)

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            try {
                player = controllerFuture?.get()
                status.text = "Плеер подключён • команды готовы"
            } catch (_: Exception) {
                status.text = "Не удалось подключиться к плееру. Попробуй перезапустить приложение."
            }
        }, MoreExecutors.directExecutor())
    }

    private fun sendCurrentMessage() {
        val message = input.text.toString().trim()
        if (message.isEmpty()) return
        input.setText("")
        handleMessage(message)
    }

    private fun handleMessage(message: String) {
        addMessage("Вы", message, true)
        val q = message.lowercase(java.util.Locale("ru", "RU"))
        val p = player
        val reply: String = when {
            listOf("следующ", "дальше", "next").any { q.contains(it) } -> {
                if (p == null) "Плеер ещё подключается. Повтори команду через секунду."
                else { p.seekToNextMediaItem(); p.play(); "Переключаю на следующий трек. 🎵" }
            }
            listOf("предыдущ", "прошл", "назад").any { q.contains(it) } -> {
                if (p == null) "Плеер ещё подключается."
                else { p.seekToPreviousMediaItem(); "Возвращаю предыдущий трек." }
            }
            listOf("пауза", "останов", "выключи музыку").any { q.contains(it) } -> {
                if (p == null) "Плеер ещё подключается."
                else { p.pause(); "Хорошо, поставила воспроизведение на паузу." }
            }
            listOf("включи", "играй", "продолж", "запусти музыку", "воспроизвод").any { q.contains(it) } -> {
                if (p == null) "Плеер ещё подключается."
                else if (p.mediaItemCount == 0) "Сначала добавь музыку в медиатеку, затем я смогу запустить воспроизведение."
                else { p.play(); "Запускаю музыку. Приятного прослушивания! 💜" }
            }
            q.contains("перемеш") -> {
                if (p == null) "Плеер ещё подключается."
                else { p.shuffleModeEnabled = !p.shuffleModeEnabled; if (p.shuffleModeEnabled) "Перемешивание включено." else "Вернула обычный порядок треков." }
            }
            q.contains("повтор") -> {
                if (p == null) "Плеер ещё подключается."
                else {
                    p.repeatMode = when (p.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    when (p.repeatMode) {
                        Player.REPEAT_MODE_ALL -> "Включён повтор всего плейлиста."
                        Player.REPEAT_MODE_ONE -> "Включён повтор одного трека."
                        else -> "Повтор выключен."
                    }
                }
            }
            q.contains("привет") || q.contains("здравств") -> "Привет! 💜 Чем займёмся — музыкой или настройками плеера?"
            q.contains("помощ") || q.contains("что уме") -> "Пока я умею управлять воспроизведением: запускать и ставить на паузу, переключать треки, включать перемешивание и повтор. Для свободных ответов нужен ИИ-сервер."
            else -> "Я получила сообщение, но пока не подключена к ИИ-серверу и не могу сформировать свободный ответ. Сейчас доступны команды плеера: «включи музыку», «пауза», «следующий трек», «предыдущий трек», «перемешай», «повтор»."
        }
        addMessage("Вайолет", reply, false)
    }

    private fun addMessage(author: String, body: String, fromUser: Boolean) {
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(9), dp(13), dp(9))
            setBackgroundColor(if (fromUser) 0xFF6536A0.toInt() else 0xFF291B38.toInt())
        }
        bubble.addView(TextView(this).apply {
            text = author
            textSize = 11f
            setTextColor(0xFFD8BFFF.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        bubble.addView(TextView(this).apply {
            text = body
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
            addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.78f).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        messages.addView(row)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun style(view: android.view.View) {
        if (view is Button) {
            val shape = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF39234F.toInt())
                cornerRadius = dp(15).toFloat()
                setStroke(dp(1), 0xFF76509A.toInt())
            }
            view.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x66D8BFFF.toInt()), shape, null
            )
            view.setTextColor(0xFFFFFFFF.toInt())
            view.isAllCaps = false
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
