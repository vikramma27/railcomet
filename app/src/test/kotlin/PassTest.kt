package io.github.vikramma27.railcomet

import io.github.vikramma27.railcomet.trip.Pass
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What may be read, and what must be dropped at once. */
class PassTest {
    @Test fun bookingMessagesPass() { assertTrue(Pass.sms("VM-IRCTCi", "PNR:4512345678,TRN:12635,DOJ:27-12-26,SL,MS-MDU,DP:13:50,A KUMAR+0,D4 42,Fare:215")); assertTrue(Pass.sms("AD-IRSMSa-S", "PNR-4512345678 Trn:12635 Chart Prepared")); for (n in listOf("VM-IRCTCi-S", "JD-IRCTCI-T", "irsmsa", "IRCTCi", "139", "AX-IRSMSA-G")) assertTrue(n, Pass.sms(n, "PNR 451-2345678 is confirmed")) }
    @Test fun lookalikesAreNotTheRailway() { for (n in listOf("VM-IRCTCi-P", "VM-IRCTCX1", "IRCTC-REFUND", "AX-MYIRCTC", "+919876543210", "1390", "", null)) assertFalse("$n", Pass.sms(n, "PNR 451-2345678 is confirmed")); assertFalse(Pass.sms("VM-IRCTCi", "PNR 4512345678 cancelled. Claim your refund at http://irctc-refund.example.com")); assertTrue(Pass.sms("VM-IRSMSa-S", "PNR-4512345678 Chart Prepared refund https://enquiry.indianrail.gov.in/mntes/C?u=abc")) }
    @Test fun passedOnByAFriend() { val s = "PNR:4512345678,TRN:12635,DOJ:27-12-26,2S,MS-MDU,DP:13:20,A KUMAR,D4 42,Fare:215"; assertTrue(Pass.friend("+919876543210", s)); assertTrue(Pass.friend("VM-AGENTS-S", s)); assertFalse("the railway's own message takes the other way", Pass.friend("VM-IRCTCi-S", s)); assertFalse(Pass.friend("VM-AGENTS-P", s)); assertFalse(Pass.friend("+919876543210", "Call me on 9876543210")); assertFalse(Pass.friend("+919876543210", "$s OTP 123456")); assertFalse(Pass.friend("+919876543210", "$s claim refund at irctc-refund.xyz")) }
    @Test fun everythingElseStays() { assertFalse(Pass.sms("VM-IRCTCi", "123456 is the OTP for your IRCTC booking. PNR 4512345678")); assertFalse(Pass.sms("VM-IRCTCi", "Your password was changed. PNR 4512345678")); assertFalse(Pass.sms("AX-HDFCBK", "Rs 215 debited, call 9876543210")); assertFalse(Pass.sms("+919876543210", "Call me on 9876543210")); assertFalse(Pass.sms(null, "")) }
    @Test fun onlyTheRailwaysPosts() { val p = "Train No.12635 Chennai Egmore - Madurai Vaigai Express is fully cancelled on 28.12.2026"; assertTrue(Pass.post("com.twitter.android", "GM, Southern Railway @GMSRailway", p)); assertFalse(Pass.post("com.whatsapp", "Southern Railway group", p)); assertFalse(Pass.post("com.twitter.android", "A friend", p)); assertFalse(Pass.post("com.twitter.android", null, p)); assertFalse(Pass.post("com.twitter.android", "Southern Railway", "Southern Railway liked your post about trains")) }
}
