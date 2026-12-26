package railcomet.core

import org.junit.Assert.*
import org.junit.Test

/** Every PNR and name here is made up. */
class TicketsTest {
    private val r = TicketReader(STN); private val now = at("2026-12-27T10:00:00+05:30")
    @Test fun bookingMessage() { val x = r.read("PNR:4123456789,TRN:12635,DOJ:27-12-26,CC,MS-MDU,Dep:13:20,P1,D4 42,Fare:555,SC:17.7 +PG CHGS", "sms", now)!!; assertEquals("4123456789", x.pnr); assertEquals("12635", x.train); assertEquals("2026-12-27", x.date); assertEquals("MS" to "MDU", x.from to x.to); assertEquals("CC", x.cls); assertEquals("D4" to "42", x.seat!!.coach to x.seat!!.berth); assertEquals("13:20", x.dep); assertTrue(x.complete) }
    @Test fun ticketPdfText() { val x = r.read("Electronic Reservation Slip (ERS)\nBooked From\nChennai Egmore (MS)\nTo\nMadurai Jn (MDU)\nStart Date* 27-Dec-2026 Departure* 13:20 27-Dec-2026 Arrival* 21:10 27-Dec-2026\nPNR 4123456789 Train No./Name 12635/VAIGAI EXPRESS Class CC\n1. SAMPLE 30 M CNF/D4/42/WINDOW\nTotal Fare 580.60", "pdf", now)!!; assertEquals("2026-12-27", x.date); assertEquals("MS" to "MDU", x.from to x.to); assertEquals("D4", x.seat?.coach); assertEquals("12635", x.train); assertEquals("580.60", x.fare); assertEquals("13:20", x.dep) }
    @Test fun waitingList() { val x = r.read("PNR:4123456789,TRN:12637,DOJ:01-01-27,SL,MS-MDU,Dep:21:40,P1,WL 12,Fare:300", "sms", now)!!; assertNull(x.seat); assertEquals("WL 12", x.riders.single().booking) }
    @Test fun unreadableGivesNothing() { assertNull(r.read("Your OTP is 123456", "sms", now)); assertNull(r.read("Call me on 9876543210", "sms", now)) }
    @Test fun missingPartsStayEmpty() { val x = r.read("IRCTC: PNR 4123456789 booked", "text", now)!!; assertFalse(x.complete); assertNull(x.train) }
    @Test fun duplicatesMerge() { val a = r.read("PNR:4123456789,TRN:12635,DOJ:27-12-26,CC,MS-MDU,Dep:13:20,P1,D4 42,Fare:555", "sms", now)!!; val b = r.read("PNR 4123456789 Train No. 12635", "text", now.plusSeconds(60))!!; val m = TicketReader.merge(a, b); assertEquals("MS", m.from); assertEquals("D4", m.seat?.coach); assertEquals(b.importedAt, m.importedAt) }
    @Test fun cancelledTicket() = assertTrue(r.read("Your ticket with PNR 4123456789 has been cancelled. Refund amount Rs 400 will be credited.", "sms", now)!!.cancelled)
    @Test fun berths() { assertEquals("Lower", Berths.spot("SL", "S5", 1)!!.word); assertEquals("Side upper", Berths.spot("3A", "B1", 8)!!.word); assertEquals("Side lower", Berths.spot("2A", "A1", 5)!!.word); assertEquals(2, Berths.spot(null, "S5", 9)!!.bay); assertNull(Berths.spot("SL", "S1", 400)) }
}
