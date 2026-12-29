package railcomet.core

import kotlinx.serialization.json.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

/** Loko (https://loko.devh.in), a free service that phones may ask for a PNR without a key. Its form is at https://loko.devh.in/docs/pnr-status, read on 28 Dec 2026. */
object Loko {
    const val NAME = "Loko"; const val HOME = "https://loko.devh.in"
    /** Its rule: these words beside its data, on every screen. */
    val credit get() = t("Train data by Loko", "ரயில் தரவு வழங்குவது Loko")
    /** The same where nothing can be tapped, such as a notification. */
    val written get() = "$credit, loko.devh.in"
    private val DAY = DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT); private val CODE = Regex("[A-Z]{1,6}"); private val COACH = Regex("C\\d{1,2}[UL]|[A-Z]{1,3}\\d{0,2}"); private val WORD = Regex("[A-Z][A-Z ]{1,20}")

    /** The ticket in its answer, or null when anything about it is not as described. Half an answer could put a wrong seat on the screen, and another service can still be asked. */
    fun read(text: String, pnr: String): Pnr? = runCatching {
        val o = J.parseToJsonElement(text).jsonObject; if (o.word("pnr") != pnr) return null
        val no = o.word("train_number")?.takeIf { Regex("\\d{5}").matches(it) } ?: return null; val day = LocalDate.parse(o.word("doj") ?: return null, DAY)
        fun station(k: String) = (o[k] as? JsonObject)?.word("code")?.uppercase()?.takeIf(CODE::matches)
        val from = station("boarding_station") ?: return null; val to = station("destination_station") ?: return null
        val l = o["passengers"]!!.jsonArray; if (l.size !in 1..12 || o.word("passenger_count")?.let { it != "${l.size}" } == true) return null
        val people = l.map { x -> val p = x.jsonObject; val now = p.word("current_status"); val then = p.word("booking_status"); if (now == null && then == null) return null
            // Where nothing has been given yet the railway writes 0 or a dash. That is never a seat.
            val coach = p.word("coach")?.uppercase()?.takeIf(COACH::matches); val b = p.word("berth")?.uppercase()?.let { Regex("0*(\\d{1,3})(?:[ /,-]*([A-Z][A-Z ]*))?").matchEntire(it) }; val berth = b?.groupValues?.get(1)?.takeIf { coach != null && it.toInt() > 0 }
            PnrRider(then, now, coach, berth, (p.word("berth_type")?.uppercase() ?: b?.groupValues?.get(2))?.takeIf { berth != null && WORD.matches(it) }) }
        Pnr(no, o.word("train_name"), day.toString(), from, to, o.word("class"), (o["chart_prepared"] as? JsonPrimitive)?.booleanOrNull, people)
    }.getOrNull()
    private fun JsonObject.word(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}
