package railcomet.core

import org.junit.Assert.*
import org.junit.Test

/** The sample from Loko's own documentation, and everything that may be wrong with an answer. */
class LokoTest {
    private val sample = """{"pnr":"1234567890","train_number":"12841","train_name":"COROMANDAL EXP","doj":"25-12-2026","quota":"GN","class":"3A","chart_prepared":true,"boarding_station":{"code":"HWH","name":"Howrah Jn","departure_time":"15:10","platform":"21"},"destination_station":{"code":"VSKP","name":"Visakhapatnam"},"passenger_count":1,"passengers":[{"number":1,"booking_status":"GNWL 12","current_status":"CNF","coach":"B2","berth":"23","berth_type":"Side Lower"}]}"""
    private fun read(s: String) = Loko.read(s, "1234567890")

    @Test fun itsOwnExample() {
        assertEquals(Pnr("12841", "COROMANDAL EXP", "2026-12-25", "HWH", "VSKP", "3A", true, listOf(PnrRider("GNWL 12", "CNF", "B2", "23", "SIDE LOWER"))), read(sample))
        val k = Ticket("t", "1234567890", importedAt = "2026-12-24T10:00:00Z").checked(read(sample)!!, "2026-12-25T10:00:00Z", Loko.NAME); assertEquals("B2" to 23, k.seat!!.coach to k.seat!!.no); assertEquals(Stand.SURE, k.seat!!.stand); assertEquals("Loko", k.checkedBy); assertTrue(k.complete)
    }
    @Test fun aPlaceNotYetGivenIsNoSeat() {
        for (none in listOf("\"coach\":\"\",\"berth\":\"0\"", "\"coach\":null,\"berth\":null", "\"coach\":\"-\",\"berth\":\"-\"", "\"coach\":\"B2\",\"berth\":0")) { val p = read(sample.replace("\"CNF\"", "\"WL 4\"").replace("\"coach\":\"B2\",\"berth\":\"23\"", none))!!.passengers.single(); assertEquals("WL 4", p.current); assertNull(none, p.berth); assertNull(none, p.spot) }
        assertEquals("a number is as good as a word", "23", read(sample.replace("\"23\"", "23"))!!.passengers.single().berth); assertNull("unknown stays unknown", read(sample.replace("\"chart_prepared\":true,", ""))!!.chart)
    }
    /** Before the chart a service may say only "CNF", or put the place into the words of the status. */
    @Test fun confirmedBeforeTheChart() {
        fun ask(then: String, now: String, more: String) = read(sample.replace("\"GNWL 12\"", "\"$then\"").replace("\"CNF\"", "\"$now\"").replace("\"coach\":\"B2\",\"berth\":\"23\",\"berth_type\":\"Side Lower\"", more).replace("\"chart_prepared\":true", "\"chart_prepared\":false"))!!
        fun seat(p: Pnr) = Ticket("t", "1234567890", importedAt = "2026-12-24T10:00:00Z").checked(p, "2026-12-24T10:00:00Z", Loko.NAME).seat
        val none = "\"coach\":\"\",\"berth\":\"\",\"berth_type\":\"\""
        for (p in listOf(ask("CNF/B2/23/SIDE LOWER", "CNF", none), ask("CNF/B2/23/SL", "CNF/B2/23/SL", none), ask("CNF", "CNF (B2/23)", none), ask("CNF", "CNF - B2 - 23 - SL", none), ask("CNF", "CNF", "\"coach\":\"B2\",\"berth\":\"23 SL\""), ask("CNF/B2/23/SL", "CNF", "\"coach\":\"B2\",\"berth\":\"\""))) { assertFalse("$p", p.seatless); assertEquals("$p", "B2" to 23, seat(p)!!.let { it.coach to it.no }) }
        val bare = ask("CNF", "CNF", none); assertTrue("then another service is asked", bare.seatless); assertNull(seat(bare)); assertFalse("in first class nobody knows yet", bare.copy(cls = "1A").seatless); assertFalse(ask("WL 4", "WL 2", none).seatless)
        assertNull("a waiting place never brings an old seat back", seat(ask("CNF/B2/23/SL", "WL 2", none)))
    }
    @Test fun nothingOddIsShown() {
        val odd = listOf("", "Have a nice day!\nBlocked? See this: https://loko.devh.in/docs#access", "[]", "null", "{}", """{"error":"Invalid PNR"}""", """{"success":false,"message":"FLUSHED PNR"}""", sample.dropLast(9),
            sample.replace("\"pnr\":\"1234567890\"", "\"pnr\":\"1234567891\""), sample.replace("12841", "841"), sample.replace("25-12-2026", "31-02-2027"), sample.replace("25-12-2026", "2026-12-25"), sample.replace("\"code\":\"HWH\"", "\"code\":\"\""), sample.replace("\"destination_station\"", "\"to\""),
            sample.replace("\"passenger_count\":1", "\"passenger_count\":2"), sample.replace(Regex("\"passengers\":\\[.*\\]"), "\"passengers\":[]"), sample.replace("\"booking_status\":\"GNWL 12\",\"current_status\":\"CNF\"", "\"x\":1"))
        for (s in odd) assertNull(s.take(80), read(s))
    }
}
