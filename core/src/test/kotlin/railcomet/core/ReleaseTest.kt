package railcomet.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ReleaseTest {
    private val hash = "ab".repeat(32)
    private fun file(code: String = "10", version: String = "1.0.10", apk: String = "railcomet-1.0.10.apk", size: String = "50000000", sum: String = hash) = """{"code":$code,"version":"$version","apk":"$apk","size":$size,"sha256":"$sum","minSdk":26,"at":"2027-01-04T11:30:00Z","notes":"**New.** See [the page](https://x.y).","later":"unknown"}"""
    @Test fun aProperDescription() { val r = Releases.read(file())!!; assertEquals(10, r.code); assertEquals(48, r.mb); assertEquals("New. See the page.", r.words); assertNotNull(Releases.read(file("90001", "1.0.90001", "railcomet-1.0.90001.apk"))) }
    @Test fun anythingElseIsRefused() {
        for (bad in listOf("", "<html>", "{}", file(apk = "../other.apk"), file(apk = "https://bad.example/railcomet-1.0.10.apk"), file(apk = "railcomet-1.0.11.apk"), file(version = "1.0.10/../../x", apk = "railcomet-1.0.10/../../x.apk"), file(sum = "abc"), file(size = "12"), file(size = "900000000000"), file(code = "0"), file(code = "\"x\""))) assertNull(bad, Releases.read(bad))
    }
    @Test fun onlyWhatIsNewerAndFits() { val r = Releases.read(file())!!; assertTrue(Releases.newer(r, 9, 34)); assertFalse("the same", Releases.newer(r, 10, 34)); assertFalse("never back", Releases.newer(r, 11, 34)); assertFalse("this phone is too old for it", Releases.newer(r.copy(minSdk = 30), 9, 29)) }
    @Test fun tamilWhereThereIsSome() { val r = Releases.read(file())!!; Lang.tamil = true; try { assertEquals("New. See the page.", r.words); assertEquals("புதியது", r.copy(ta = "**புதியது**").words) } finally { Lang.tamil = false } }
    @Test fun listsAndHeadings() { assertEquals("What is new\n\n• One\n• Two", Releases.plain("## What is new\r\n\r\n\r\n- One\r\n* Two\r\n")) }
    @Test fun whenToLookAgain() { val now = Instant.parse("2027-01-04T11:30:00Z"); assertTrue(Releases.due(null, now, 6)); assertFalse(Releases.due(now.minusSeconds(3600), now, 6)); assertTrue(Releases.due(now.minusSeconds(6 * 3600), now, 6)); assertTrue("the clock was set back", Releases.due(now.plusSeconds(9000), now, 6)) }
}
