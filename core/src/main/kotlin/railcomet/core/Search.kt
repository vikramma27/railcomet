package railcomet.core

/** Finds stations and trains even when they are misspelt. */
object Fuzzy {
    private val drop = setOf("jn", "junction", "jnc", "terminus", "railway", "station", "city", "the", "dr", "mgr", "puratchi", "thalaivar", "ksr", "smvt", "sir", "m")
    private val marks = setOf(Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK, Character.LETTER_NUMBER, Character.OTHER_NUMBER).map { it.toInt() }.toSet()
    /** Tamil vowels can be typed as one sign or as two that look the same, so both become one. */
    fun norm(s: String): String = (if (s.all { it < '\u0080' }) s else java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)).lowercase().let { x ->
        // By hand and not with a pattern: this runs for every station and every train whenever a letter is typed.
        val o = StringBuilder(x.length); var i = 0; while (i < x.length) { val c = x.codePointAt(i); i += Character.charCount(c); if (Character.isLetterOrDigit(c) || Character.getType(c) in marks) o.appendCodePoint(c) else if (o.isNotEmpty() && o.last() != ' ') o.append(' ') }; if (o.isNotEmpty() && o.last() == ' ') o.setLength(o.length - 1); o.toString() }
    private val same = listOf("tiruchchirappalli" to "trichy", "tiruchirappalli" to "trichy", "tiruchirapalli" to "trichy", "thiruchirappalli" to "trichy", "thiruchirapalli" to "trichy", "tiruchi" to "trichy", "bangalore" to "bengaluru", "madras" to "chennai", "tuticorin" to "tutukkudi", "thoothukudi" to "tutukkudi", "trivandrum" to "tiruvanantapuram", "pondicherry" to "puducherry", "cochin" to "kochi", "calicut" to "kozhikode", "tanjore" to "tanjavur", "mysore" to "mysuru",
        "th" to "t", "dh" to "d", "zh" to "l", "ee" to "i", "oo" to "u", "ou" to "u", "ck" to "k", "sh" to "s", "w" to "v", "ph" to "p")
    /** Sounds that English spellings of Tamil names write in many ways: Tiruchchirappalli, Trichy, Thiruchirapalli. */
    fun sound(s: String): String {
        var x = norm(s).split(' ').filter { it !in drop }.joinToString(""); for ((a, b) in same) if (a in x) x = x.replace(a, b)
        return buildString(x.length) { for (c in x) if (isEmpty() || last() != c) append(c) }
    }
    /** How a name sounds, as a whole and word by word. Worked out once and kept, because the same names are compared again with every letter. */
    private class Heard(name: String) { val whole = sound(name); val words = norm(name).split(' ').map { sound(it) } }
    private val names = java.util.concurrent.ConcurrentHashMap<String, Heard>()
    private fun heard(name: String): Heard = names[name] ?: Heard(name).also { if (names.size > 20_000) names.clear(); names[name] = it }
    fun known(name: String): String = heard(name).whole
    @Volatile private var typed = "" to ""
    private fun ask(q: String): String = typed.let { (a, b) -> if (a == q) b else sound(q).also { typed = q to it } }
    fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var p = IntArray(b.length + 1) { it }; var q = IntArray(b.length + 1)
        for (i in 1..a.length) {
            q[0] = i; var best = i
            for (j in 1..b.length) { q[j] = minOf(p[j] + 1, q[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); if (q[j] < best) best = q[j] }
            if (best > max) return max + 1
            val r = p; p = q; q = r
        }
        return p[b.length]
    }
    /** 0 is perfect; null is no match. */
    fun score(q: String, name: String): Int? {
        val a = ask(q); if (a.isEmpty()) return null; val h = heard(name); val b = h.whole
        if (a == b) return 0
        // "qqqqqq" sounds like one letter, but nobody means every name with a q by it.
        if (a.length < 2 && q.count(Char::isLetterOrDigit) > 2) return null
        if (b.startsWith(a)) return 1
        if (h.words.any { it.startsWith(a) }) return 2
        if (a.length >= 3 && b.contains(a)) return 3
        val max = when { a.length <= 3 -> 0; a.length <= 5 -> 1; a.length <= 9 -> 2; else -> 3 }
        if (max == 0) return null
        val whole = distance(a, b, max); if (whole <= max) return 3 + whole
        val part = if (b.length > a.length) distance(a, b.take(a.length), max) else max + 1
        if (part <= max) return 5 + part
        return h.words.filter { it.length >= 4 }.minOfOrNull { distance(a, it, max) }?.takeIf { it <= max }?.let { 6 + it }
    }
}

/** The numbers in what somebody typed or pasted into the search box. */
object Asked {
    private val words = Regex("(?i)\\b(?:train|pnr|number|num|no)\\b|ரயில்|எண்")
    private val inside = Regex("(?<![0-9])[0-9]{5}(?![0-9])"); private val booking = Regex("(?<![0-9])([0-9]{3})[ -]?([0-9]{3})[ -]?([0-9]{4})(?![0-9])")
    private fun plain(q: String) = buildString { for (c in q) { val d = Character.digit(c, 10); append(if (c.isDigit() && d >= 0) '0' + d else if (c in "\u2010\u2011\u2012\u2013\u2014\u2212") '-' else if (c == '\u00a0') ' ' else c) } }
    /** The digits alone when nothing else was asked for: "12635", "451-2345678", "PNR: 451 234 5678", "Train No. 12635". */
    fun number(q: String): String? { val s = plain(q).replace(words, " "); return if (s.any { it in '0'..'9' } && s.all { it in '0'..'9' || it in " -.:#" }) s.filter { it in '0'..'9' } else null }
    fun pnr(q: String): String? = number(q).let { n -> if (n != null) n.takeIf { it.length == 10 } else booking.find(plain(q))?.destructured?.let { (a, b, c) -> a + b + c } }
    /** "12635 Vaigai Express" or "VAIGAI EXP (12635)", as other apps write it. */
    fun train(q: String): String? = number(q).let { n -> if (n != null) n.takeIf { it.length == 5 } else inside.find(plain(q))?.value }
    fun without(q: String, no: String) = plain(q).replace(no, " ").replace(words, " ").trim(' ', '-', '.', ':', '#', '(', ')', '/')
}

/** What people and notices call a station, turned into its code. */
class StationIndex(val all: List<Station>) {
    val byCode = all.associateBy { it.code }
    private val bySound: Map<String, Station> = HashMap<String, Station>().apply { for (s in all.asReversed()) { put(Fuzzy.known(s.name), s); s.ta?.let { put(Fuzzy.norm(it), s) } } }
    private val alias = mapOf(
        "chennai central" to "MAS", "dr mgr chennai central" to "MAS", "mgr chennai central" to "MAS", "puratchi thalaivar dr mgr central" to "MAS", "puratchi thalaivar dr m g r central" to "MAS", "madras central" to "MAS", "central" to "MAS", "moore market" to "MASS", "moore market complex" to "MASS", "chennai moore market complex" to "MASS", "central suburban" to "MASS",
        "chennai egmore" to "MS", "egmore" to "MS", "chennai beach" to "MSB", "beach" to "MSB", "ksr bengaluru" to "SBC", "bengaluru" to "SBC", "bangalore" to "SBC", "smvt bengaluru" to "SMVB", "sir m visvesvaraya terminal" to "SMVB",
        "trichy" to "TPJ", "tiruchi" to "TPJ", "tiruchirappalli" to "TPJ", "tiruchchirappalli" to "TPJ", "madurai" to "MDU", "coimbatore" to "CBE", "nellai" to "TEN", "tirunelveli" to "TEN", "kovai" to "CBE", "villupuram" to "VM", "viluppuram" to "VM", "thiruvananthapuram central" to "TVC", "nagercoil" to "NCJ", "tuticorin" to "TN", "thoothukudi" to "TN",
        "கோவை" to "CBE", "நெல்லை" to "TEN", "எழும்பூர்" to "MS", "எக்மோர்" to "MS", "சென்ட்ரல்" to "MAS",
    ).mapKeys { Fuzzy.norm(it.key) }
    /** A city with several stations. Whoever types only its name means one of the big ones, not Chennai Park because its name is the shortest. */
    private val cities = mapOf("chennai" to listOf("MS", "MAS", "TBM", "MSB"), "madras" to listOf("MS", "MAS", "TBM", "MSB"), "சென்னை" to listOf("MS", "MAS", "TBM", "MSB"), "thiruvananthapuram" to listOf("TVC", "TVCN"), "trivandrum" to listOf("TVC", "TVCN"), "திருவனந்தபுரம்" to listOf("TVC", "TVCN"),
        "bengaluru" to listOf("SBC", "SMVB", "BNC"), "bangalore" to listOf("SBC", "SMVB", "BNC"), "பெங்களூரு" to listOf("SBC", "SMVB", "BNC"), "ernakulam" to listOf("ERS", "ERN"), "coimbatore" to listOf("CBE", "CBF"), "salem" to listOf("SA"), "tirunelveli" to listOf("TEN"), "madurai" to listOf("MDU"), "nagercoil" to listOf("NCJ", "NJT")).mapKeys { Fuzzy.norm(it.key) }
    /** The main stations of a city, the first one first. From the fifth letter on it is clear which city is meant. */
    private fun main(n: String): List<String> = cities[n] ?: if (n.length < 5) emptyList() else cities.entries.firstOrNull { it.key.startsWith(n) || (Fuzzy.sound(n).let { s -> s.length >= 5 && Fuzzy.sound(it.key).startsWith(s) }) }?.value.orEmpty()
    /** What may be meant by one end of "Chennai to Madurai": both big stations of a city, or else the best match. */
    fun ends(q: String): List<String> = cities[Fuzzy.norm(q)]?.filter { it in byCode }?.take(2)?.ifEmpty { null } ?: listOfNotNull(search(q, 1).firstOrNull()?.code)
    operator fun get(code: String?) = byCode[code]
    fun name(code: String?) = byCode[code]?.label ?: code ?: "?"
    /** Strict on purpose: a notice's station must be recognised, not guessed. */
    fun resolve(name: String): String? {
        val n = Fuzzy.norm(name).removeSuffix(" railway station").removeSuffix(" station").trim(); if (n.isEmpty()) return null
        alias[n]?.let { if (it in byCode || all.isEmpty()) return it }
        byCode[name.trim()]?.let { return it.code }
        alias[n.removeSuffix(" jn").removeSuffix(" junction").trim()]?.let { if (it in byCode) return it }
        bySound[Fuzzy.sound(name)]?.let { return it.code }
        val s = Fuzzy.sound(name); if (s.length < 6) return null
        val near = all.filter { Fuzzy.distance(s, Fuzzy.known(it.name), 1) <= 1 }
        return near.singleOrNull()?.code
    }
    /**
     * What the name of a train or a notice would say of this station: "Madurai", never "Madurai Junction", and "Chennai" for its two big ones.
     * Only good for choosing which trains are worth a closer look.
     */
    fun mark(code: String?): String? = byCode[code]?.let { s -> Fuzzy.sound(s.name.replace(Regex("(?i)\\b(?:central|egmore|town|cantonment|cantt\\.?)"), " ")).takeIf { it.length > 3 } ?: Fuzzy.sound(s.name).takeIf { it.length > 3 } }
    fun search(q: String, limit: Int = 8): List<Station> {
        val n = Fuzzy.norm(q); if (n.isEmpty()) return emptyList()
        val code = q.trim().uppercase()
        val own = alias[n]; val main = main(n)
        return all.mapNotNull { s ->
            val k = when { s.code == own -> -20; s.code in main -> main.indexOf(s.code) - 10; s.code == code -> if (code.length >= 2) -1 else 9; s.ta != null && Fuzzy.norm(s.ta).startsWith(n) -> 0; s.ta != null && Fuzzy.norm(s.ta).contains(" $n") -> 1; else -> Fuzzy.score(q, s.name) } ?: return@mapNotNull null
            Triple(k, s.name.length, s)
        }.sortedWith(compareBy({ it.first }, { it.second })).take(limit).map { it.third }
    }
    fun near(lat: Double, lon: Double, limit: Int = 6) = all.map { it to Geo.km(lat, lon, it.lat, it.lon) }.sortedBy { it.second }.take(limit)
}

object Geo {
    fun km(a: Double, b: Double, c: Double, d: Double): Double {
        val p = Math.PI / 180; val h = Math.sin((c - a) * p / 2).let { it * it } + Math.cos(a * p) * Math.cos(c * p) * Math.sin((d - b) * p / 2).let { it * it }
        return 12742 * Math.asin(Math.sqrt(h.coerceIn(0.0, 1.0)))
    }
}
