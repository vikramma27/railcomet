package railcomet.core

/** Why a picture shows less than your own place. */
enum class Gap { NONE, NO_DETAILS, NO_NUMBER, WAITING, CANCELLED, UNRESERVED, NO_PLAN, UNSURE, ODD_NUMBER }
/**
 * What a picture of a ticket may show. [coach] is the inside to draw, null when nobody can say what it looks like; then the coach is shown from outside.
 * [no] is the place to light up, only when its position is certain. [gap] says what is missing, and [say] puts it in words.
 */
class Inside(val coach: Coach?, val no: Int?, val gap: Gap) {
    val say: String? get() = when (gap) {
        Gap.NONE -> null
        Gap.NO_DETAILS -> t("Your seat is not known yet. Check the PNR, open the ticket as a file or picture, or type in coach and seat.", "உங்கள் இருக்கை இன்னும் தெரியவில்லை. PNR-ஐச் சரிபார்க்கவும், டிக்கெட்டைக் கோப்பாக அல்லது படமாகத் திறக்கவும், அல்லது பெட்டி, இருக்கையை உள்ளிடவும்.")
        Gap.NO_NUMBER -> t("Confirmed. Coach or seat number has not been given yet.", "உறுதி. பெட்டி அல்லது இருக்கை எண் இன்னும் தரப்படவில்லை.")
        Gap.WAITING -> t("No place of your own yet.", "உங்களுக்கென இடம் இன்னும் இல்லை.")
        Gap.CANCELLED -> t("This ticket was cancelled.", "இந்த டிக்கெட் ரத்து செய்யப்பட்டது.")
        Gap.UNRESERVED -> t("An unreserved coach. Any free seat is yours.", "முன்பதிவில்லாப் பெட்டி. காலியான எந்த இருக்கையும் உங்களுக்கே.")
        Gap.NO_PLAN -> t("Coach and number are right, but no layout has been published for this coach.", "பெட்டியும் எண்ணும் சரி; ஆனால் இந்தப் பெட்டியின் அமைப்பு வெளியிடப்படவில்லை.")
        Gap.UNSURE -> t("Coaches of this class are built in more than one way, so the exact place is not marked.", "இந்த வகுப்புப் பெட்டிகள் ஒன்றுக்கு மேற்பட்ட அமைப்பில் உள்ளதால் சரியான இடம் குறிக்கப்படவில்லை.")
        Gap.ODD_NUMBER -> t("This number does not fit any known coach of this class. Compare it with your ticket.", "இந்த எண் இந்த வகுப்பின் எந்தப் பெட்டிக்கும் பொருந்தவில்லை. டிக்கெட்டுடன் ஒப்பிடவும்.")
    }
    companion object {
        fun of(k: Ticket): Inside {
            if (k.cancelled) return Inside(null, null, Gap.CANCELLED); val b = k.lights; if (Coaches.open(b?.coach)) return Inside(null, null, Gap.UNRESERVED); val w = k.where(b); w?.draw?.let { return Inside(it, w.no, Gap.NONE) }
            // The usual coach of the class is still true when the place in it is not known.
            val all = Coaches.types(k.train, k.trainName, k.cls, b?.coach); val like = all.firstOrNull(); val mine = k.mine?.booked
            return Inside(like, null, when {
                b?.no != null -> if (all.isEmpty()) Gap.NO_PLAN else if (all.none { it.find(b.no) != null } || w?.types?.isEmpty() != false) Gap.ODD_NUMBER else Gap.UNSURE
                b != null -> Gap.NO_NUMBER; mine == null -> Gap.NO_DETAILS
                else -> when (mine.stand) { Stand.SURE -> Gap.NO_NUMBER; Stand.SHARED, Stand.WAITING, Stand.FREE -> Gap.WAITING; Stand.GONE -> Gap.CANCELLED; Stand.OTHER -> Gap.NO_DETAILS } })
        }
    }
}

/** Somebody on it is confirmed, but the answer does not say where. In first class that is normal before the chart, elsewhere another service may know. */
val Pnr.seatless: Boolean get() = cls?.let(TicketReader::cls) != "1A" && passengers.any { p -> Rider(booking = p.booking, current = p.current, coach = p.coach, berth = p.berth, spot = p.spot).booked?.let { it.stand == Stand.SURE && !it.seated } == true }
