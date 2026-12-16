package dev.taskdesk.mobile

/**
 * Repeat a task on a schedule without writing a cron (port of web/repeat.ts and ios/Taskdesk/RepeatRule.swift).
 */
enum class RepeatKind(val labelKey: String) {
    OFF("Off"), // i18n-ignore: tr() at render
    DAY("Every day"), // i18n-ignore: tr() at render
    WEEKDAY("Every weekday"), // i18n-ignore: tr() at render
    WEEK("Every week"), // i18n-ignore: tr() at render
    MONTH("Every month"), // i18n-ignore: tr() at render
    CRON("Custom (cron)"), // i18n-ignore: tr() at render
}

data class RepeatSchedule(
    val kind: RepeatKind = RepeatKind.OFF,
    val hour: Int = 9,
    val minute: Int = 0,
    /** 0 = Sunday ... 6 = Saturday */
    val weekday: Int = 1,
    /** 1..28 */
    val date: Int = 1,
    val cron: String = "0 9 * * 1-5",
) {
    val timeString: String get() = "$hour:${"%02d".format(minute)}"

    fun toCron(): String? = when (kind) {
        RepeatKind.OFF -> null
        RepeatKind.CRON -> cron.trim().replace(Regex("\\s+"), " ").ifEmpty { null }
        RepeatKind.DAY -> "$minute $hour * * *"
        RepeatKind.WEEKDAY -> "$minute $hour * * 1-5"
        RepeatKind.WEEK -> "$minute $hour * * ${weekday.coerceIn(0, 6)}"
        RepeatKind.MONTH -> "$minute $hour ${date.coerceIn(1, 28)} * *"
    }

    val problem: String? get() = if (kind == RepeatKind.CRON) cronProblem(cron) else null

    fun words(): String = when (kind) {
        RepeatKind.OFF -> tr("Off")
        RepeatKind.DAY -> tr("Every day {time}", "time" to timeString)
        RepeatKind.WEEKDAY -> tr("Every weekday {time}", "time" to timeString)
        RepeatKind.WEEK -> tr("Every {day} {time}", "day" to tr(WEEKDAYS.getOrElse(weekday) { "Monday" }), "time" to timeString)
        RepeatKind.MONTH -> {
            val suffix = if (date % 100 in 11..13) "th" else when (date % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
            val ord = tr("{n}$suffix", "n" to date)
            tr("Every month on the {date} {time}", "date" to ord, "time" to timeString)
        }
        RepeatKind.CRON -> tr("Custom: {cron}", "cron" to cron.trim().replace(Regex("\\s+"), " "))
    }

    companion object {
        val WEEKDAYS = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday") // i18n-ignore: tr() at render
        val WEEKDAY_ORDER = listOf(1, 2, 3, 4, 5, 6, 0)

        fun cronProblem(raw: String): String? {
            val f = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (f.size != 5) return "Use 5 fields: minute hour day-of-month month day-of-week."
            if (!f.all { it.matches(Regex("[\\d*,/-]+")) }) return "Use only numbers, *, commas, - and /."
            val m = f[0].toIntOrNull()
            if (!f[0].matches(Regex("\\d+")) || m == null || m > 59) return "Give one minute (0-59): a chat repeats at most once an hour."
            if (f[2].matches(Regex("\\d+")) && f[3].matches(Regex("\\d+")) && f[4] == "*") {
                return "This runs on one date only. Set a reminder instead."
            }
            return null
        }
    }
}
