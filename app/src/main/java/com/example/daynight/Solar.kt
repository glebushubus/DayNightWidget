package com.example.daynight

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Положение Солнца по формулам NOAA (точность ~ секунды по времени). */
object Solar {

    /** Высота центра Солнца при восходе/закате: радиус диска + рефракция. */
    const val HORIZON_DEG = -0.833

    class Sun(
        /** Склонение Солнца, рад. */
        val decl: Double,
        /** Долгота подсолнечной точки, градусы (-180..180). */
        val subLon: Double,
        /** Уравнение времени, минуты. */
        val eqTime: Double
    )

    fun rad(d: Double) = Math.toRadians(d)
    fun deg(r: Double) = Math.toDegrees(r)

    fun sun(millis: Long): Sun {
        val jd = millis / 86400000.0 + 2440587.5
        val t = (jd - 2451545.0) / 36525.0

        val l0 = (280.46646 + t * (36000.76983 + t * 0.0003032)) % 360.0
        val m = 357.52911 + t * (35999.05029 - 0.0001537 * t)
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)

        val mr = rad(m)
        val c = sin(mr) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
                sin(2 * mr) * (0.019993 - 0.000101 * t) +
                sin(3 * mr) * 0.000289
        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val lambda = trueLong - 0.00569 - 0.00478 * sin(rad(omega))

        val seconds = 21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))
        val eps0 = 23.0 + (26.0 + seconds / 60.0) / 60.0
        val eps = eps0 + 0.00256 * cos(rad(omega))

        val decl = asin(sin(rad(eps)) * sin(rad(lambda)))

        val y = tan(rad(eps / 2)).let { it * it }
        val lr = rad(l0)
        val eq = 4.0 * deg(
            y * sin(2 * lr) - 2 * e * sin(mr) + 4 * e * y * sin(mr) * cos(2 * lr) -
                    0.5 * y * y * sin(4 * lr) - 1.25 * e * e * sin(2 * mr)
        )

        val utcMin = (((millis % 86400000L) + 86400000L) % 86400000L) / 60000.0
        var subLon = (720.0 - utcMin - eq) / 4.0
        while (subLon > 180) subLon -= 360
        while (subLon < -180) subLon += 360
        return Sun(decl, subLon, eq)
    }

    /** sin(высоты Солнца) в точке (lat, lon). */
    fun sinAlt(sun: Sun, latDeg: Double, lonDeg: Double): Double {
        val p = rad(latDeg)
        return sin(p) * sin(sun.decl) + cos(p) * cos(sun.decl) * cos(rad(lonDeg - sun.subLon))
    }

    private fun noonNear(ref: Long, lon: Double, eqTime: Double): Long {
        val dayStart = floor(ref / 86400000.0).toLong() * 86400000L
        var noon = dayStart + ((720.0 - 4.0 * lon - eqTime) * 60000.0).toLong()
        if (noon - ref > 43200000L) noon -= 86400000L
        else if (ref - noon > 43200000L) noon += 86400000L
        return noon
    }

    /** Момент восхода (sign=-1) или заката (sign=+1) рядом с guess. null — полярный день/ночь. */
    private fun solve(guess: Long, lat: Double, lon: Double, sign: Int): Long? {
        var t = guess
        val s = sin(rad(HORIZON_DEG))
        repeat(3) {
            val sun = sun(t)
            val phi = rad(lat)
            val c = (s - sin(phi) * sin(sun.decl)) / (cos(phi) * cos(sun.decl))
            if (c > 1.0 || c < -1.0) return null
            val h0 = deg(acos(c))
            val noon = noonNear(t, lon, sun.eqTime)
            t = noon + sign * (h0 * 4.0 * 60000.0).toLong()
        }
        return t
    }

    /** Строка «☀ восход 🌙 закат» в местном времени города на сегодня. */
    fun dayInfo(lat: Double, lon: Double, tzId: String?, now: Long): String {
        val tz = if (tzId.isNullOrEmpty()) TimeZone.getDefault() else TimeZone.getTimeZone(tzId)
        val cal = Calendar.getInstance(tz)
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val base = cal.timeInMillis

        val noon0 = noonNear(base, lon, sun(base).eqTime)
        val rise = solve(noon0, lat, lon, -1)
        val set = solve(noon0, lat, lon, +1)
        if (rise == null || set == null) {
            val polarDay = sinAlt(sun(base), lat, lon) > sin(rad(HORIZON_DEG))
            return if (polarDay) "полярный день" else "полярная ночь"
        }
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        f.timeZone = tz
        return "☀ восход ${f.format(rise)}   🌙 закат ${f.format(set)}"
    }

    @Suppress("unused")
    private fun near(a: Double, b: Double) = abs(a - b) < 1e-9
}
