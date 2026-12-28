package com.pouya.povia.skills

import com.pouya.povia.utils.NumberWords
import java.util.Calendar

/** Understands Persian time phrases: "ساعت ۸ شب", "فردا ساعت ۹", "۱۰ دقیقه دیگه", "نیم ساعت دیگه", "ربع به ۸". */
object TimeParser {
    data class Result(val whenMs: Long, val used: Set<Int>)

    private fun dayAt(tokens: List<String>, i: Int): Pair<Int, Int>? {
        val two = if (i + 1 < tokens.size) tokens[i] + tokens[i + 1] else ""
        when (two) {
            "سهشنبه" -> return Calendar.TUESDAY to 2
            "چهارشنبه" -> return Calendar.WEDNESDAY to 2
            "پنجشنبه" -> return Calendar.THURSDAY to 2
        }
        return when (tokens[i]) {
            "شنبه" -> Calendar.SATURDAY to 1
            "یکشنبه" -> Calendar.SUNDAY to 1
            "دوشنبه" -> Calendar.MONDAY to 1
            "سهشنبه" -> Calendar.TUESDAY to 1
            "چهارشنبه" -> Calendar.WEDNESDAY to 1
            "پنجشنبه" -> Calendar.THURSDAY to 1
            "جمعه" -> Calendar.FRIDAY to 1
            else -> null
        }
    }

    fun parse(tokens: List<String>, now: Long = System.currentTimeMillis()): Result? {
        val used = mutableSetOf<Int>()
        val nums = NumberWords.extract(tokens)

        // ---- relative: "۱۰ دقیقه دیگه", "نیم ساعت دیگه", "بعد از ۵ دقیقه" ----
        if (tokens.any { it == "دیگه" || it == "دیگر" || it == "بعد" }) {
            var seconds = 0.0
            for ((i, tok) in tokens.withIndex()) {
                val mult = when (tok) {
                    "ثانیه" -> 1.0; "دقیقه" -> 60.0; "ساعت" -> 3600.0; "روز" -> 86400.0; "هفته" -> 604800.0
                    else -> 0.0
                }
                if (mult == 0.0) continue
                val num = nums.firstOrNull { it.end == i - 1 }
                val frac = when (tokens.getOrNull(i - 1)) { "نیم" -> 0.5; "ربع" -> 0.25; else -> null }
                val v = when {
                    num != null -> num.value * mult
                    frac != null -> frac * mult
                    else -> 0.0
                }
                if (v <= 0.0) continue
                seconds += v
                used += i
                if (num != null) (num.start..num.end).forEach { used += it }
                if (frac != null) used += i - 1
                if (num != null && tokens.getOrNull(i + 1) == "و" && tokens.getOrNull(i + 2) == "نیم") {
                    seconds += mult / 2
                    used += i + 1; used += i + 2
                }
            }
            if (seconds > 0) {
                tokens.forEachIndexed { i, t ->
                    if (t == "دیگه" || t == "دیگر") used += i
                    if (t == "بعد") { used += i; if (tokens.getOrNull(i + 1) == "از") used += i + 1 }
                }
                return Result(now + (seconds * 1000).toLong(), used)
            }
        }

        // ---- absolute ----
        var hour = -1
        var minute = 0
        for (i in tokens.indices) {   // "ربع به ۸" = 7:45
            if (tokens[i] == "ربع" && tokens.getOrNull(i + 1) == "به") {
                val n = nums.firstOrNull { it.start == i + 2 } ?: continue
                hour = (n.value + 23) % 24
                minute = 45
                used += i; used += i + 1
                (n.start..n.end).forEach { used += it }
            }
        }
        if (hour < 0) {
            val si = tokens.indexOf("ساعت")
            val n = (if (si >= 0) nums.firstOrNull { it.start > si && it.start <= si + 2 } else null) ?: return null
            hour = n.value
            used += si
            (n.start..n.end).forEach { used += it }
            val j = n.end + 1
            val next = tokens.getOrNull(j)
            if (next == "و") {
                val nx = tokens.getOrNull(j + 1)
                when {
                    nx == "نیم" -> { minute = 30; used += j; used += j + 1 }
                    nx == "ربع" -> { minute = 15; used += j; used += j + 1 }
                    else -> nums.firstOrNull { it.start == j + 1 }?.let {
                        if (it.value < 60) {
                            minute = it.value
                            used += j
                            (it.start..it.end).forEach { u -> used += u }
                            if (tokens.getOrNull(it.end + 1) == "دقیقه") used += it.end + 1
                        }
                    }
                }
            } else if (next != null && next.length == 2 && next.toIntOrNull() != null && next.toInt() < 60) {
                minute = next.toInt()           // "8:30" arrives as "8 30"
                used += j
            }
        }

        var period = 0
        var dayOffset: Int? = null
        var weekday: Int? = null
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            when {
                t == "ظهر" && tokens.getOrNull(i - 1) == "از" && tokens.getOrNull(i - 2) == "بعد" -> {
                    period = 3; used += i; used += i - 1; used += i - 2
                }
                t == "صبح" -> { period = 1; used += i }
                t == "ظهر" -> { period = 2; used += i }
                t == "عصر" || t == "غروب" -> { period = 3; used += i }
                t == "شب" -> { period = 4; used += i }
                t == "امروز" -> { dayOffset = 0; used += i }
                t == "فردا" && tokens.getOrNull(i - 1) == "پس" -> { dayOffset = 2; used += i; used += i - 1 }
                t == "فردا" -> { dayOffset = 1; used += i }
                t == "پسفردا" -> { dayOffset = 2; used += i }
                else -> dayAt(tokens, i)?.let { (d, len) ->
                    weekday = d
                    for (k in 0 until len) used += i + k
                    i += len - 1
                }
            }
            i++
        }

        when (period) {
            1 -> if (hour == 12) hour = 0
            2 -> if (hour in 1..5) hour += 12
            3 -> if (hour < 12) hour += 12
            4 -> if (hour in 6..11) hour += 12 else if (hour == 12) hour = 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null

        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        dayOffset?.let { cal.add(Calendar.DAY_OF_YEAR, it) }
        weekday?.let { wd ->
            var add = (wd - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
            if (add == 0 && dayOffset == null) add = 0
            cal.add(Calendar.DAY_OF_YEAR, add)
        }
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        if (cal.timeInMillis <= now) {
            when {
                dayOffset == null && weekday == null && period == 0 && hour in 1..11 -> {
                    cal.add(Calendar.HOUR_OF_DAY, 12)            // "ساعت ۸" said at 2 pm means 8 pm
                    if (cal.timeInMillis <= now) cal.add(Calendar.HOUR_OF_DAY, 12)
                }
                weekday != null -> cal.add(Calendar.DAY_OF_YEAR, 7)
                else -> cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return Result(cal.timeInMillis, used)
    }
}
