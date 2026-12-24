package com.example.ultravolume

import android.app.AlertDialog
import android.content.ComponentName
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import android.text.InputType
import android.text.InputFilter
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class VioletActivity : AppCompatActivity() {
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var sendButton: Button
    private lateinit var historyButton: Button
    private lateinit var historyDb: VioletHistoryDb
    private var firstVisibleMessageId = Long.MAX_VALUE
    private var requestInProgress = false
    private var player: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private val violetPrefs by lazy { getSharedPreferences("violet_server", MODE_PRIVATE) }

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
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.violet_avatar)
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            contentDescription = "Аватар Violet"
        }, LinearLayout.LayoutParams(dp(54), dp(54)).apply { marginEnd = dp(12) })
        header.addView(TextView(this).apply {
            text = "Violet"
            textSize = 25f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
        }, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(Button(this).apply {
            text = "⚙ Сервер"
            textSize = 11f
            setOnClickListener { showServerSettings() }
        }, LinearLayout.LayoutParams.WRAP_CONTENT, dp(42))
        root.addView(header)
        status = TextView(this).apply {
            text = "Команды плеера доступны. Настрой локальный сервер для свободного диалога."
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
        historyButton = Button(this).apply {
            text = "Загрузить предыдущие сообщения"
            isAllCaps = false
            visibility = android.view.View.GONE
            setOnClickListener { loadOlderMessages() }
        }
        messages.addView(historyButton, LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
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
            hint = "Напиши Violet..."
            setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(2000))
            imeOptions = EditorInfo.IME_ACTION_SEND
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFB7A9C8.toInt())
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB78CFF.toInt()))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendCurrentMessage(); true } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, dp(54), 1f))
        sendButton = Button(this).apply {
            text = "➤"
            contentDescription = "Отправить сообщение"
            setOnClickListener { sendCurrentMessage() }
        }
        composer.addView(sendButton, LinearLayout.LayoutParams(dp(54), dp(50)))
        root.addView(composer)
        setContentView(root)
        style(root)

        historyDb = VioletHistoryDb(this)
        loadInitialHistory()
        if (historyDb.messageCount() == 0L) {
            addMessage("Violet", "Привет! Я Violet. Могу управлять музыкальным плеером, а после настройки локального сервера смогу отвечать на обычные вопросы.", false)
        }
        refreshServerStatus()

        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            try {
                player = controllerFuture?.get()
                status.text = "Плеер подключён • " + serverStatusText()
            } catch (_: Exception) {
                status.text = "Плеер пока недоступен • " + serverStatusText()
            }
        }, MoreExecutors.directExecutor())
    }

    private fun serverStatusText(): String =
        if (violetPrefs.getString("base_url", "").orEmpty().isBlank()) "сервер не настроен"
        else "локальный сервер настроен"

    private fun refreshServerStatus() {
        if (::status.isInitialized) status.text = serverStatusText()
    }

    private fun showServerSettings() {
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val urlInput = EditText(this).apply {
            hint = "http://192.168.1.10:8000"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            setText(violetPrefs.getString("base_url", ""))
        }
        val tokenInput = EditText(this).apply {
            hint = "Локальный токен доступа"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setText(violetPrefs.getString("local_token", ""))
        }
        fields.addView(TextView(this).apply { text = "Адрес компьютера (одна Wi-Fi-сеть)"; setTextColor(0xFFB7A9C8.toInt()) })
        fields.addView(urlInput)
        fields.addView(TextView(this).apply { text = "Токен из файла .env на компьютере"; setTextColor(0xFFB7A9C8.toInt()) })
        fields.addView(tokenInput)
        AlertDialog.Builder(this)
            .setTitle("Подключение Violet")
            .setMessage("Укажи локальный адрес компьютера и тот же токен, который задан в VIOLET_LOCAL_TOKEN.")
            .setView(fields)
            .setNegativeButton("Отмена", null)
            .setNeutralButton("Проверить") { _, _ ->
                violetPrefs.edit()
                    .putString("base_url", urlInput.text.toString().trim().trimEnd('/'))
                    .putString("local_token", tokenInput.text.toString().trim())
                    .apply()
                refreshServerStatus()
                checkServer()
            }
            .setPositiveButton("Сохранить") { _, _ ->
                violetPrefs.edit()
                    .putString("base_url", urlInput.text.toString().trim().trimEnd('/'))
                    .putString("local_token", tokenInput.text.toString().trim())
                    .apply()
                refreshServerStatus()
                addMessage("Violet", "Настройки локального сервера сохранены. Нажми «Проверить» в настройках, чтобы проверить связь.", false)
            }
            .show()
    }

    private fun checkServer() {
        val base = violetPrefs.getString("base_url", "").orEmpty()
        if (base.isBlank()) {
            addMessage("Violet", "Сначала укажи адрес компьютера.", false)
            return
        }
        status.text = "Проверяю локальный сервер…"
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$base/health").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val code = connection.responseCode
                runOnUiThread {
                    if (code in 200..299) {
                        status.text = "Локальный сервер доступен"
                        addMessage("Violet", "Связь с компьютером установлена. Можно задавать вопросы.", false)
                    } else {
                        status.text = "Сервер ответил с ошибкой: $code"
                        addMessage("Violet", "Проверка сервера завершилась с кодом $code.", false)
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    status.text = "Не удалось связаться с сервером"
                    addMessage("Violet", "Не вижу сервер. Проверь, что он запущен, адрес IP верный и телефон с компьютером подключены к одной Wi-Fi-сети.", false)
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun sendCurrentMessage() {
        if (requestInProgress) return
        val message = input.text.toString().trim()
        if (message.isEmpty()) return
        input.setText("")
        handleMessage(message)
    }

    private fun handleMessage(message: String) {
        addMessage("Вы", message, true)
        val q = message.lowercase(java.util.Locale("ru", "RU"))
        val p = player
        val reply: String? = when {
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
            q.contains("помощ") || q.contains("что уме") -> "Я управляю воспроизведением и могу вести свободный диалог через настроенный локальный сервер. Для подключения нажми «Сервер»."
            else -> null
        }
        if (reply != null) addMessage("Violet", reply, false) else sendToServer(message)
    }

    private fun sendToServer(message: String) {
        val base = violetPrefs.getString("base_url", "").orEmpty()
        val localToken = violetPrefs.getString("local_token", "").orEmpty()
        if (base.isBlank() || localToken.isBlank()) {
            addMessage("Violet", "Чтобы ответить на такой вопрос, сначала настрой локальный сервер: нажми «Сервер» и укажи адрес компьютера и токен.", false)
            return
        }
        requestInProgress = true
        input.isEnabled = false
        sendButton.isEnabled = false
        status.text = "Violet думает…"
        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("$base/chat").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Authorization", "Bearer $localToken")
                }
                val payload = JSONObject().put("message", message).toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(payload.size)
                connection.outputStream.use { it.write(payload) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    val detail = try { JSONObject(body).optString("detail") } catch (_: Exception) { "" }
                    val explanation = when {
                        code == 401 -> "Локальный токен не совпадает. Сверь VIOLET_LOCAL_TOKEN в .env с токеном в настройках приложения."
                        code == 503 && detail.contains("token", true) -> "Локальный токен на компьютере не настроен. Заполни VIOLET_LOCAL_TOKEN в .env и перезапусти сервер."
                        code == 503 && detail.contains("API key", true) -> "На компьютере не задан OPENAI_API_KEY. Проверь .env и перезапусти сервер."
                        code == 502 -> "Сервер связался с ИИ-провайдером, но тот отклонил запрос. Проверь действительность API-ключа, доступ к модели и настройки оплаты."
                        else -> "Сервер вернул HTTP $code" + (if (detail.isNotBlank()) ": $detail." else ".")
                    }
                    throw IllegalStateException(explanation)
                }
                val answer = JSONObject(body).optString("reply").trim()
                if (answer.isBlank()) throw IllegalStateException("Сервер вернул пустой ответ.")
                runOnUiThread {
                    requestInProgress = false
                    input.isEnabled = true
                    sendButton.isEnabled = true
                    status.text = "Violet подключена к локальному ИИ"
                    addMessage("Violet", answer, false)
                }
            } catch (e: Exception) {
                val explanation = e.message?.takeIf { it.isNotBlank() }
                    ?: "Не удалось связаться с сервером. Проверь Wi-Fi и адрес компьютера."
                runOnUiThread {
                    requestInProgress = false
                    input.isEnabled = true
                    sendButton.isEnabled = true
                    status.text = "Не удалось получить ответ"
                    addMessage("Violet", explanation, false)
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private data class HistoryMessage(val id: Long, val author: String, val body: String, val fromUser: Boolean)

    private fun loadInitialHistory() {
        val batch = historyDb.loadLatest(50)
        batch.forEach { renderMessage(it, messages.childCount) }
        firstVisibleMessageId = batch.firstOrNull()?.id ?: Long.MAX_VALUE
        updateHistoryButton()
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun loadOlderMessages() {
        val oldHeight = messages.height
        val oldScrollY = scroll.scrollY
        val batch = historyDb.loadBefore(firstVisibleMessageId, 50)
        if (batch.isEmpty()) {
            historyButton.visibility = android.view.View.GONE
            return
        }
        batch.forEachIndexed { index, item -> renderMessage(item, index + 1) }
        firstVisibleMessageId = batch.first().id
        updateHistoryButton()
        scroll.post {
            val addedHeight = messages.height - oldHeight
            scroll.scrollTo(0, oldScrollY + addedHeight)
        }
    }

    private fun updateHistoryButton() {
        historyButton.visibility =
            if (historyDb.hasOlderThan(firstVisibleMessageId)) android.view.View.VISIBLE
            else android.view.View.GONE
    }

    private fun addMessage(author: String, body: String, fromUser: Boolean) {
        val id = historyDb.insert(author, body, fromUser)
        val item = HistoryMessage(id, author, body, fromUser)
        renderMessage(item, messages.childCount)
        if (firstVisibleMessageId == Long.MAX_VALUE) firstVisibleMessageId = id
        updateHistoryButton()
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun renderMessage(item: HistoryMessage, index: Int) {
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(9), dp(13), dp(9))
            setBackgroundColor(if (item.fromUser) 0xFF6536A0.toInt() else 0xFF291B38.toInt())
        }
        bubble.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(0xFFD8BFFF.toInt())
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        bubble.addView(TextView(this).apply {
            text = item.body
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
        })
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (item.fromUser) Gravity.END else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
            addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.78f).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        messages.addView(row, index.coerceIn(1, messages.childCount))
    }

    private class VioletHistoryDb(context: android.content.Context) :
        SQLiteOpenHelper(context, "violet_history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, author TEXT NOT NULL, body TEXT NOT NULL, from_user INTEGER NOT NULL, created_at INTEGER NOT NULL)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

        fun insert(author: String, body: String, fromUser: Boolean): Long {
            val values = ContentValues().apply {
                put("author", author)
                put("body", body)
                put("from_user", if (fromUser) 1 else 0)
                put("created_at", System.currentTimeMillis())
            }
            return writableDatabase.insert("messages", null, values)
        }

        fun messageCount(): Long {
            readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use {
                return if (it.moveToFirst()) it.getLong(0) else 0L
            }
        }

        fun loadLatest(limit: Int): List<HistoryMessage> =
            queryMessages("SELECT id, author, body, from_user FROM messages ORDER BY id DESC LIMIT ?", arrayOf(limit.toString()), true)

        fun loadBefore(beforeId: Long, limit: Int): List<HistoryMessage> =
            queryMessages("SELECT id, author, body, from_user FROM messages WHERE id < ? ORDER BY id DESC LIMIT ?", arrayOf(beforeId.toString(), limit.toString()), true)

        fun hasOlderThan(beforeId: Long): Boolean {
            readableDatabase.rawQuery("SELECT 1 FROM messages WHERE id < ? LIMIT 1", arrayOf(beforeId.toString())).use {
                return it.moveToFirst()
            }
        }

        private fun queryMessages(sql: String, args: Array<String>, reverse: Boolean): List<HistoryMessage> {
            val result = mutableListOf<HistoryMessage>()
            readableDatabase.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(HistoryMessage(
                        cursor.getLong(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getInt(3) == 1
                    ))
                }
            }
            if (reverse) result.reverse()
            return result
        }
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
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        player = null
        if (::historyDb.isInitialized) historyDb.close()
        super.onDestroy()
    }
}
