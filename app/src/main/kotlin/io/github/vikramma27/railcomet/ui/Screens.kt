package io.github.vikramma27.railcomet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate

@Composable fun Head(ui: Ui, pg: Page) = when (pg.p) {
    P.HOME -> HomeHead(ui); P.ROUTE -> RouteHead(ui, pg); P.TRAIN -> TrainHead(ui, pg); P.PLATFORM -> PlatformHead(ui, pg); P.TICKETS -> TicketsHead(ui); P.TICKET -> TicketHead(ui, pg); P.ALARM -> AlarmHead(ui, pg); P.SEARCH -> SearchHead(ui)
    P.LOCAL -> NavHead(t("Chennai local", "சென்னை உள்ளூர்"), if (pg.a == "metro") t("Metro lines and stations", "மெட்ரோ பாதைகள், நிலையங்கள்") else t("Suburban lines out of the city", "புறநகர் ரயில் பாதைகள்"))
    P.ALERTS -> BigHead(t("Alerts", "அறிவிப்புகள்"), t("Each light marks where it happened", "ஒவ்வொரு ஒளியும் நிகழ்ந்த இடத்தைக் காட்டும்")); P.ALERT -> AlertHead(ui, pg); P.MORE -> BigHead(t("More", "மேலும்"), t("Unofficial. Not part of Indian Railways.", "அதிகாரப்பூர்வமற்றது. இந்திய ரயில்வேயின் பகுதி அல்ல."))
    P.SEATS -> NavHead(t("Seats and fares", "இடங்கள், கட்டணம்"), Repo.tt.train(pg.a)?.let { "${it.name}, ${it.no}" }); P.NEARBY -> NavHead(t("Stations near you", "அருகிலுள்ள நிலையங்கள்")); P.SPEED -> SpeedHead(); P.WATCHES -> NavHead(t("What you watch", "நீங்கள் கவனிப்பவை")); P.WATCH -> NavHead(t("Alert me about", "எதைப் பற்றி அறிவிக்க"))
    P.PAIR -> NavHead(t("Your server", "உங்கள் சர்வர்")); P.CHECKS -> NavHead(t("Will alerts reach me?", "அறிவிப்புகள் வருமா?")); P.HELP -> NavHead(t("Help and emergency", "உதவி, அவசரம்")); P.PAPERS -> NavHead(t("Documents", "ஆவணங்கள்")); P.BACKUP -> NavHead(t("Backup file", "காப்புக் கோப்பு")); P.SETTINGS -> NavHead(t("Settings", "அமைப்புகள்")); P.SOURCES -> NavHead(t("Where the facts come from", "தகவல்களின் மூலங்கள்")); P.ABOUT -> NavHead(t("About Railcomet", "Railcomet பற்றி")); P.EDIT -> NavHead(t("Ticket details", "டிக்கெட் விவரங்கள்")); P.HISTORY -> NavHead(t("Older alerts", "பழைய அறிவிப்புகள்"))
}
@Composable fun Body(ui: Ui, pg: Page, focus: (String?) -> Unit) = when (pg.p) {
    P.HOME -> HomeBody(ui); P.ROUTE -> RouteBody(ui, pg); P.TRAIN -> TrainBody(ui, pg, focus); P.PLATFORM -> PlatformBody(ui, pg); P.TICKETS -> TicketsBody(ui); P.TICKET -> TicketBody(ui, pg); P.ALARM -> AlarmBody(ui, pg); P.LOCAL -> LocalBody(ui, pg); P.ALERTS -> AlertsBody(ui); P.ALERT -> AlertBody(ui, pg); P.SEARCH -> SearchBody(ui); P.MORE -> MoreBody(ui)
    P.SEATS -> SeatsBody(ui, pg); P.NEARBY -> NearbyBody(ui); P.SPEED -> SpeedBody(ui); P.WATCHES -> WatchesBody(ui); P.WATCH -> WatchBody(ui, pg); P.PAIR -> PairBody(ui); P.CHECKS -> ChecksBody(ui); P.HELP -> HelpBody(ui); P.PAPERS -> PapersBody(ui); P.BACKUP -> BackupBody(ui); P.SETTINGS -> SettingsBody(ui); P.SOURCES -> SourcesBody(ui); P.ABOUT -> AboutBody(ui); P.EDIT -> EditBody(ui, pg); P.HISTORY -> HistoryBody(ui)
}
@Composable fun Lazy(state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) = LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 118.dp + WindowInsets.ime.asPaddingValues().calculateBottomPadding()), content = content)

// ---- Words used on many screens
fun place(c: String?) = Repo.stations.name(c)
/** "Chennai" is what people say for Egmore and Central when the other end is far away. */
fun town(c: String?) = when (c) { "MS", "MAS" -> t("Chennai", "சென்னை"); else -> place(c).replace(Regex(" (Junction|Jn)$"), "").replace(Regex(" சந்திப்பு$"), "") }
fun trip(a: String?, b: String?) = t("${town(a)} to ${town(b)}", "${town(a)} முதல் ${town(b)}")
fun short(n: String) = n.replace(Regex("(?i)\\s*\\b(sf|superfast|express|exp|mail)\\b.*$"), "").trim().ifEmpty { n }.let { if (it.length > 22) n.take(22).trim() else it }
fun whenDay(d: LocalDate, now: Instant): String { val k = java.time.temporal.ChronoUnit.DAYS.between(now.ist().toLocalDate(), d); return when (k) { 0L -> t("today", "இன்று"); 1L -> t("tomorrow", "நாளை"); -1L -> t("yesterday", "நேற்று"); else -> day(d, d.year != now.ist().year) } }
fun lasts(min: Int) = if (min >= 60) t("${min / 60} h ${min % 60} min", "${min / 60} மணி ${min % 60} நிமிடம்") else t("$min min", "$min நிமிடம்")
fun clsName(c: String) = when (c) { "1A" -> t("First AC", "முதல் AC"); "2A" -> t("AC 2 tier", "AC 2 அடுக்கு"); "3A" -> t("AC 3 tier", "AC 3 அடுக்கு"); "3E" -> t("AC 3 economy", "AC 3 எகானமி"); "SL" -> t("Sleeper", "ஸ்லீப்பர்"); "CC" -> t("AC chair", "AC நாற்காலி"); "EC" -> t("Executive chair", "எக்சிகியூட்டிவ்"); "2S" -> t("Second sitting", "இரண்டாம் வகுப்பு"); else -> c }
fun kept(k: Kept<*>, now: Instant) = if (k.time == Instant.EPOCH) k.source.name + ". " + t("Saved on this phone", "இந்த மொபைலில் சேமிக்கப்பட்டது") else Age.source(k.source, k.time, now)
fun says(s: Status, now: Instant): String = s.said?.let { Age.source(it.source, instant(it.data.reportedAt)?.takeIf { r -> r.isBefore(it.time) } ?: it.time, now) } ?: (Repo.source(s.train).let { if (s.train.src == "leg") t("From the timetable", "அட்டவணையிலிருந்து") else t("From the timetable, ", "அட்டவணையிலிருந்து, ") + it.name } + ". " + t("No live report yet.", "நேரலைத் தகவல் இல்லை."))
fun spot(s: Status): String { val a = s.train.stops.firstOrNull(); return when (s.phase) {
    Phase.OFF -> t("This run is cancelled", "இந்தப் பயணம் ரத்து"); Phase.WAIT -> t("Leaves ${place(a?.c)} at ${a?.at?.let { hm(it + (s.delay ?: 0)) } ?: "?"}", "${place(a?.c)} புறப்பாடு ${a?.at?.let { hm(it + (s.delay ?: 0)) } ?: "?"}")
    Phase.DONE -> t("Journey ends at ${place(s.train.stops.lastOrNull()?.c)}", "பயண முடிவு: ${place(s.train.stops.lastOrNull()?.c)}")
    Phase.ON -> { val n = s.next?.let { c -> t(", next ${place(c)}", ", அடுத்து ${place(c)}") + (s.expected(c)?.let { " " + hm(it) } ?: "") } ?: ""; if (s.real) (s.last?.let { t("Past ${place(it)}", "${place(it)} கடந்தது") } ?: t("On its way", "வழியில்")) + n else t("Should be past ${place(s.last)}", "${place(s.last)} கடந்திருக்க வேண்டும்") + (s.next?.let { t(", next ${place(it)}", ", அடுத்து ${place(it)}") } ?: "") } } }

@Composable fun Wait(what: String = t("Asking your server", "உங்கள் சர்வரைக் கேட்கிறது")) = Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.SYNC, c = LocalPal.current.act); Txt(what, w = 600) }
/** Why something is missing, and what to do about it. */
@Composable fun Why(n: No, again: (() -> Unit)? = null) { val pair = n.kind == "unpaired" || n.kind == "key"; Note(n.say, if (n.kind == "not_found") Tone.NONE else Tone.LATE, when (n.kind) { "offline" -> t("You're offline", "இணைப்பு இல்லை"); "quota" -> t("Today's free checks are used up", "இன்றைய இலவசச் சோதனைகள் முடிந்தன"); "unpaired" -> t("Not connected yet", "இன்னும் இணைக்கப்படவில்லை"); "not_found" -> t("Nothing found", "எதுவும் கிடைக்கவில்லை"); "bad_data" -> t("The answer was unclear", "பதில் தெளிவாக இல்லை"); else -> t("No answer right now", "தற்போது பதில் இல்லை") }); if (pair) Btn(t("Connect your server", "சர்வரை இணைக்க"), icon = Ic.LINK) { go(P.PAIR) } else if (again != null) Btn(t("Try again", "மீண்டும் முயல்க"), alt = true, icon = Ic.SYNC, onClick = again) }

@Composable fun TrainCard(ui: Ui, x: Train, s: Status, from: String? = null, to: String? = null, extra: String? = null) {
    val a = from?.let { x.stop(it) } ?: x.stops.firstOrNull(); val b = to?.let { x.stop(it) } ?: x.stops.lastOrNull(); val d = s.delay ?: 0
    Card(onClick = { go(P.TRAIN, x.no, s.start.toString()) }) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Txt(x.name, Modifier.weight(1f), 20f, 700, lh = 1.12f); Tag(s.tone, s.word) }
        if (a?.at != null && b?.arr != null) Prog(hm(a.at!!), hm(b.arr!! + if (s.phase == Phase.ON) d else 0), s.share, s.tone, s.phase == Phase.ON, !s.real); Dim(listOfNotNull(x.no, if (s.phase == Phase.WAIT && a?.at != null) t("leaves ${whenDay(s.start.plusDays((a.at!! / 1440).toLong()), ui.now)}", "${whenDay(s.start.plusDays((a.at!! / 1440).toLong()), ui.now)} புறப்படும்") else spot(s), extra).joinToString(". ")) }
}
/** Asks again every few minutes while the train is on the screen and moving, within the free allowance. */
@Composable fun Follow(no: String?, start: LocalDate?) { val on by Repo.online.collectAsState(); LaunchedEffect(no, start, on) { if (no == null || start == null) return@LaunchedEffect; Repo.schedule(no); repeat(20) { val x = Repo.tt.train(no) ?: return@LaunchedEffect; val s = Repo.statusOf(x, start); val soon = s.time(x.stops.first())?.let { it.epochSecond - Repo.now().epochSecond < 3 * 3600 } ?: false; if (on && (s.phase == Phase.ON || (s.phase == Phase.WAIT && soon) || (s.phase == Phase.DONE && s.said?.data?.state != "arrived" && !start.isBefore(Repo.now().ist().toLocalDate().minusDays(1))))) Repo.live(no, start); delay(170_000) } } }

// ---- Home
@Composable private fun HomeHead(ui: Ui) {
    val on by Repo.online.collectAsState(); val lives by Repo.lives.collectAsState(); val al by Repo.alerts.collectAsState(); val tab by Repo.table.collectAsState(); val w by Repo.watches.collectAsState(); val tk by Repo.tickets.collectAsState(); val tr by Repo.trips.collectAsState(); val mem by Repo.memory.collectAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(25.dp)).background(Glass).border(1.dp, GlassLine, RoundedCornerShape(25.dp)).clickable(role = Role.Button) { go(P.SEARCH) }.padding(16.dp, 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Ic.FIND, c = Color(0xffe4edf9)); Txt(t("Search train, station or PNR", "ரயில், நிலையம் அல்லது PNR தேடு"), c = Color(0xffe4edf9), max = 2) }
    val (h, p) = remember(ui.now, on, lives, al, tab, w, tk, tr, Seen.legs.size, Lang.tamil) { headline(ui.now, on, mem.contact) }; BigHead(h, p)
}
fun headline(now: Instant, on: Boolean, contact: String?): Pair<String, String?> {
    if (!on) return t("You're offline", "இணைப்பு இல்லை") to (instant(contact)?.let { t("Showing what was saved at ${hm(it)}", "${hm(it)} மணிக்குச் சேமித்தவை காட்டப்படுகின்றன") } ?: t("Showing what is saved on this phone", "மொபைலில் சேமித்தவை காட்டப்படுகின்றன"))
    val m = Repo.mine(now); val x = m?.let { Repo.tt.train(it.train, it.start) }
    if (m != null && x != null) { val s = Repo.statusOf(x, m.start, now); val n = short(x.name); val end = m.to ?: x.stops.last().c; val eta = s.expected(end); val a = x.stop(m.from ?: "") ?: x.stops.first(); val dep = a.at?.let { hm(it) }; val on1 = m.start.plusDays((a.dayOffset).toLong())
        return when (s.phase) { Phase.OFF -> t("Your $n is cancelled", "உங்கள் $n ரத்து") to t("${whenDay(m.start, now).replaceFirstChar { it.uppercase() }}'s train will not run", "${whenDay(m.start, now)} ஓடாது")
            Phase.WAIT -> t("Your $n leaves ${whenDay(on1, now)} at $dep", "உங்கள் $n ${whenDay(on1, now)} $dep புறப்படும்") to (if (s.delay != null) s.word else t("From ${place(a.c)}. ${if (s.said != null) s.word else "No live report yet"}", "${place(a.c)} நிலையத்திலிருந்து"))
            Phase.DONE -> t("Your $n: ${s.word.lowercase()}", "உங்கள் $n: ${s.word}") to place(end)
            Phase.ON -> if (!s.real) t("No word from your $n yet", "உங்கள் $n பற்றித் தகவல் இல்லை") to t("The map shows where the timetable puts it", "வரைபடம் அட்டவணைப்படி காட்டுகிறது") else if (s.fresh == Fresh.OLD) t("No word from your $n", "உங்கள் $n பற்றித் தகவல் இல்லை") to t("Last report ${Age.text(s.said?.time, now)}. It may not be on time.", "கடைசித் தகவல் ${Age.text(s.said?.time, now)}. சரியான நேரத்தில் இல்லாமல் இருக்கலாம்.") else (if (s.delay == null) t("Your $n is on its way", "உங்கள் $n வழியில் உள்ளது") else if (s.delay!! >= 5) t("Your $n is ${s.delay} min late", "உங்கள் $n ${s.delay} நிமிடம் தாமதம்") else t("Your $n is on time", "உங்கள் $n சரியான நேரத்தில்")) to eta?.let { t("Reaches ${place(end)} ${hm(it)}", "${place(end)} சேரும் நேரம் ${hm(it)}") } } }
    val r = Repo.watches.value.firstOrNull { it.type == WatchType.ROUTE && !it.muted } ?: return t("Where to next?", "அடுத்து எங்கே?") to t("Search for a train or add a ticket", "ரயிலைத் தேடு அல்லது டிக்கெட் சேர்"); val l = Seen.rides(r.from!!, r.to!!, now.ist().toLocalDate())
    return trip(r.from, r.to) to if (l.isEmpty()) t("Your watched route", "நீங்கள் கவனிக்கும் பாதை") else { val n = l.map { Repo.statusOf(it.train, it.start, now) }; t("${l.size} trains today, ${n.count { it.phase == Phase.ON }} on the way", "இன்று ${l.size} ரயில்கள், ${n.count { it.phase == Phase.ON }} வழியில்") }
}
@Composable private fun HomeBody(ui: Ui) {
    val watches by Repo.watches.collectAsState(); val al by Repo.alerts.collectAsState(); val lives by Repo.lives.collectAsState(); val tab by Repo.table.collectAsState(); val tk by Repo.tickets.collectAsState(); val tr by Repo.trips.collectAsState(); val rec by Repo.recents.collectAsState(); val on by Repo.online.collectAsState(); val set by Repo.settings.collectAsState(); val now = ui.now; val today = now.ist().toLocalDate(); val mem by Repo.memory.collectAsState()
    LaunchedEffect(watches, today, on, set.server) { for (w in watches) if (w.type == WatchType.ROUTE && w.from != null && w.to != null) { Seen.ride(w.from!!, w.to!!, today); if (now.ist().hour < 10) Seen.ride(w.from!!, w.to!!, today.minusDays(1)) } }
    val m = remember(now, lives, tab, tk, tr, watches) { Repo.mine(now) }; Follow(m?.train, m?.start); val probs = remember(now, set, mem) { Notify.problems(ui.act) }
    Sheet {
        probs.firstOrNull { it.grave }?.let { p -> Note(p.say + if (probs.size > 1) " " + t("${probs.size - 1} more to check.", "மேலும் ${probs.size - 1} கவனிக்க வேண்டும்.") else "", Tone.LATE, p.title) { go(if (p.fix == Notify.Fix.PAIR) P.PAIR else P.CHECKS) } }
        for (a in al.filter { !it.read && it.kind.urgent && live(it, now) }.take(2)) AlertCard(ui, a)
        val x = m?.let { Repo.tt.train(it.train, it.start) }
        if (m != null && x != null) { val s = Repo.statusOf(x, m.start, now); val a = m.from?.let { x.stop(it) } ?: x.stops.first(); val b = m.to?.let { x.stop(it) } ?: x.stops.last()
            Card { Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { go(P.TRAIN, x.no, m.start.toString()) }) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Txt(x.name, Modifier.weight(1f), 20f, 700, lh = 1.12f); Tag(s.tone, s.word) }; if (a.at != null && b.arr != null) Prog(hm(a.at!!), hm(b.arr!! + if (s.phase == Phase.ON) s.delay ?: 0 else 0), s.share, s.tone, s.phase == Phase.ON, !s.real); Dim("${trip(a.c, b.c)}. ${spot(s)}"); Dim(says(s, now), size = 14f) }
                Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { val k = Modifier.weight(1f).fillMaxHeight(); Act(Ic.PIN, t("Live position", "நேரலை இடம்"), k) { go(P.TRAIN, x.no, m.start.toString()) }; Act(Ic.COACH, t("My coach", "என் பெட்டி"), k) { go(P.PLATFORM, a.c, x.no) }; Act(Ic.SEAT, t("My seat", "என் இருக்கை"), k) { if (m.ticket != null) go(P.TICKET, m.ticket.id) else go(P.TICKETS) }; Act(Ic.ALARM, t("Wake me", "எழுப்பு"), k) { go(P.ALARM, x.no, m.start.toString(), b.c) } } } }
        else Card { Txt(t("No trip saved yet", "பயணம் எதுவும் சேமிக்கப்படவில்லை"), size = 20f, w = 700); Dim(t("Share a booking message or ticket PDF to Railcomet, or find your train.", "முன்பதிவுச் செய்தி அல்லது டிக்கெட் PDF-ஐ Railcomet-க்குப் பகிரவும், அல்லது ரயிலைத் தேடவும்."), Modifier.padding(top = 4.dp)); Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { val k = Modifier.weight(1f).fillMaxHeight(); Act(Ic.FIND, t("Find a train", "ரயிலைத் தேடு"), k) { go(P.SEARCH) }; Act(Ic.TICKET, t("Add a ticket", "டிக்கெட் சேர்"), k) { go(P.TICKETS) }; Act(Ic.PIN, t("Stations near me", "அருகில் உள்ளவை"), k) { go(P.NEARBY) } } }
        Sec(t("Watching", "கவனிப்பவை"), action = t("Change", "மாற்று"), onAction = { go(P.WATCHES) })
        for (w in watches.sortedByDescending { it.pinned }) when (w.type) {
            WatchType.ROUTE -> { val l = Seen.rides(w.from!!, w.to!!, today).map { Repo.statusOf(it.train, it.start, now) }; Line(if (w.muted) Ic.MUTE else Ic.SWAP, trip(w.from, w.to), if (l.isEmpty()) t("See the trains", "ரயில்களைப் பார்") else t("${l.size} trains today, ${l.count { it.phase == Phase.ON }} on the way", "இன்று ${l.size} ரயில்கள், ${l.count { it.phase == Phase.ON }} வழியில்"), onClick = { go(P.ROUTE, w.from, w.to) }) }
            WatchType.TRAIN -> { val y = Repo.tt.train(w.train); val s = y?.let { Repo.statusOf(it, null, now) }; Line(if (w.muted) Ic.MUTE else Ic.BELL, y?.name ?: t("Train ${w.train}", "ரயில் ${w.train}"), listOfNotNull(w.train, s?.let { it.word + if (it.phase == Phase.WAIT) ", " + whenDay(it.start, now) else "" }).joinToString(", "), onClick = { go(P.TRAIN, w.train) }) }
            WatchType.STATION -> Line(if (w.muted) Ic.MUTE else Ic.BOARD, place(w.station), t("Every train at this station", "இந்த நிலையத்தின் எல்லா ரயில்களும்"), onClick = { go(P.PLATFORM, w.station) })
            WatchType.SPECIALS -> Line(if (w.muted) Ic.MUTE else Ic.STAR, t("New special trains", "புதிய சிறப்பு ரயில்கள்"), t("From notices and the news", "அறிவிப்புகள் மற்றும் செய்திகளிலிருந்து"), onClick = { go(P.ALERTS) }) }
        Line(Ic.CITY, t("Chennai local", "சென்னை உள்ளூர்"), t("Suburban and metro", "புறநகர் மற்றும் மெட்ரோ"), onClick = { go(P.LOCAL) })
        if (rec.isNotEmpty()) { Sec(t("Recent", "சமீபத்தியவை")); rec.take(4).forEachIndexed { i, r -> RecentLine(r, i == minOf(3, rec.size - 1)) } }
    }
}
@Composable fun RecentLine(r: Recent, last: Boolean) = Line(if (r.kind == "train") Ic.COACH else if (r.kind == "route") Ic.SWAP else Ic.BOARD, r.title, r.sub, last = last, onClick = { when (r.kind) { "train" -> go(P.TRAIN, r.id); "route" -> r.id.split('|').let { go(P.ROUTE, it[0], it[1]) }; else -> go(P.PLATFORM, r.id) } })

// ---- One route
@Composable private fun RouteHead(ui: Ui, pg: Page) { val (a, b) = Nav.route; val w by Repo.watches.collectAsState(); val on = w.firstOrNull { it.type == WatchType.ROUTE && it.from == a && it.to == b }
    NavHead(trip(a, b), null, { IconBtn(if (on != null) Ic.EYE else Ic.BELL, if (on != null) t("You watch this route. Change it", "இந்தப் பாதையைக் கவனிக்கிறீர்கள். மாற்ற") else t("Alert me about this route", "இந்தப் பாதை பற்றி அறிவி")) { ui.watchDraft = on ?: Watch("r-$a-$b", WatchType.ROUTE, from = a, to = b, delayMin = Repo.settings.value.delayMin); go(P.WATCH, ui.watchDraft!!.id) } }, { IconBtn(Ic.SWAP, t("Swap direction", "திசையை மாற்று")) { go(P.ROUTE, b, a, pg.c) } }) }
@Composable private fun RouteBody(ui: Ui, pg: Page) {
    val (a, b) = Nav.route; val now = ui.now; val today = now.ist().toLocalDate(); val d = pg.c?.let { LocalDate.parse(it) } ?: today; val k = Seen.key(a, b, d); val r = Seen.legs[k]; var cls by remember { mutableStateOf<String?>(null) }; var part by remember { mutableStateOf<Int?>(null) }; var n by remember { mutableIntStateOf(0) }; val on by Repo.online.collectAsState(); val lives by Repo.lives.collectAsState(); val al by Repo.alerts.collectAsState(); val tab by Repo.table.collectAsState()
    LaunchedEffect(k, n, on) { Seen.ride(a, b, d); if (d == today && now.ist().hour < 10) Seen.ride(a, b, d.minusDays(1)); Repo.recent(Recent("route", "$a|$b", trip(a, b), t("Trains between stations", "நிலையங்களுக்கு இடையே"))) }
    val all = remember(r, d, lives, al, tab, now) { Seen.rides(a, b, d).map { it to Repo.statusOf(it.train, it.start, now) } }; val classes = all.flatMap { it.first.leg.classes ?: it.first.train.classes }.distinct()
    val list = all.filter { (x, _) -> val c = x.leg.classes ?: x.train.classes; (cls == null || c.isEmpty() || cls in c) && (part == null || (x.leg.dep ?: 0) % 1440 / 360 == part) }
    Lazy {
        item { val days = (0L..6L).map { today.plusDays(it) }.let { if (d in it) it else it + d }; Chips(days.map { it to if (it == today) t("Today", "இன்று") else if (it == today.plusDays(1)) t("Tomorrow", "நாளை") else day(it) } + (LocalDate.MIN to t("Other date", "வேறு தேதி")), d, label = t("Date", "தேதி")) { if (it == LocalDate.MIN) ui.pickDate(d) { x -> go(P.ROUTE, a, b, x.toString()) } else go(P.ROUTE, a, b, if (it == today) null else it.toString()) }
            Chips(listOf<Pair<Int?, String>>(null to t("Any time", "எந்நேரமும்"), 0 to "00-06", 1 to "06-12", 2 to "12-18", 3 to "18-24"), part, label = t("Time of leaving", "புறப்படும் நேரம்")) { part = it }; if (classes.size > 1) Chips(listOf<Pair<String?, String>>(null to t("Any class", "எந்த வகுப்பும்")) + classes.map { it to clsName(it) }, cls, label = t("Class", "வகுப்பு")) { cls = it } }
        if (r == null) item { Wait() }; if (r is No) item { Why(r) { n++ } }
        if (r is Ok && list.isEmpty()) item { Txt(t("No trains match", "பொருந்தும் ரயில்கள் இல்லை"), Modifier.padding(top = 14.dp), 20f, 700); Dim(if (all.isEmpty()) t("No direct train is listed for this day.", "இந்த நாளில் நேரடி ரயில் எதுவும் இல்லை.") else t("Clear the time or class filter to see all ${all.size}.", "அனைத்து ${all.size} ரயில்களையும் காண வடிகட்டியை நீக்கவும்.")) }
        fun group(h: String, l: List<Pair<Repo.Ride, Status>>) { if (l.isNotEmpty()) { item(h) { Sec(h) }; items(l, { it.first.leg.no + it.first.start }) { (x, s) -> RideCard(ui, x, s) } } }
        if (d == today) { group(t("On the way", "வழியில்"), list.filter { it.second.phase == Phase.ON }); group(t("Later today", "இன்று பின்னர்"), list.filter { it.second.phase == Phase.WAIT }); group(t("Not running", "ஓடாதவை"), list.filter { it.second.phase == Phase.OFF }); group(t("Arrived", "வந்தவை"), list.filter { it.second.phase == Phase.DONE }) } else group(t("${list.size} trains on ${day(d, true)}", "${day(d, true)}: ${list.size} ரயில்கள்"), list)
        if (r is Ok) item { Dim(t("Times: ", "நேரங்கள்: ") + kept(r.kept, now) + " " + t("A train without a live report is shown from the timetable only.", "நேரலைத் தகவல் இல்லாத ரயில் அட்டவணைப்படி காட்டப்படுகிறது."), Modifier.padding(top = 8.dp)) }
    }
}
@Composable private fun RideCard(ui: Ui, r: Repo.Ride, s: Status) = Card(onClick = { go(P.TRAIN, r.leg.no, r.start.toString()) }) { val g = r.leg; Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Txt(g.name.ifBlank { r.train.name }, Modifier.weight(1f), 20f, 700, lh = 1.12f); Tag(s.tone, s.word) }
    if (g.dep != null && g.arr != null) Prog(hm(g.dep!!), hm(g.arr!! + if (s.phase == Phase.ON) s.delay ?: 0 else 0), s.share, s.tone, s.phase == Phase.ON, !s.real); Dim(listOfNotNull(g.no, if (g.dep != null && g.arr != null) lasts(g.arr!! - g.dep!!) else null, g.days?.takeIf { it != "1111111" }?.let { Timetable.daysText(it) }, (g.classes ?: r.train.classes).takeIf { it.isNotEmpty() }?.joinToString(" ")).joinToString(". ")); if (s.phase == Phase.ON) Dim(spot(s)) }

// ---- Search
object Find { var q by mutableStateOf("") }
@Composable private fun SearchHead(ui: Ui) { val f = remember { FocusRequester() }; LaunchedEffect(Unit) { delay(350); runCatching { f.requestFocus() } }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { IconBtn(Ic.BACK, t("Back", "பின்செல்")) { Nav.back() }; val hint = t("Train, station or PNR", "ரயில், நிலையம் அல்லது PNR")
        BasicTextField(Find.q, { Find.q = it.take(60) }, Modifier.weight(1f).heightIn(min = 50.dp).clip(RoundedCornerShape(25.dp)).background(Color(0xe60c1a30)).border(1.dp, Color(0x5cffffff), RoundedCornerShape(25.dp)).padding(18.dp, 13.dp).focusRequester(f).semantics { contentDescription = hint }, textStyle = TextStyle(color = Color.White, fontSize = 17.sp, fontFamily = fontOf(false)), singleLine = true, cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search)) { inner -> Box { if (Find.q.isEmpty()) Txt(hint, c = Color(0xffc3d0e4), size = 17f, max = 1); inner() } }
        if (Find.q.isNotEmpty()) IconBtn(Ic.X, t("Clear", "அழி")) { Find.q = "" } } }
private data class Found(val stations: List<Station> = emptyList(), val trains: List<Train> = emptyList(), val pair: Pair<String, String>? = null)
private fun find(q: String): Found { if (q.isBlank()) return Found(); val m = Regex("(?i)^\\s*(.{2,}?)\\s+(?:to|-|>|முதல்)\\s+(.{2,}?)\\s*$").find(q); val pair = m?.let { val a = Repo.stations.search(it.groupValues[1], 1).firstOrNull()?.code; val b = Repo.stations.search(it.groupValues[2], 1).firstOrNull()?.code; if (a != null && b != null && a != b) a to b else null }
    val legs = Seen.legs.values.filterIsInstance<Ok<Legs>>().flatMap { it.kept.data.trains }.distinctBy { it.no }.filter { Repo.tt.train(it.no) == null }.map { Train(it.no, it.name, it.type ?: "OTH", it.days, it.classes ?: emptyList(), src = "leg", stops = listOf(Stop(it.from, null, it.dep, 0.0), Stop(it.to, it.arr, null, 1.0))) }
    val more = if (q.trim().all(Char::isDigit)) legs.filter { it.no.startsWith(q.trim()) } else if (q.length >= 3) legs.filter { (Fuzzy.score(q, short(it.name)) ?: 99) <= 6 } else emptyList(); return Found(if (pair != null || q.trim().all(Char::isDigit)) emptyList() else Repo.stations.search(q, 6), (Repo.tt.search(q, 6) + more).distinctBy { it.no }.take(8), pair) }
@Composable private fun SearchBody(ui: Ui) {
    val q = Find.q; val rec by Repo.recents.collectAsState(); val lives by Repo.lives.collectAsState(); val f by produceState(Found(), q) { delay(90); value = withContext(Dispatchers.Default) { find(q) } }; val dir = ui.act.dir
    LaunchedEffect(f) { dir?.found = f.pair?.toList() ?: f.stations.take(if (q.length >= 3) 4 else 0).map { it.code }; dir?.foundTrain = f.trains.firstOrNull()?.no; ui.now = Repo.now(); ui.redraw() }; DisposableEffect(Unit) { onDispose { dir?.found = emptyList(); dir?.foundTrain = null } }
    val num = q.trim().replace(" ", ""); Lazy {
        if (q.isBlank()) { if (rec.isNotEmpty()) { item { Sec(t("Recent", "சமீபத்தியவை")) }; items(rec) { r -> RecentLine(r, r == rec.last()) } }; item { Sec(t("Try", "முயலுங்கள்")); for ((w, s) in listOf("Chennai to Madurai" to t("Trains between two stations", "இரு நிலையங்களுக்கு இடையே"), "Pandian" to t("A train by name", "பெயரால் ரயில்"), "Trichy" to t("A station, however you spell it", "எப்படி எழுதினாலும் நிலையம்"))) Line(Ic.FIND, w, s, onClick = { Find.q = w }); Line(Ic.PIN, t("Stations near me", "அருகிலுள்ள நிலையங்கள்"), last = true, onClick = { go(P.NEARBY) }) } }
        if (Regex("\\d{10}").matches(num)) item { PnrBlock(ui, num) }
        f.pair?.let { (a, b) -> item { Sec(t("Trains between", "இடையே ரயில்கள்")); Card(onClick = { go(P.ROUTE, a, b) }) { Txt(trip(a, b), size = 20f, w = 700); Dim("${place(a)} ($a), ${place(b)} ($b)") } } }
        if (f.stations.isNotEmpty()) { item { Sec(t("Stations", "நிலையங்கள்")) }; items(f.stations, { "s" + it.code }) { s -> Line(Ic.BOARD, s.label, "${s.code}. " + t("Arrivals and departures", "வருகை, புறப்பாடு"), last = s == f.stations.last(), onClick = { go(P.PLATFORM, s.code) }) } }
        if (f.trains.isNotEmpty()) { item { Sec(t("Trains", "ரயில்கள்")) }; items(f.trains, { "t" + it.no }) { x -> if (x.src == "leg") Line(Ic.COACH, x.name, x.no, onClick = { go(P.TRAIN, x.no) }) else TrainCard(ui, x, Repo.statusOf(x, null, ui.now)) } }
        if (Regex("\\d{5}").matches(num) && f.trains.none { it.no == num }) item { Card(onClick = { go(P.TRAIN, num) }) { Txt(t("Look up train $num", "ரயில் $num ஐத் தேடு"), size = 20f, w = 700); Dim(t("Its timetable is not on this phone yet. Your server will be asked.", "அட்டவணை இன்னும் மொபைலில் இல்லை. உங்கள் சர்வர் கேட்கப்படும்.")) } }
        if (q.isNotBlank() && f.stations.isEmpty() && f.trains.isEmpty() && f.pair == null && !Regex("\\d{5}|\\d{10}").matches(num)) item { Txt(t("Nothing matches", "எதுவும் பொருந்தவில்லை"), Modifier.padding(top = 10.dp), 20f, 700); Dim(t("Check the spelling, or type the five-digit train number.", "எழுத்துகளைச் சரிபார்க்கவும், அல்லது ஐந்து இலக்க ரயில் எண்ணை உள்ளிடவும்.")) }
    }
}
@Composable private fun PnrBlock(ui: Ui, no: String) { var r by remember(no) { mutableStateOf<Got<Pnr>?>(null) }; var busy by remember(no) { mutableStateOf(false) }
    Sec(t("PNR ending ${no.takeLast(4)}", "PNR முடிவு ${no.takeLast(4)}")); when (val g = r) { null -> { Dim(t("The number goes to your own server, which asks irctc.dev or RailCore, both third-party. It is not kept unless you save the ticket.", "எண் உங்கள் சர்வர் வழியாக irctc.dev அல்லது RailCore-ஐ (மூன்றாம் தரப்பு) அடையும். டிக்கெட்டைச் சேமித்தால் மட்டுமே வைத்திருக்கப்படும்.")); if (busy) Wait() else Btn(t("Check this PNR", "இந்த PNR-ஐச் சரிபார்")) { busy = true; ui.run { r = Repo.pnr(no); busy = false } } }
        is No -> { Why(g) { r = null }; Official(ui, no) }; is Ok -> { PnrView(g.kept, ui.now); Btn(t("Save as a ticket", "டிக்கெட்டாகச் சேமி"), icon = Ic.TICKET) { ui.run { val t0 = Repo.tickets.value.firstOrNull { it.pnr == no } ?: Ticket("pnr-$no", no, importedAt = Instant.now().toString(), from_ = "pnr"); Repo.saveTicket(Repo.applied(t0, g.kept)); ui.toast(t("Ticket saved on this phone", "டிக்கெட் சேமிக்கப்பட்டது")) } } } } }
@Composable fun PnrView(k: Kept<Pnr>, now: Instant) { val p = k.data; Card { Txt(p.trainName ?: p.trainNo ?: t("Train not given", "ரயில் தரப்படவில்லை"), size = 20f, w = 700); Dim(listOfNotNull(p.trainNo, p.date?.let { d -> runCatching { day(LocalDate.parse(d), true) }.getOrNull() }, if (p.from != null && p.to != null) trip(p.from, p.to) else null, p.cls?.let { clsName(it) }).joinToString(", ")); p.passengers.forEachIndexed { i, r -> Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.SpaceBetween) { Txt(t("Passenger ${i + 1}", "பயணி ${i + 1}"), w = 600); Txt(listOfNotNull(r.current ?: r.booking, r.coach?.let { c -> "$c ${r.berth ?: ""}" }).joinToString(", ").ifEmpty { t("Not given", "தரப்படவில்லை") }, w = 700) } }; Dim(if (p.chart == true) t("Chart prepared", "அட்டவணை தயார்") else if (p.chart == false) t("Chart not prepared", "அட்டவணை தயாராகவில்லை") else t("Chart status not given", "அட்டவணை நிலை தரப்படவில்லை"), Modifier.padding(top = 10.dp)); Dim(kept(k, now)) } }
/** When every service fails: the official page and 139, with the details ready to paste. */
@Composable fun Official(ui: Ui, pnr: String?) { if (pnr != null) Line(Ic.DOC, t("Copy the PNR", "PNR-ஐ நகலெடு"), t("Paste it on the official page", "அதிகாரப்பூர்வ பக்கத்தில் ஒட்டவும்"), onClick = { ui.copy(pnr, true) }); Line(Ic.LINK, t("Open the official PNR page", "அதிகாரப்பூர்வ PNR பக்கம்"), "indianrail.gov.in", onClick = { ui.web("https://www.indianrail.gov.in/enquiry/PNR/PnrEnquiry.html") }); Line(Ic.CALL, t("Call 139", "139-ஐ அழை"), t("PNR, delays and complaints", "PNR, தாமதம், புகார்கள்"), last = true, onClick = { ui.dial("139") }) }

// ---- Alerts
@Composable fun AlertCard(ui: Ui, a: Alert) = Card(onClick = { ui.show(a) }) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Top) { Txt(a.title, Modifier.weight(1f), 20f, 700, lh = 1.12f); Tag(if (a.state == AlertState.RESTORED) Tone.OK else toneOf(a.kind), if (!a.read) t("New", "புதியது") else "") }; if (a.train != null) Txt(a.body, Modifier.padding(top = 5.dp, bottom = 3.dp)); if (a.conflict != null) Txt(t("Sources disagree. ${a.conflict}", "மூலங்கள் முரண்படுகின்றன. ${a.conflict}"), w = 600); Dim(Age.source(a.source, instant(a.eventAt), ui.now)) }
@Composable private fun AlertsBody(ui: Ui) {
    val al by Repo.alerts.collectAsState(); val news by Repo.news.collectAsState(); val busy by Repo.busy.collectAsState(); val set by Repo.settings.collectAsState(); val mem by Repo.memory.collectAsState(); val now = ui.now; val probs = remember(now, set, mem) { Notify.problems(ui.act) }; LaunchedEffect(Unit) { Repo.sync(); Repo.fetchNews() }
    val on = al.filter { live(it, now) }.sortedByDescending { it.eventAt }; Lazy {
        probs.firstOrNull { it.grave }?.let { p -> item { Note(p.say, Tone.LATE, p.title) { go(if (p.fix == Notify.Fix.PAIR) P.PAIR else P.CHECKS) } } }
        if (on.isEmpty()) item { Txt(t("Nothing about your trains", "உங்கள் ரயில்கள் பற்றி எதுவும் இல்லை"), Modifier.padding(top = 4.dp), 20f, 700); Dim(t("No notice has matched what you watch. That does not promise every train is on time.", "நீங்கள் கவனிப்பவற்றுக்குப் பொருந்தும் அறிவிப்பு இல்லை. எல்லா ரயில்களும் சரியான நேரத்தில் ஓடும் என்பதற்கு உறுதி அல்ல.")) }
        items(on, { it.key }) { AlertCard(ui, it) }
        item { Dim(if (busy) t("Checking now", "இப்போது சரிபார்க்கிறது") else instant(mem.contact)?.let { t("Your server was last asked ${Age.text(it, now)}", "உங்கள் சர்வர் கடைசியாகக் கேட்கப்பட்டது: ${Age.text(it, now)}") } ?: t("Your server has not been asked yet", "உங்கள் சர்வர் இன்னும் கேட்கப்படவில்லை"), Modifier.padding(vertical = 6.dp)); Btn(t("Check now", "இப்போது சரிபார்"), alt = true, icon = Ic.SYNC, enabled = !busy) { ui.run { val r = Repo.sync(); Repo.fetchNews(true); if (r is No) ui.toast(r.say) } } }
        if (set.news) { item { Sec(t("Railway news, unconfirmed", "ரயில்வே செய்திகள், உறுதியாகாதவை")) }; if (news.isEmpty()) item { Dim(t("Nothing fetched yet.", "இன்னும் எதுவும் பெறப்படவில்லை.")) }; items(news.sortedByDescending { it.at }.take(12), { "n" + it.id }) { n -> Line(if (News.isSpecial(n.title)) Ic.STAR else Ic.DOC, n.title, "${n.paper}. ${Age.text(instant(n.at), now)}", onClick = { ui.web(n.url) }) } }
        item { Sec(t("Settings", "அமைப்புகள்")); Line(Ic.EYE, t("What you watch", "நீங்கள் கவனிப்பவை"), onClick = { go(P.WATCHES) }); Line(Ic.MOON, t("Quiet hours", "அமைதி நேரம்"), if (set.quiet.on) t("${hm(set.quiet.from)} to ${hm(set.quiet.to)}. Cancellations still come through.", "${hm(set.quiet.from)} முதல் ${hm(set.quiet.to)}. ரத்து அறிவிப்புகள் வரும்.") else t("Off", "அணைக்கப்பட்டது"), onClick = { go(P.SETTINGS) }); Line(Ic.SHIELD, t("Will alerts reach me?", "அறிவிப்புகள் வருமா?"), if (probs.isEmpty()) t("Everything is ready", "எல்லாம் தயார்") else t("${probs.size} to check", "${probs.size} கவனிக்கவும்"), onClick = { go(P.CHECKS) }); Line(Ic.CLOCK, t("Older alerts", "பழைய அறிவிப்புகள்"), last = true, onClick = { go(P.HISTORY) }) }
    }
}
@Composable private fun HistoryBody(ui: Ui) { val al by Repo.alerts.collectAsState(); val old = al.filter { !live(it, ui.now) }.sortedByDescending { it.eventAt }; Lazy { if (old.isEmpty()) item { Dim(t("Nothing here yet. Alerts stay for 60 days.", "இன்னும் எதுவும் இல்லை. அறிவிப்புகள் 60 நாட்கள் இருக்கும்.")) }; items(old, { it.key }) { AlertCard(ui, it) } } }
@Composable private fun AlertHead(ui: Ui, pg: Page) { val al by Repo.alerts.collectAsState(); val a = al.firstOrNull { it.key == pg.a }; NavHead(a?.title ?: t("Alert", "அறிவிப்பு"), a?.let { Age.source(it.source, instant(it.eventAt), ui.now) }) }
@Composable private fun AlertBody(ui: Ui, pg: Page) {
    val al by Repo.alerts.collectAsState(); val a = al.firstOrNull { it.key == pg.a } ?: return Sheet { Dim(t("This alert has been removed.", "இந்த அறிவிப்பு நீக்கப்பட்டது.")) }; LaunchedEffect(a.key) { if (!a.read) Repo.put("alert", a.key, Alert.serializer(), a.copy(read = true)) }
    Sheet { Tag(if (a.state == AlertState.RESTORED) Tone.OK else toneOf(a.kind), Age.label(a.source.label) + if (a.state == AlertState.UPDATED) t(", updated", ", புதுப்பிக்கப்பட்டது") else ""); if (a.train != null) Txt(a.body, Modifier.padding(top = 8.dp), 17f, 600); if (a.late) Note(t("The app heard of this more than an hour after it was announced.", "அறிவிக்கப்பட்டு ஒரு மணி நேரத்திற்குப் பிறகே ஆப்புக்குத் தெரிந்தது."), Tone.NONE, m = Modifier.padding(top = 10.dp)); if (a.conflict != null) Note(a.conflict!!, Tone.LATE, t("Another source says something else", "வேறு மூலம் மாறுபடுகிறது"), Modifier.padding(top = 10.dp))
        val gone = Repo.tt.train(a.train)?.let { Matcher(Repo.tt).lost(RailEvent("", a.kind, a.train, from = a.from, to = a.to, skips = a.skips, source = a.source, fetchedAt = a.fetchedAt), it) }.orEmpty(); if (gone.isNotEmpty()) { Sec(t("No longer stops at", "இனி நிற்காத நிலையங்கள்")); Txt(gone.joinToString(", ") { place(it) }) }
        if (a.dates.isNotEmpty()) { Sec(t("Days the train leaves its first station", "முதல் நிலையத்திலிருந்து புறப்படும் நாட்கள்")); Txt(a.dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.let { l -> if (l.size > 12) span(l) else l.joinToString(", ") { day(it, true) } }) }
        if (a.original.isNotBlank()) { Sec(t("In the source's own words", "மூலத்தின் சொற்களில்")); Txt(a.original.take(1500)) }; Sec(t("When", "எப்போது")); Dim(t("Announced ${Age.text(instant(a.eventAt), ui.now)}. Fetched ${Age.text(instant(a.fetchedAt), ui.now)}. Times are Indian time.", "அறிவிப்பு: ${Age.text(instant(a.eventAt), ui.now)}. பெறப்பட்டது: ${Age.text(instant(a.fetchedAt), ui.now)}. இந்திய நேரம்."))
        a.source.url?.let { u -> Btn(t("Open the source", "மூலத்தைத் திற"), icon = Ic.LINK, alt = true) { ui.web(u) } }; a.train?.let { n -> Btn(t("See the train", "ரயிலைப் பார்"), icon = Ic.COACH) { go(P.TRAIN, n, a.dates.firstOrNull { it >= ui.now.ist().toLocalDate().toString() }) } }; Btn(t("Share this alert", "இதைப் பகிர்"), icon = Ic.SHARE, alt = true) { ui.share("${a.title}\n${a.body}\n${Age.source(a.source, instant(a.eventAt), ui.now)}\n" + t("Sent from Railcomet, an unofficial app.", "Railcomet, அதிகாரப்பூர்வமற்ற ஆப்பிலிருந்து.")) } }
}
