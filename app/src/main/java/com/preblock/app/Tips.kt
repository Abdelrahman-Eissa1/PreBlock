package com.preblock.app

import android.content.Context
import java.util.Calendar

data class Tip(val emoji: String, val title: String, val body: String)

/** Habit tips about doom scrolling and phone use. Stored in strings.xml as "emoji|title|body". */
object Tips {

    fun all(ctx: Context): List<Tip> =
        ctx.resources.getStringArray(R.array.tips).map {
            val p = it.split("|", limit = 3)
            Tip(p[0].trim(), p.getOrElse(1) { "" }.trim(), p.getOrElse(2) { "" }.trim())
        }

    /** The same tip all day, a new one each day. */
    fun indexOfTheDay(ctx: Context): Int =
        Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % all(ctx).size
}
