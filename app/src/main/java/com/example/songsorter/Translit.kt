package com.example.songsorter

/** תעתיק אוטומטי מאנגלית לעברית: מילון שמות נפוצים + כללי תעתיק לשאר. */
object Translit {

    private val dict = mapOf(
        // שמות פרטיים
        "avraham" to "אברהם", "abraham" to "אברהם", "avi" to "אבי", "moshe" to "משה", "moses" to "משה",
        "yaakov" to "יעקב", "yaacov" to "יעקב", "jacob" to "יעקב", "yitzchak" to "יצחק", "yitzhak" to "יצחק",
        "isaac" to "יצחק", "shlomo" to "שלמה", "solomon" to "שלמה", "david" to "דוד", "dovid" to "דוד",
        "yossi" to "יוסי", "yosef" to "יוסף", "joseph" to "יוסף", "mordechai" to "מרדכי", "benny" to "בני",
        "beni" to "בני", "mendy" to "מענדי", "menachem" to "מנחם", "meir" to "מאיר", "shmuel" to "שמואל",
        "samuel" to "שמואל", "uri" to "אורי", "ari" to "ארי", "eli" to "אלי", "eliyahu" to "אליהו",
        "yehuda" to "יהודה", "yehudah" to "יהודה", "israel" to "ישראל", "yisrael" to "ישראל",
        "daniel" to "דניאל", "dan" to "דן", "noam" to "נועם", "nachman" to "נחמן", "chaim" to "חיים",
        "haim" to "חיים", "motti" to "מוטי", "motty" to "מוטי", "shuli" to "שולי", "yaniv" to "יניב",
        "yoel" to "יואל", "shimon" to "שמעון", "simon" to "שמעון", "aharon" to "אהרן", "aaron" to "אהרן",
        "ephraim" to "אפרים", "efraim" to "אפרים", "gad" to "גד", "elad" to "אלעד", "itzik" to "איציק",
        "ido" to "עידו", "omer" to "עומר", "ohad" to "אוהד", "nissim" to "נסים", "refael" to "רפאל",
        "rafael" to "רפאל", "michael" to "מיכאל", "gabriel" to "גבריאל", "yoni" to "יוני", "dudu" to "דודו",
        // שמות משפחה / כינויים
        "fried" to "פריד", "friedman" to "פרידמן", "schwartz" to "שוורץ", "shwartz" to "שוורץ",
        "katz" to "כץ", "levi" to "לוי", "cohen" to "כהן", "kohen" to "כהן", "klein" to "קליין",
        "stern" to "שטרן", "weiss" to "וייס", "gold" to "גולד", "rubin" to "רובין", "berger" to "ברגר",
        "band" to "להקת", "choir" to "מקהלת", "boys" to "בנים", "orchestra" to "תזמורת",
        // מילים נפוצות בשירים
        "shabbat" to "שבת", "shalom" to "שלום", "medley" to "מחרוזת", "hallel" to "הלל", "baruch" to "ברוך",
        "hashem" to "השם", "olam" to "עולם", "ata" to "אתה", "ani" to "אני", "yeshua" to "ישועה",
        "love" to "אהבה", "heart" to "לב", "soul" to "נשמה", "home" to "בית", "mother" to "אמא",
        "father" to "אבא", "king" to "מלך", "light" to "אור", "peace" to "שלום", "song" to "שיר",
        "songs" to "שירים", "wedding" to "חתונה", "dance" to "ריקוד", "the" to "", "and" to "ו",
        "live" to "בהופעה", "remix" to "רמיקס", "acoustic" to "אקוסטי", "feat" to "עם", "ft" to "עם"
    )

    private val digraphs = listOf(
        "tch" to "צ'", "sch" to "ש", "sh" to "ש", "ch" to "ח", "kh" to "ח", "tz" to "צ", "ts" to "צ",
        "th" to "ת", "ph" to "פ", "ck" to "ק", "ee" to "י", "oo" to "ו", "ou" to "ו", "ai" to "י",
        "ay" to "י", "ei" to "י", "ey" to "י", "ie" to "י", "qu" to "קו", "gh" to "ג"
    )

    private val cons = mapOf(
        'b' to "ב", 'd' to "ד", 'f' to "פ", 'g' to "ג", 'h' to "ה", 'j' to "ג'", 'k' to "ק", 'l' to "ל",
        'm' to "מ", 'n' to "נ", 'p' to "פ", 'q' to "ק", 'r' to "ר", 's' to "ס", 't' to "ט", 'v' to "ו",
        'w' to "ו", 'x' to "קס", 'z' to "ז", 'y' to "י"
    )

    private fun Char.isLatin() = this in 'a'..'z' || this in 'A'..'Z'

    fun hasLatin(s: String) = s.any { it.isLatin() }

    fun toHebrew(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i].isLatin()) {
                var j = i
                while (j < s.length && s[j].isLatin()) j++
                sb.append(word(s.substring(i, j)))
                i = j
            } else {
                sb.append(s[i]); i++
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun word(w: String): String {
        val lower = w.lowercase()
        dict[lower]?.let { return it }
        return translit(lower)
    }

    private fun translit(w: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < w.length) {
            val dg = digraphs.firstOrNull { w.startsWith(it.first, i) }
            if (dg != null) { out.append(dg.second); i += dg.first.length; continue }
            val c = w[i]
            val atStart = i == 0
            val atEnd = i == w.length - 1
            when (c) {
                'a', 'e' -> if (atStart) out.append("א") else if (atEnd && c == 'a') out.append("ה")
                'i' -> out.append(if (atStart) "אי" else "י")
                'o', 'u' -> out.append(if (atStart) "או" else "ו")
                'c' -> out.append(if (i + 1 < w.length && w[i + 1] in "eiy") "ס" else "ק")
                else -> out.append(cons[c] ?: c.toString())
            }
            i++
        }
        return finalForms(out.toString().replace(Regex("(.)\\1+"), "$1"))
    }

    private fun finalForms(s: String): String {
        if (s.isEmpty()) return s
        val last = when (s.last()) {
            'כ' -> 'ך'; 'מ' -> 'ם'; 'נ' -> 'ן'; 'פ' -> 'ף'; 'צ' -> 'ץ'
            else -> s.last()
        }
        return s.dropLast(1) + last
    }
}
