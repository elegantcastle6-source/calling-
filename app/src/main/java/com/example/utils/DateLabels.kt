package com.example.utils

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Date labels for chats and call history ("Today", "Yesterday", "12 Dec 2026"). */
object DateLabels {

    fun isSameDay(a: Long, b: Long): Boolean {
        val first = Calendar.getInstance().apply { timeInMillis = a }
        val second = Calendar.getInstance().apply { timeInMillis = b }
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) &&
            first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
    }

    private fun isSameYear(a: Long, b: Long): Boolean {
        val first = Calendar.getInstance().apply { timeInMillis = a }
        val second = Calendar.getInstance().apply { timeInMillis = b }
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
    }

    /** "Today", "Yesterday" or a full date such as "12 Dec 2026". */
    fun dayLabel(timeMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        return when {
            isSameDay(timeMillis, nowMillis) -> "Today"
            isSameDay(timeMillis, nowMillis - DAY_MS) -> "Yesterday"
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timeMillis))
        }
    }

    /** "Today, 5:12 PM", "Yesterday, 5:12 PM", "12 Dec, 5:12 PM" or "12 Dec 2026, 5:12 PM". */
    fun dateTimeLabel(timeMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timeMillis))
        val day = when {
            isSameDay(timeMillis, nowMillis) -> "Today"
            isSameDay(timeMillis, nowMillis - DAY_MS) -> "Yesterday"
            isSameYear(timeMillis, nowMillis) ->
                SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timeMillis))
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(timeMillis))
        }
        return "$day, $time"
    }

    private const val DAY_MS = 86_400_000L
}
