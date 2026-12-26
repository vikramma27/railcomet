package io.github.vikramma27.railcomet.addon

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassTest {
    @Test fun bookingMessagesPass() { assertTrue(Pass.sms("VM-IRCTCi", "PNR:4512345678,TRN:12635,DOJ:27-12-26,SL,MS-MDU,DP:13:50,A KUMAR+0,D4 42,Fare:215")); assertTrue(Pass.sms("AD-IRCTCS-S", "Train 12635 Chart prepared, 4512345678, D4/42")) }
    @Test fun everythingElseStays() { assertFalse(Pass.sms("VM-IRCTCi", "123456 is the OTP for your IRCTC booking. PNR 4512345678")); assertFalse(Pass.sms("AX-HDFCBK", "Rs 215 debited, call 9876543210")); assertFalse(Pass.sms("+919876543210", "Call me on 9876543210")) }
    @Test fun onlyTheRailwaysPosts() { val p = "Train No.12635 Chennai Egmore - Madurai Vaigai Express is fully cancelled on 28.12.2026"; assertTrue(Pass.post("com.twitter.android", "GM, Southern Railway @GMSRailway", p)); assertFalse(Pass.post("com.whatsapp", "Southern Railway group", p)); assertFalse(Pass.post("com.twitter.android", "A friend", p)); assertFalse(Pass.post("com.twitter.android", "Southern Railway", "Southern Railway liked your post about trains")) }
}
