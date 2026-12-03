package il.deni.tracker.trade

/**
 * English name -> Hebrew letters, the way it SOUNDS (never a translation: "Green" is גרין, not "ירוק").
 * Used for players that are not in the dictionary. It is a phonetic approximation: the built-in
 * dictionary and your own corrections always win.
 */
object Transliterator {
    private val vowels = "aeiou"

    fun hebrew(name: String): String {
        val parts = Regex("[\\p{L}]+|[^\\p{L}]+").findAll(name.trim()).map { it.value }.toList()
        return parts.joinToString("") { p -> if (p.first().isLetter()) word(p) else if (p.all { it == '\'' || it == '’' || it == '.' }) "" else p }
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun isV(c: Char) = c in vowels
    private fun syllables(s: String) = Regex("[aeiouy]+").findAll(s).count().coerceAtLeast(1)

    private val special = mapOf("jr" to "ג'וניור", "sr" to "סניור", "ii" to "השני", "iii" to "השלישי", "iv" to "הרביעי", "mc" to "מק", "mac" to "מק")

    fun word(raw: String): String {
        val w = raw.lowercase()
        special[w]?.let { return it }
        val out = StringBuilder()
        var i = 0
        val syl = syllables(w)
        var firstVowelDone = false
        fun at(k: Int) = if (k in w.indices) w[k] else ' '
        fun starts(s: String) = w.startsWith(s, i)
        fun rest(n: Int) = w.length - i - n
        while (i < w.length) {
            val c = w[i]
            when {
                starts("tch") -> { out.append("צ'"); i += 3 }
                starts("dge") -> { out.append("ג'"); i += 3 }
                starts("igh") -> { out.append("יי"); i += 3; firstVowelDone = true }
                starts("ght") -> { out.append("ט"); i += 3 }
                starts("schr") -> { out.append("ש"); i += 3 }
                starts("sch") -> { out.append("סק"); i += 3 }
                starts("oung") -> { out.append("אנג"); i += 4; firstVowelDone = true }
                starts("que") && rest(3) == 0 -> { out.append("ק"); i += 3 }
                starts("chr") && i == 0 -> { out.append("קר"); i += 3 }
                starts("sh") -> { out.append("ש"); i += 2 }
                starts("ch") -> { out.append("צ'"); i += 2 }
                starts("ph") -> { out.append("פ"); i += 2 }
                starts("th") -> { out.append(if (rest(2) == 0) "ת'" else "ת"); i += 2 }
                starts("ck") -> { out.append("ק"); i += 2 }
                starts("kn") && i == 0 -> { out.append("נ"); i += 2 }
                starts("wr") && i == 0 -> { out.append("ר"); i += 2 }
                starts("wh") -> { out.append("ו"); i += 2 }
                starts("qu") -> { out.append("קו"); i += 2 }
                starts("zh") -> { out.append("ז'"); i += 2 }
                starts("gh") -> { if (i == 0) out.append("ג"); i += 2 }
                starts("ng") -> { out.append("נג"); i += 2 }
                starts("nk") -> { out.append("נק"); i += 2 }
                starts("ee") || starts("ea") || starts("ie") -> { out.append("י"); i += 2; firstVowelDone = true }
                starts("oo") -> { out.append("ו"); i += 2; firstVowelDone = true }
                starts("oa") -> { out.append("ו"); i += 2; firstVowelDone = true }
                starts("au") && i == 0 -> { out.append("או"); i += 2; firstVowelDone = true } // Austin
                starts("au") || starts("aw") -> { out.append("ו"); i += 2; firstVowelDone = true } // Paul, Shaw
                starts("ow") -> { out.append(if (rest(2) == 0) "ו" else "או"); i += 2; firstVowelDone = true }
                starts("ou") -> { out.append("או"); i += 2; firstVowelDone = true }
                starts("oy") || starts("oi") -> { out.append("וי"); i += 2; firstVowelDone = true }
                starts("ue") || starts("ui") -> { out.append("ו"); i += 2; firstVowelDone = true }
                starts("ay") || starts("ey") -> { out.append(if (rest(2) == 0 && syl >= 2) "י" else "יי"); i += 2; firstVowelDone = true }
                starts("ai") || starts("ei") -> { out.append("יי"); i += 2; firstVowelDone = true }
                // doubled consonants sound once
                c.isLetter() && !isV(c) && c != 'y' && at(i + 1) == c -> { i++ }
                c == 'a' -> {
                    val next = at(i + 1); val after = at(i + 2)
                    out.append(when {
                        i == 0 -> "א"
                        !firstVowelDone && !isV(next) && isV(after) && syl >= 2 -> "יי" // open first syllable: Ja-len, Ta-tum, Da-vis
                        rest(1) == 0 -> "ה"
                        else -> "א"
                    }); i++; firstVowelDone = true
                }
                c == 'e' -> { if (i == 0) out.append("א"); i++; firstVowelDone = true }
                c == 'i' -> { out.append("י"); i++; firstVowelDone = true }
                c == 'o' -> { out.append("ו"); i++; firstVowelDone = true }
                c == 'u' -> {
                    val n1 = at(i + 1); val n2 = at(i + 2)
                    out.append(if (!isV(n1) && n1 != ' ' && !isV(n2) && n2 != ' ') "א" else "ו") // closed syllable (Mur-ray, But-ler) vs open (Ta-tum)
                    i++; firstVowelDone = true
                }
                c == 'y' -> { out.append("י"); i++; firstVowelDone = true }
                c == 'c' -> { out.append(if (at(i + 1) in "eiy") "ס" else "ק"); i++ }
                c == 'g' -> { out.append(if (at(i + 1) in "eiy" && i > 0) "ג'" else "ג"); i++ }
                c == 'h' -> { if (!(rest(1) == 0 && i > 0 && isV(at(i - 1)))) out.append("ה"); i++ }
                c == 'x' -> { out.append("קס"); i++ }
                else -> { out.append(when (c) {
                    'b' -> "ב"; 'd' -> "ד"; 'f' -> "פ"; 'j' -> "ג'"; 'k' -> "ק"; 'l' -> "ל"; 'm' -> "מ"; 'n' -> "נ"
                    'p' -> "פ"; 'q' -> "ק"; 'r' -> "ר"; 's' -> "ס"; 't' -> "ט"; 'v' -> "ו"; 'w' -> "ו"; 'z' -> "ז"
                    else -> ""
                }); i++ }
            }
        }
        // final letter forms
        var r = out.toString()
        if (r.isNotEmpty()) {
            val last = r.last()
            val fin = when (last) { 'נ' -> "ן"; 'מ' -> "ם"; 'כ' -> "ך"; 'פ' -> "ף"; 'צ' -> "ץ"; else -> null }
            if (fin != null) r = r.dropLast(1) + fin
        }
        return r
    }
}
