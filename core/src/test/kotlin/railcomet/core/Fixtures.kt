package railcomet.core

import java.time.Instant

val STN = StationIndex(listOf(
    Station("MS", "Chennai Egmore", "சென்னை எழும்பூர்", 13.0783, 80.2609), Station("MAS", "MGR Chennai Central", null, 13.0827, 80.2757), Station("TBM", "Tambaram", null, 12.9249, 80.1185),
    Station("CGL", "Chengalpattu Junction", null, 12.6933, 79.9807), Station("VM", "Villupuram Junction", null, 11.9410, 79.4990), Station("VRI", "Vriddhachalam Junction", null, 11.5130, 79.3160),
    Station("ALU", "Ariyalur", null, 11.1400, 79.0730), Station("TPJ", "Tiruchchirappalli Junction", "திருச்சிராப்பள்ளி", 10.7950, 78.6850), Station("DG", "Dindigul Junction", null, 10.3530, 77.9850),
    Station("MDU", "Madurai Junction", "மதுரை", 9.9200, 78.1100), Station("SBC", "KSR Bengaluru", null, 12.9780, 77.5700), Station("JTJ", "Jolarpettai Junction", null, 12.5670, 78.5770), Station("KPD", "Katpadi Junction", null, 12.9720, 79.1380),
    Station("ERS", "Ernakulam Junction", null, 9.9690, 76.2920), Station("PER", "Perambur", null, 13.1080, 80.2440), Station("TN", "Tuticorin", null, 8.8050, 78.1550), Station("TEN", "Tirunelveli Junction", null, 8.7300, 77.7110),
    // Two whose codes are also the short names of a class and of a quota.
    Station("SL", "Surathkal", null, 13.0100, 74.7900), Station("LD", "Londa Junction", null, 15.4500, 74.5000)))
/** Made-up times in the shape of real trains. */
val DAYTRAIN = Train("12635", "Vaigai Express", "SF", "1111111", listOf("2S", "CC"), stops = listOf(Stop("MS", null, 800, 0.0), Stop("TBM", 828, 830, 25.0), Stop("CGL", 858, 860, 56.0), Stop("VM", 945, 950, 159.0), Stop("TPJ", 1100, 1105, 337.0), Stop("DG", 1185, 1187, 430.0), Stop("MDU", 1270, null, 493.0)))
val NIGHT = Train("12637", "Pandian Express", "SF", "1111111", listOf("SL", "3A"), stops = listOf(Stop("MS", null, 1300, 0.0), Stop("TBM", 1328, 1330, 25.0), Stop("VM", 1445, 1450, 159.0), Stop("TPJ", 1590, 1595, 337.0), Stop("MDU", 1770, null, 493.0)))
val WEEKLY = Train("22365", "Weekly Express", "SF", "0000010", listOf("SL"), validFrom = "2026-07-01", validTo = "2027-06-30", stops = listOf(Stop("MAS", null, 600, 0.0), Stop("KPD", 700, 702, 130.0), Stop("SBC", 960, null, 362.0)))
val MAIL = Train("12657", "Bengaluru Mail", "SF", "1111111", listOf("SL"), stops = listOf(Stop("MAS", null, 1370, 0.0), Stop("KPD", 1475, 1477, 130.0), Stop("JTJ", 1560, 1562, 214.0), Stop("SBC", 1710, null, 362.0)))
val TT = Timetable(listOf(DAYTRAIN, NIGHT, WEEKLY, MAIL), STN)
val SR = Source("sr-press", "Southern Railway", Label.OFFICIAL)
val RR = Source("railradar", "RailRadar", Label.THIRD_PARTY)
val NEWS = Source("news", "News", Label.UNCONFIRMED)
fun at(s: String): Instant = instant(s) ?: error(s)
