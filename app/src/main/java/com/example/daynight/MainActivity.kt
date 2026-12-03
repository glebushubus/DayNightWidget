package com.example.daynight

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : Activity() {

    private lateinit var preview: ImageView
    private lateinit var selectedBox: LinearLayout
    private lateinit var resultsBox: LinearLayout
    private lateinit var input: EditText
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refreshPreview()
            handler.postDelayed(this, 60_000)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, sp: Float, bold: Boolean = false, color: Int = Color.WHITE): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = sp
        t.setTextColor(color)
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        LiveService.start(this)

        val scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(40), dp(16), dp(32))
        scroll.addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(scroll)

        root.addView(label("Ночь и день", 26f, true))

        preview = ImageView(this)
        preview.adjustViewBounds = true
        preview.setBackgroundColor(Color.BLACK)
        root.addView(preview, lp(top = 12))

        root.addView(
            label(
                "Чтобы добавить виджет: долгое нажатие на рабочем столе → Виджеты → «Ночь и день».",
                13f, color = Color.LTGRAY
            ), lp(top = 8)
        )

        root.addView(label("Отмеченные города", 18f, true), lp(top = 24))
        selectedBox = LinearLayout(this)
        selectedBox.orientation = LinearLayout.VERTICAL
        root.addView(selectedBox, lp(top = 4))

        root.addView(label("Добавить город", 18f, true), lp(top = 24))
        input = EditText(this)
        input.hint = "Название города (любой в мире)"
        input.setSingleLine(true)
        input.imeOptions = EditorInfo.IME_ACTION_SEARCH
        input.setOnEditorActionListener { _, _, _ -> search(); true }
        root.addView(input, lp(top = 4))

        val searchBtn = Button(this)
        searchBtn.text = "Найти"
        searchBtn.setOnClickListener { search() }
        root.addView(searchBtn, lp())

        status = label("", 14f, color = Color.LTGRAY)
        root.addView(status, lp(top = 4))
        resultsBox = LinearLayout(this)
        resultsBox.orientation = LinearLayout.VERTICAL
        root.addView(resultsBox, lp())

        val refresh = Button(this)
        refresh.text = "Обновить виджет сейчас"
        refresh.setOnClickListener { WidgetUpdater.updateAll(this); refreshPreview() }
        root.addView(refresh, lp(top = 24))

        val battery = Button(this)
        battery.text = "Разрешить работу в фоне (батарея)"
        battery.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        root.addView(battery, lp())

        root.addView(
            label(
                "Виджет перерисовывается каждую минуту, пока экран включён, и сразу при включении/разблокировке экрана. " +
                        "Данные о городах: Open-Meteo Geocoding.",
                12f, color = Color.GRAY
            ), lp(top = 12)
        )

        refreshSelected()
    }

    private fun lp(top: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.topMargin = dp(top)
        return p
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    private fun refreshPreview() {
        preview.setImageBitmap(MapRenderer.render(this, System.currentTimeMillis(), CityStore.load(this)))
    }

    private fun refreshSelected() {
        selectedBox.removeAllViews()
        val cities = CityStore.load(this)
        if (cities.isEmpty()) {
            selectedBox.addView(label("Пока ничего не выбрано.", 14f, color = Color.LTGRAY))
        }
        val now = System.currentTimeMillis()
        cities.forEachIndexed { index, c ->
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL

            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            val title = if (c.place.isEmpty()) c.name else c.name + " — " + c.place
            col.addView(label(title, 16f, true))
            col.addView(label(Solar.dayInfo(c.lat, c.lon, c.tz, now) + "  (местное время)", 13f, color = Color.LTGRAY))
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val del = Button(this)
            del.text = "✕"
            del.setOnClickListener {
                CityStore.remove(this, index)
                refreshSelected()
                WidgetUpdater.updateAll(this)
                refreshPreview()
            }
            row.addView(del, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            selectedBox.addView(row, lp(top = 6))
        }
        refreshPreview()
    }

    private fun search() {
        val q = input.text.toString().trim()
        if (q.isEmpty()) return
        status.text = "Ищу…"
        resultsBox.removeAllViews()
        Thread {
            try {
                val url = URL(
                    "https://geocoding-api.open-meteo.com/v1/search?name=" +
                            URLEncoder.encode(q, "UTF-8") + "&count=10&language=ru&format=json"
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "DayNightWidget/1.0")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONObject(body).optJSONArray("results")
                val found = mutableListOf<City>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val place = listOf(o.optString("admin1", ""), o.optString("country", ""))
                            .filter { it.isNotEmpty() }.joinToString(", ")
                        found.add(
                            City(
                                o.optString("name"), place,
                                o.getDouble("latitude"), o.getDouble("longitude"),
                                o.optString("timezone", "")
                            )
                        )
                    }
                }
                runOnUiThread { showResults(found) }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Не удалось выполнить поиск (нет интернета?)" }
            }
        }.start()
    }

    private fun showResults(found: List<City>) {
        resultsBox.removeAllViews()
        if (found.isEmpty()) {
            status.text = "Ничего не найдено"
            return
        }
        status.text = "Нажмите на город, чтобы отметить его:"
        for (c in found) {
            val b = Button(this)
            b.isAllCaps = false
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            b.text = if (c.place.isEmpty()) c.name else c.name + ", " + c.place
            b.setOnClickListener {
                CityStore.add(this, c)
                resultsBox.removeAllViews()
                status.text = "Добавлено: " + c.name
                input.setText("")
                refreshSelected()
                WidgetUpdater.updateAll(this)
            }
            resultsBox.addView(b, lp())
        }
    }
}
