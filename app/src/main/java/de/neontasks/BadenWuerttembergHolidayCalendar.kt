package de.neontasks

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * NYXO-eigener Feiertagskalender für Baden-Württemberg.
 * Erzeugt gesetzliche Feiertage und Adventssonntage lokal, ohne externe Kalendertexte.
 */
object BadenWuerttembergHolidayCalendar {
    data class Holiday(val date: LocalDate, val title: String)

    private val knownHolidayTitles = setOf(
        "neujahr", "new years day", "new year s day", "new year", "new years", "new year day", "new year s", "new year s day observed",
        "heilige drei konige", "epiphany", "three kings day", "three kings",
        "karfreitag", "good friday", "easter friday",
        "ostermontag", "easter monday",
        "tag der arbeit", "labour day", "labor day", "international workers day",
        "christi himmelfahrt", "ascension day", "ascension of jesus",
        "pfingstmontag", "whit monday", "pentecost monday", "whitmonday",
        "fronleichnam", "corpus christi", "feast of corpus christi",
        "tag der deutschen einheit", "german unity day", "day of german unity",
        "allerheiligen", "all saints day", "all hallows day",
        "1 weihnachtstag", "christmas day", "christmas", "christmas holiday", "christmas day observed",
        "2 weihnachtstag", "second christmas day", "boxing day", "st stephen s day", "saint stephen s day", "day after christmas",
        "erster advent", "erster adventssonntag", "1 advent", "1 adventssonntag",
        "zweiter advent", "zweiter adventssonntag", "2 advent", "2 adventssonntag",
        "dritter advent", "dritter adventssonntag", "3 advent", "3 adventssonntag",
        "vierter advent", "vierter adventssonntag", "4 advent", "4 adventssonntag",
        "first advent", "first sunday of advent", "1st advent", "1st sunday of advent",
        "second advent", "second sunday of advent", "2nd advent", "2nd sunday of advent",
        "third advent", "third sunday of advent", "3rd advent", "3rd sunday of advent",
        "fourth advent", "fourth sunday of advent", "4th advent", "4th sunday of advent"
    )

    fun isHolidayTitle(title: String): Boolean {
        val key = normalize(title)
        if (key in knownHolidayTitles) return true
        // Manche Feiertagsanbieter hängen Zusätze wie "(Observed)" oder das Jahr an.
        val compact = key.replace(" ", "")
        if (compact.startsWith("newyear") || compact.startsWith("christmas") || compact.startsWith("boxingday")) return true
        if (key.startsWith("1st christmas day") || key.startsWith("2nd christmas day")) return true
        return Regex("^(first|1st|1|one|second|2nd|2|two|third|3rd|3|three|fourth|4th|4|four)( sunday of)? advent( sunday)?$")
            .matches(key)
    }

    fun between(start: LocalDate, endExclusive: LocalDate): List<Holiday> {
        if (!start.isBefore(endExclusive)) return emptyList()
        val output = mutableListOf<Holiday>()
        for (year in (start.year - 1)..(endExclusive.year + 1)) {
            val easter = easterSunday(year)
            val fixed = listOf(
                LocalDate.of(year, 1, 1) to "Neujahr",
                LocalDate.of(year, 1, 6) to "Heilige Drei Könige",
                easter.minusDays(2) to "Karfreitag",
                easter.plusDays(1) to "Ostermontag",
                LocalDate.of(year, 5, 1) to "Tag der Arbeit",
                easter.plusDays(39) to "Christi Himmelfahrt",
                easter.plusDays(50) to "Pfingstmontag",
                easter.plusDays(60) to "Fronleichnam",
                LocalDate.of(year, 10, 3) to "Tag der Deutschen Einheit",
                LocalDate.of(year, 11, 1) to "Allerheiligen",
                LocalDate.of(year, 12, 25) to "1. Weihnachtstag",
                LocalDate.of(year, 12, 26) to "2. Weihnachtstag"
            )
            output += fixed.map { Holiday(it.first, it.second) }
            val fourthAdvent = LocalDate.of(year, 12, 24).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
            for (number in 1..4) {
                output += Holiday(fourthAdvent.minusWeeks((4 - number).toLong()), "$number. Advent")
            }
        }
        return output.filter { !it.date.isBefore(start) && it.date.isBefore(endExclusive) }
            .distinctBy { it.date to it.title }
            .sortedBy { it.date }
    }

    private fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)
        .replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
        .replace("’", "'").replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim().replace(Regex("\\s+"), " ")

    // Gregorian Easter calculation (Meeus/Jones/Butcher).
    private fun easterSunday(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }
}
