package railcomet.core

/** Finds stations and trains even when they are misspelt. */
object Fuzzy {
    private val drop = Regex("\\b(jn|junction|jnc|terminus|railway|station|city|the|dr|m\\.?g\\.?r\\.?|puratchi|thalaivar|ksr|smvt|sir|m)\\b")
    /** Tamil vowels can be typed as one sign or as two that look the same, so both become one. */
    fun norm(s: String): String = (if (s.all { it < '\u0080' }) s else java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)).lowercase().replace('&', ' ').replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
    /** Sounds that English spellings of Tamil names write in many ways: Tiruchchirappalli, Trichy, Thiruchirapalli. */
    fun sound(s: String): String {
        var x = norm(s).replace(drop, " ").replace(" ", "")
        for ((a, b) in listOf("tiruchchirappalli" to "trichy", "tiruchirappalli" to "trichy", "tiruchirapalli" to "trichy", "thiruchirappalli" to "trichy", "thiruchirapalli" to "trichy", "tiruchi" to "trichy", "bangalore" to "bengaluru", "madras" to "chennai", "tuticorin" to "tutukkudi", "thoothukudi" to "tutukkudi", "trivandrum" to "tiruvanantapuram", "pondicherry" to "puducherry", "cochin" to "kochi", "calicut" to "kozhikode", "tanjore" to "tanjavur", "mysore" to "mysuru")) x = x.replace(a, b)
        x = x.replace("th", "t").replace("dh", "d").replace("zh", "l").replace("ee", "i").replace("oo", "u").replace("ou", "u").replace("ck", "k").replace("sh", "s").replace("w", "v").replace("ph", "p")
        return x.replace(Regex("(.)\\1+"), "$1")
    }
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
        val a = sound(q); val b = sound(name); if (a.isEmpty()) return null
        if (a == b) return 0
        if (b.startsWith(a)) return 1
        if (norm(name).split(' ').any { sound(it).startsWith(a) }) return 2
        if (a.length >= 3 && b.contains(a)) return 3
        val max = when { a.length <= 3 -> 0; a.length <= 5 -> 1; a.length <= 9 -> 2; else -> 3 }
        if (max == 0) return null
        val whole = distance(a, b, max); if (whole <= max) return 3 + whole
        val part = if (b.length > a.length) distance(a, b.take(a.length), max) else max + 1
        if (part <= max) return 5 + part
        return norm(name).split(' ').map { sound(it) }.filter { it.length >= 4 }.minOfOrNull { distance(a, it, max) }?.takeIf { it <= max }?.let { 6 + it }
    }
}

/** What people and notices call a station, turned into its code. */
class StationIndex(val all: List<Station>) {
    val byCode = all.associateBy { it.code }
    private val bySound: Map<String, Station> = HashMap<String, Station>().apply { for (s in all.asReversed()) { put(Fuzzy.sound(s.name), s); s.ta?.let { put(Fuzzy.norm(it), s) } } }
    private val alias = mapOf(
        "chennai central" to "MAS", "dr mgr chennai central" to "MAS", "mgr chennai central" to "MAS", "puratchi thalaivar dr mgr central" to "MAS", "puratchi thalaivar dr m g r central" to "MAS", "madras central" to "MAS", "central" to "MAS",
        "chennai egmore" to "MS", "egmore" to "MS", "chennai beach" to "MSB", "beach" to "MSB", "ksr bengaluru" to "SBC", "bengaluru" to "SBC", "bangalore" to "SBC", "smvt bengaluru" to "SMVB", "sir m visvesvaraya terminal" to "SMVB",
        "trichy" to "TPJ", "tiruchi" to "TPJ", "tiruchirappalli" to "TPJ", "tiruchchirappalli" to "TPJ", "madurai" to "MDU", "coimbatore" to "CBE", "nellai" to "TEN", "tirunelveli" to "TEN", "kovai" to "CBE", "villupuram" to "VM", "viluppuram" to "VM", "thiruvananthapuram central" to "TVC", "nagercoil" to "NCJ", "tuticorin" to "TN", "thoothukudi" to "TN",
        "கோவை" to "CBE", "நெல்லை" to "TEN", "எழும்பூர்" to "MS", "எக்மோர்" to "MS", "சென்ட்ரல்" to "MAS",
    ).mapKeys { Fuzzy.norm(it.key) }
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
        val near = all.filter { Fuzzy.distance(s, Fuzzy.sound(it.name), 1) <= 1 }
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
        val own = alias[n]
        return all.mapNotNull { s ->
            val k = when { s.code == own -> -2; s.code == code -> if (code.length >= 2) -1 else 9; s.ta != null && Fuzzy.norm(s.ta).startsWith(n) -> 0; s.ta != null && Fuzzy.norm(s.ta).contains(" $n") -> 1; else -> Fuzzy.score(q, s.name) } ?: return@mapNotNull null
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
