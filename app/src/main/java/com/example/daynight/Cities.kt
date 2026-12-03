package com.example.daynight

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class City(
    val name: String,
    val place: String,
    val lat: Double,
    val lon: Double,
    val tz: String
)

object CityStore {
    private const val PREFS = "cities"
    private const val KEY = "list"

    fun load(ctx: Context): List<City> {
        val s = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<City>()
        try {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    City(
                        o.optString("name"), o.optString("place"),
                        o.getDouble("lat"), o.getDouble("lon"), o.optString("tz")
                    )
                )
            }
        } catch (e: Exception) {
            // повреждённые данные — считаем, что городов нет
        }
        return out
    }

    private fun save(ctx: Context, list: List<City>) {
        val arr = JSONArray()
        for (c in list) {
            arr.put(
                JSONObject()
                    .put("name", c.name).put("place", c.place)
                    .put("lat", c.lat).put("lon", c.lon).put("tz", c.tz)
            )
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, city: City) {
        val list = load(ctx).toMutableList()
        val dup = list.any { Math.abs(it.lat - city.lat) < 0.01 && Math.abs(it.lon - city.lon) < 0.01 }
        if (!dup) list.add(city)
        save(ctx, list)
    }

    fun remove(ctx: Context, index: Int) {
        val list = load(ctx).toMutableList()
        if (index in list.indices) list.removeAt(index)
        save(ctx, list)
    }
}
