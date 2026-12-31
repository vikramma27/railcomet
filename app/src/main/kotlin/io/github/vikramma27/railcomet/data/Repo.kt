package io.github.vikramma27.railcomet.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network as Link
import android.net.NetworkCapabilities
import android.util.Log
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Push
import io.github.vikramma27.railcomet.alerts.Specials
import io.github.vikramma27.railcomet.widget.NextTrain
import io.github.vikramma27.railcomet.trip.Journeys
import io.github.vikramma27.railcomet.trip.Pass
import io.github.vikramma27.railcomet.trip.Planner
import io.github.vikramma27.railcomet.trip.Scan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import railcomet.core.*
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Serializable data class Settings(
    /** Say so when the free checks of the month are full again. */ val refill: Boolean = true,
    /** Look for new versions of the app, put them in place, and fetch them on Wi-Fi only: all by itself. */ val updates: Boolean = true, val updateAuto: Boolean = true, val updateWifi: Boolean = true,
    val tamil: Boolean = false, val theme: String = "auto", val calm: Boolean = false, val quiet: Quiet = Quiet(), val delayMin: Int = 10, val news: Boolean = true, val welcomed: Boolean = false, /** The page where some phones let an app start by itself was opened. Android cannot say whether it was switched on. */ val autostart: Boolean = false,
    val alarmKm: Double = 30.0, val alarmMin: Int = 25, val towers: Boolean = true, val server: String? = null, val token: String? = null, val phone: String = UUID.randomUUID().toString(),
    /** Reminders before a journey, and how many minutes before the train its owner wants to be at the station. */ val ahead: Boolean = true, val early: Int = 30, /** The way they like to go there. */ val by: By? = null, /** Where they usually set off. */ val home: Spotted? = null,
    /** Whether the phone's place may be sent to measure the traffic, and whether the PNR may be checked by itself once the chart is out. Null until its owner has been asked. */ val traffic: Boolean? = null, val chart: Boolean? = null,
    /** Whether a new special train on their own way may fill the locked screen. */ val fill: Boolean = true,
    /** Whether a picture of the screen may be taken where tickets and documents are shown. */ val shots: Boolean = true,
)
/** What the app remembers about its own work. */
@Serializable data class Memory(
    /** New versions: when GitHub was last asked, what was found, what is being put in place and how often that was tried, the version that ran last, what is new in it, and what the owner was told. */ val lookedAt: String? = null, val found: Release? = null, val installing: Int? = null, val tries: Int = 0, val ran: Int? = null, val news: Release? = null, val saidNew: String? = null,
    /** The refill each kind of free check waits for. */ val refills: Map<String, String> = emptyMap(),
    val cursor: String? = null, /** The day the owner was last told that a source needs them. */ val care: String? = null, val contact: String? = null, val push: String? = null, val pushToken: String? = null, val registered: String? = null, val testAt: String? = null, val skew: Long? = null,
    val autoDay: String? = null, val autoUsed: Int = 0, /** The free services really had nothing left for looks that the app takes by itself. */ val dry: Boolean = false, /** The posts that were here already were looked through for pictures. */ val pictured: Boolean = false, /** What this phone listens to for news, when it is not sent messages of its own. */ val topic: String? = null, val newsAt: String? = null, val say: String? = null, val firebase: FirebaseConfig? = null, val fresh: Boolean = true,
    /** The edition of the private timetable on this phone, and when the server was last asked about it. */ val table: String? = null, val tableAt: String? = null, /** The same for the local trains. */ val local: String? = null, val localAt: String? = null,
    /** When a booking message last became a ticket, and when a post by the railway was last read. */ val smsAt: String? = null, val postAt: String? = null,
    /** Saved data had to be given up. Kept until the owner has read it, because it may happen while nobody is looking. */ val lost: Boolean = false,
    /** The day the map last fell from the sky to the owner's train, which it does once on a day of travel. */ val shown: String? = null,
    /** Train numbers no service knew, and the day of the last question. */ val unknown: Map<String, String> = emptyMap(),
    /** The platforms known so far where the owner boards, by train, day and station. */ val tracks: Map<String, Shown> = emptyMap(),
    /** What the reminders have said already, and where the phone last was. Neither is part of a backup. */ val told: Map<String, String> = emptyMap(), val spot: Spotted? = null,
    /** What has been packed for a journey, by its name and the thing. */ val packed: Set<String> = emptySet(),
    /** Up to when the railway's messages were looked through, and the marks of those that were read and of deleted tickets. A mark cannot be turned back into what it stands for. */ val smsTo: String? = null, val heard: List<String> = emptyList(), val gone: List<String> = emptyList(),
    /** The papers of tickets that were read once more, each with the version that did it. */ val reread: List<String> = emptyList(),
    /** How the server has been answering this phone. */ val pulse: Pulse = Pulse(), /** When the app last looked by itself, and for how many hours the phone kept it from doing so. */ val beat: String? = null, val cut: Long? = null,
    /** The day the app was last opened, the day its owner was last asked to open it, and the Android version on which they found no switch for unused apps. */ val opened: String? = null, val nudged: String? = null, val noSwitch: Int? = null,
)
@Serializable data class Trip(val id: String, val train: String, val start: String, val from: String, val to: String, val plan: AlarmPlan, val on: Boolean = true, val delay: Int = 0, val lastKm: Double? = null, val lastAt: String? = null, val guide: Guide = Guide.TIMETABLE, val rang: Boolean = false, val coach: String? = null, val tracking: Boolean = false,
    /** When [delay] was true. */ val delayAt: String? = null, /** The owner put the alarm off until then. */ val hold: String? = null, /** What the alarm went by when it rang. */ val rungBy: Guide? = null)
/** The journey on the run that leaves on [start]. Without a day, the next one that is not over: the same train may be ridden again next week. */
fun List<Trip>.on(no: String?, start: String?): Trip? { val l = filter { it.train == no }; return if (start != null) l.firstOrNull { it.start == start } else l.sortedBy { it.start }.let { s -> s.firstOrNull { !Journeys.over(it) } ?: s.lastOrNull() } }
@Serializable data class Paper(val id: String, val name: String, val mime: String, val size: Long, val addedAt: String)
/** Which trains use a watched route or station, so a notice about any of them is recognised. */
@Serializable data class Book(val legs: Map<String, Leg> = emptyMap(), val seen: Map<String, String> = emptyMap(), val asked: Map<String, String> = emptyMap())
@Serializable data class Recent(val kind: String, val id: String, val title: String, val sub: String = "")

/** The one place the screens, the background work and the widget get facts from. */
object Repo {
    lateinit var app: Application; private set
    lateinit var db: Db; private set
    /** The phone could not save something, because its storage is full. Goes away with the next thing that is saved. */
    val full = MutableStateFlow(false)
    fun noRoom(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(8).any { it is android.database.sqlite.SQLiteFullException || it.message.orEmpty().let { m -> "ENOSPC" in m || "No space left" in m || "disk is full" in m } }
    fun trouble(e: Throwable): String = if (noRoom(e)) t("The phone's storage is full, so this could not be saved. Free some space and try again.", "மொபைலின் சேமிப்பிடம் நிரம்பிவிட்டது; இதைச் சேமிக்க முடியவில்லை. இடத்தைக் காலிசெய்து மீண்டும் முயலவும்.") else t("That did not work. Nothing was changed.", "அது நடக்கவில்லை. எதுவும் மாறவில்லை.")
    /** Something in the background failed. The rest of the app goes on: a full storage must never silence an alarm that is ringing. */
    val safe = kotlinx.coroutines.CoroutineExceptionHandler { _, e -> Log.e("Railcomet", "background work failed", e); if (noRoom(e)) full.value = true }
    /** Called before anything is saved. The phone tests let it fail like a phone without any free space. */
    @Volatile var disk: () -> Unit = {}
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + safe)
    private val items get() = db.items()
    val ready = CompletableDeferred<Unit>()

    val settings = MutableStateFlow(Settings()); val memory = MutableStateFlow(Memory()); private val setLock = Mutex()
    val watches = MutableStateFlow<List<Watch>>(emptyList()); val alerts = MutableStateFlow<List<Alert>>(emptyList()); val tickets = MutableStateFlow<List<Ticket>>(emptyList()); val papers = MutableStateFlow<List<Paper>>(emptyList())
    val trips = MutableStateFlow<List<Trip>>(emptyList()); val recents = MutableStateFlow<List<Recent>>(emptyList()); val news = MutableStateFlow<List<NewsItem>>(emptyList()); val lives = MutableStateFlow<Map<String, Kept<Live>>>(emptyMap())
    val online = MutableStateFlow(true); val health = MutableStateFlow<Got<Healths>?>(null)
    /** Goes up whenever a timetable is added, so screens that use it look again. */
    val table = MutableStateFlow(0)

    lateinit var stations: StationIndex; private set
    lateinit var net: Network; private set
    lateinit var tt: Timetable; private set
    var city: City = City(); private set; var metro: City = City(); private set
    /** Local trains leave Chennai Central from their own building, which has a code of its own. Whoever asks from Central to Avadi wants them too. */
    fun local(a: String, b: String): Pair<String, String>? { val x = if (a == "MAS") "MASS" else a; val y = if (b == "MAS") "MASS" else b; return if ((x != a || y != b) && city.lines.any { x in it.stations && y in it.stations }) x to y else null }
    private val routes = HashMap<String, Route?>()

    // ---- Local trains, ready made by the server and kept here
    /** Every local train of Chennai as far as the lists go. Empty until the server has been asked for the first time. */
    val locals = MutableStateFlow<List<CityService>>(emptyList())
    /** Who listed the local trains, and when the oldest list was read. */
    @Volatile var localBy: Kept<Int>? = null; private set
    val facilities: Map<String, Facility> by lazy { asset("rail/facilities.json")?.let { J.decodeFromString(kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), Facility.serializer()), it) } ?: emptyMap() }
    val buses: BusFile? by lazy { asset("rail/bus.json")?.let { J.decodeFromString(BusFile.serializer(), it) } }
    private val finderLock = Mutex(); private var finder: Pair<List<CityService>, WayFinder>? = null
    /** Made when it is first needed, and again when the times of the local trains have changed. */
    suspend fun finder(): WayFinder = withContext(Dispatchers.Default) { finderLock.withLock { val l = locals.value; finder?.takeIf { it.first === l }?.second ?: WayFinder(city, metro, buses, stations, l).also { finder = l to it } } }
    private fun open(b: LocalBook) { localBy = b.pairs.orEmpty().firstOrNull()?.let { Kept(b.pairs!!.size, it.source, Suburb.age(b) ?: it.at) }; locals.value = Suburb.services(b, city, stations) }
    private val localLock = Mutex()
    /** The server collects the lists. The phone fetches them by itself, looks for new ones once a day and needs no internet for them after that. */
    suspend fun fetchLocal(now: Boolean = false) {
        ready.await(); if (!reachable || !online.value) return
        localLock.withLock {
            enter() ?: return; val m = memory.value; val ago = instant(m.localAt)?.let { Instant.now().epochSecond - it.epochSecond }; if (!now && ago != null && ago in 0 until 86_400) return
            val have = if (locals.value.isEmpty()) "" else m.local ?: ""; val p = (ask("/v1/local?have=$have", LocalBook.serializer()) as? Ok)?.kept?.data ?: return
            // Fewer trains than before by half are more likely a mistake than a new timetable. What is here stays then.
            val fresh = p.pairs?.takeIf { l -> l.isNotEmpty() && withContext(Dispatchers.Default) { Suburb.services(p, city, stations) }.size * 2 >= locals.value.size }
            if (fresh != null) { put("city", "local", LocalBook.serializer(), p); withContext(Dispatchers.Default) { open(p) }; table.value++ }
            remember { it.copy(local = if (fresh != null) p.version else it.local, localAt = Instant.now().toString()) }
        }
    }

    /** Android has not handed over the key to the saved data yet. */
    val stuck = MutableStateFlow(false)
    fun start(a: Application) {
        if (::app.isInitialized) return; app = a
        scope.launch {
            db = Db.open(a, slow = { stuck.value = true }); stuck.value = false
            settings.value = read("set", "settings", Settings.serializer()) ?: Settings().also { write("set", "settings", Settings.serializer(), it) }; memory.value = read("set", "memory", Memory.serializer()) ?: Memory(); Lang.tamil = settings.value.tamil
            stations = Timetable.stations(asset("rail/stations.json") ?: "[]"); net = Network(asset("rail/lines.json")?.let { J.decodeFromString(Net.serializer(), it) } ?: Net(), stations)
            tt = Timetable(asset("rail/trains.json")?.let { Timetable.parse(it) } ?: emptyList(), stations); tt.plus(list("train", Train.serializer()))
            // Versions up to 1.0.3 were paired by hand with the server's one password. Each phone has a pass of its own now.
            settings.value.let { s -> if (Join.home != null && s.token?.startsWith("p1.") == false) set { it.copy(server = null, token = null) } }
            city = asset("rail/suburban.json")?.let { J.decodeFromString(City.serializer(), it) } ?: City(); metro = asset("rail/metro.json")?.let { J.decodeFromString(City.serializer(), it) } ?: City(); read("city", "local", LocalBook.serializer())?.let(::open); Cloud.start()
            lives.value = list("live", Kept.serializer(Live.serializer())).associateBy { it.data.trainNo }; items.all("book").forEach { i -> decode(Book.serializer(), i.json)?.let { books[i.id] = it } }
            if (memory.value.fresh) {
                put("watch", "w-down", Watch.serializer(), Watch("w-down", WatchType.ROUTE, from = "MS", to = "MDU", pinned = true)); put("watch", "w-up", Watch.serializer(), Watch("w-up", WatchType.ROUTE, from = "MDU", to = "MS", pinned = true)); put("watch", "w-special", Watch.serializer(), Watch("w-special", WatchType.SPECIALS))
                remember { it.copy(fresh = false) }
            }
            watch("watch", Watch.serializer(), watches); watch("alert", Alert.serializer(), alerts); watch("ticket", Ticket.serializer(), tickets); watch("paper", Paper.serializer(), papers); watch("trip", Trip.serializer(), trips); watch("recent", Recent.serializer(), recents); watch("news", NewsItem.serializer(), news)
            renew("watch", Watch.serializer(), watches); renew("alert", Alert.serializer(), alerts); renew("ticket", Ticket.serializer(), tickets); renew("trip", Trip.serializer(), trips)
            for ((_, _, c) in runs()) if (c != null) read("board", c, Kept.serializer(Board.serializer()))?.let { boards.value = boards.value + (c to it) }
            if (Db.lost) { remember { it.copy(lost = true) }; io.github.vikramma27.railcomet.alerts.Notify.lost(a) }; Db.back?.let { io.github.vikramma27.railcomet.alerts.Notify.restored(a, it) }
            link(a); ready.complete(Unit); Push.start(a)
        }
    }
    private fun link(a: Context) {
        val cm = a.getSystemService(ConnectivityManager::class.java); online.value = cm.activeNetwork?.let { cm.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) } ?: false
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var works = true
            override fun onAvailable(n: Link) { val was = online.value; online.value = true; if (!was) catchUp() }
            override fun onLost(n: Link) { online.value = false }
            // On a train the phone often keeps its mast but loses the internet behind it.
            override fun onCapabilitiesChanged(n: Link, c: NetworkCapabilities) { val now = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED); if (now && !works && online.value) catchUp(); works = now }
        })
    }
    private val turn = java.util.concurrent.atomic.AtomicInteger()
    /** The first seconds after a connection returns are shaky and often kill the first question, so this asks again until the server has answered and no notice is still waiting for its train. */
    private fun catchUp() { val me = turn.incrementAndGet(); scope.launch { for (s in longArrayOf(0, 3, 10, 30, 60, 120)) { delay(s * 1000); if (me != turn.get() || !online.value || !reachable) return@launch; if (sync("back") is Ok) { if (health.value != null) checkHealth(); if (items.count("later") == 0) return@launch } } } }
    private fun asset(p: String) = runCatching { app.assets.open(p).use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()

    // ---- Saving and reading
    private suspend fun <T> read(kind: String, id: String, s: KSerializer<T>): T? = items.get(kind, id)?.let { decode(s, it.json) }
    private fun <T> decode(s: KSerializer<T>, json: String): T? = runCatching { J.decodeFromString(s, json) }.onFailure { Log.w("Railcomet", "a saved item could not be read") }.getOrNull()
    /** What the owner puts in must be saved, or they are told. What the app only keeps for later is not worth stopping for: on a full phone it goes on without. */
    private val dear = setOf("ticket", "trip", "watch", "paper", "settings")
    private suspend fun <T> write(kind: String, id: String, s: KSerializer<T>, v: T): Boolean = store(kind in dear || id in dear) { items.put(Item(kind, id, J.encodeToString(s, v), System.currentTimeMillis())) }
    private suspend fun store(must: Boolean, f: suspend () -> Unit): Boolean {
        try { disk(); f() } catch (e: Exception) { if (!noRoom(e)) throw e; full.value = true; if (must) throw e; Log.w("Railcomet", "no room to save"); return false }
        if (full.value) full.value = false; return true
    }
    /** Alerts that found no room. They are remembered here, or the same one would ring again at every look. */
    private val homeless = java.util.concurrent.ConcurrentHashMap<String, Alert>()
    private suspend fun keepAlert(a: Alert) { if (write("alert", a.key, Alert.serializer(), a)) homeless.remove(a.key) else homeless[a.key] = a }
    private suspend fun <T> list(kind: String, s: KSerializer<T>): List<T> = items.all(kind).mapNotNull { decode(s, it.json) }
    /** Straight from storage, and what found no room there. */
    suspend fun savedAlerts(): List<Alert> = list("alert", Alert.serializer()).filter { !homeless.containsKey(it.key) } + homeless.values
    private val unkept = java.util.concurrent.ConcurrentHashMap<String, Calling>()
    /** New special trains that nobody has looked at yet. */
    suspend fun callings(): List<Calling> = list("calling", Calling.serializer()).filter { !unkept.containsKey(it.keys.first()) } + unkept.values
    suspend fun keepCalling(x: Calling) { val id = x.keys.first(); if (write("calling", id, Calling.serializer(), x)) unkept.remove(id) else unkept[id] = x }
    suspend fun dropCalling(x: Calling) { unkept.remove(x.keys.first()); items.drop("calling", x.keys.first()) }
    private val turns = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    /** Reads a list for the screen again. Only one reading at a time, so an older one never replaces a newer one: a storm of notices does not flicker, and a station that was just changed does not come back for a moment. */
    private suspend fun <T> renew(kind: String, s: KSerializer<T>, to: MutableStateFlow<List<T>>) = turns.getOrPut(kind) { Mutex() }.withLock { to.value = list(kind, s) }
    private fun <T> watch(kind: String, s: KSerializer<T>, to: MutableStateFlow<List<T>>) { scope.launch { items.flow(kind).collect { renew(kind, s, to); if (kind == "trip" || kind == "watch") scope.launch { NextTrain.refresh(app) } } } }
    suspend fun <T> put(kind: String, id: String, s: KSerializer<T>, v: T) { write(kind, id, s, v) }
    suspend fun drop(kind: String, id: String) { if (kind == "ticket") return dropTicket(id); items.drop(kind, id) }
    /** Waits for its turn, because a message or a PNR check that is just being written down would bring the ticket back. */
    private suspend fun dropTicket(id: String) { ticketLock.withLock { val pnr = read("ticket", id, Ticket.serializer())?.pnr; items.drop("ticket", id); if (pnr != null) remember { it.copy(gone = (it.gone + Pass.faint(pnr)).distinct().takeLast(60)) } }; scope.launch { Planner.look(app) } }
    /** Papers that no ticket and no document knows any more, left behind when the app was stopped in the middle of something. */
    suspend fun tidy() { runCatching { val known = (items.all("ticket") + items.all("paper")).joinToString(" ") { it.id + it.json }; withContext(Dispatchers.IO) { Vault.stray(app, known) } } }
    suspend fun set(f: (Settings) -> Settings) = setLock.withLock { val n = f(settings.value); settings.value = n; Lang.tamil = n.tamil; write("set", "settings", Settings.serializer(), n) }
    suspend fun remember(f: (Memory) -> Memory) = setLock.withLock { val n = f(memory.value); memory.value = n; write("set", "memory", Memory.serializer(), n) }
    suspend fun recent(r: Recent) { put("recent", "${r.kind}|${r.id}", Recent.serializer(), r); val l = items.all("recent"); l.drop(12).forEach { items.drop("recent", it.id) } }
    suspend fun saveTrip(t: Trip) { put("trip", t.id, Trip.serializer(), t); renew("trip", Trip.serializer(), trips) }
    /** Straight from storage, because the list on the screen follows a moment later. */
    suspend fun trip(id: String) = read("trip", id, Trip.serializer())
    private val tripLock = Mutex()
    /** Changes a journey as it is saved at this moment. The screen, the journey service and the alarm all do this, and none may undo what another has just written. A journey that was ended stays gone. */
    suspend fun changeTrip(id: String, new: Trip? = null, f: (Trip) -> Trip): Trip? = tripLock.withLock { (read("trip", id, Trip.serializer()) ?: new)?.let(f)?.also { saveTrip(it) } }
    suspend fun dropTrip(id: String) = tripLock.withLock { drop("trip", id); renew("trip", Trip.serializer(), trips) }
    private val ticketLock = Mutex()
    /** Changes tickets by what is really saved at this moment. Two messages can arrive in the same second, and neither may undo the other. Inside, [keep] saves. */
    suspend fun <T> withTickets(f: suspend (List<Ticket>) -> T): T = ticketLock.withLock { f(list("ticket", Ticket.serializer())) }
    suspend fun saveTicket(t: Ticket) = withTickets { keep(t) }
    /** Null when the ticket was deleted meanwhile. */
    suspend fun changeTicket(id: String, f: (Ticket) -> Ticket): Ticket? = withTickets { l -> l.firstOrNull { it.id == id }?.let(f)?.also { keep(it) } }
    /** Only from inside [withTickets]. */
    suspend fun keep(t: Ticket) {
        val was = read("ticket", t.id, Ticket.serializer()); put("ticket", t.id, Ticket.serializer(), t); renew("ticket", Ticket.serializer(), tickets); fun plan(x: Ticket?) = x?.let { listOf(it.train, it.date, it.from, it.to, it.complete, it.cancelled, it.hush) }
        if (plan(was) == plan(t)) return; scope.launch { Planner.look(app) }
        // An alarm for a ticket that is gone would wake somebody who is not on the train, or tell them too late that they have no seat.
        if (t.cancelled && was?.cancelled == false) trips.value.on(t.train, t.day?.let { startOf(t.train!!, t.from, it, t.dep).toString() } ?: "")?.takeIf { it.on && !it.rang }?.let { Journeys.about(app, it, t("Your ticket for ${tt.train(it.train)?.name ?: it.train} was cancelled", "${tt.train(it.train)?.name ?: it.train} டிக்கெட் ரத்தானது"), t("The alarm for ${stations.name(it.plan.stop)} is still on. Tap to look at it.", "${stations.name(it.plan.stop)} அலாரம் இன்னும் இயங்குகிறது. பார்க்கத் தட்டவும்.")) }
        // The alarm belongs to one run and one stop. When the ticket now says something else, only its owner knows which is right.
        else if (was != null && !t.cancelled) trips.value.on(was.train, was.day?.let { startOf(was.train!!, was.from, it, was.dep).toString() } ?: "")?.takeIf { it.on && !it.rang && (it.train != t.train || it.start != t.day?.let { d -> startOf(t.train!!, t.from, d, t.dep).toString() } || (it.plan.stop == was.to && t.to != was.to)) }?.let { Journeys.about(app, it, t("Your ticket has changed", "உங்கள் டிக்கெட் மாறியுள்ளது"), t("The alarm is still set for ${stations.name(it.plan.stop)} on ${tt.train(it.train)?.name ?: it.train}. Tap to look at it.", "அலாரம் இன்னும் ${tt.train(it.train)?.name ?: it.train}, ${stations.name(it.plan.stop)} நிலையத்திற்கே உள்ளது. பார்க்கத் தட்டவும்.")) }
        // A cancellation announced before the ticket was here counts too, so everything is read once more.
        if (t.complete && !t.cancelled) scope.launch { if (tt.train(t.train).let { x -> x == null || x.index(t.from ?: "") < 0 || x.index(t.to ?: "") < 0 }) schedule(t.train!!, true); again() }
    }
    /** Reads every notice once more, for whatever has just been added. */
    suspend fun again() { lookAgain(); sync() }
    suspend fun saveWatch(w: Watch) { put("watch", w.id, Watch.serializer(), w); renew("watch", Watch.serializer(), watches); scope.launch { fillBooks(); again() } }
    private val fresh = java.util.concurrent.atomic.AtomicInteger()
    /** Everything the server still has is read once more, for a new watch or a new server. A question already on its way may not undo this. */
    suspend fun lookAgain() { fresh.incrementAndGet(); remember { it.copy(cursor = null) } }

    /** The masts that came with the app. Read when the first journey needs them. */
    private val book by lazy { MastBook(runCatching { app.assets.open("rail/masts.bin").use { it.readBytes() } }.getOrDefault(ByteArray(0))) }
    /** Where the masts are that the phone can hear. What this phone found out itself with GPS comes before what the app brought along. */
    suspend fun masts(ids: List<String>): List<Mast> { val own = items.some("mast", ids).mapNotNull { decode(Mast.serializer(), it.json) }; val had = own.map { it.id }.toSet(); return own + withContext(Dispatchers.IO) { ids.distinct().filter { it !in had }.mapNotNull { book.find(it) } } }
    suspend fun learn(id: String, lat: Double, lon: Double) { val old = read("mast", id, Mast.serializer()); put("mast", id, Mast.serializer(), Masts.learn(old, id, lat, lon, System.currentTimeMillis() / 1000)) }
    /** How many masts the app brought along, and how many this phone has learnt. */
    suspend fun mastCount(): Pair<Int, Int> = withContext(Dispatchers.IO) { book.size } to items.count("mast")

    // ---- Asking the server
    fun now(): Instant = Instant.now().plusSeconds(memory.value.skew ?: 0)
    fun server(): Server? { val s = settings.value; return if (s.server != null && s.token != null) Server(s.server, s.token) else null }
    /** Whether there is a server at all to ask. */
    val reachable get() = server() != null || Join.home != null
    private val joinLock = Mutex(); @Volatile private var joined = 0L; /** When this phone was last not let in, and why. */
    val refused = MutableStateFlow<Pair<Long, No>?>(null)
    /** A pass is asked for at most this often. The phone tests do not wait. */
    @Volatile var rest = 30_000L
    /** Why this phone has not been let in. Null while it is in, or while the first try is still on its way. */
    fun shut(): No? = if (server() != null) null else if (!online.value || refused.value != null || !reachable) outside else null
    /** The owner does not want to wait for the next try. */
    suspend fun retry() { refused.value = null; joined = 0; enter(); sync() }
    /** Why there is no answer when this phone has not been let in yet. */
    private val outside: No get() = if (!online.value) No("offline", t("No connection to the server.", "சர்வருடன் இணைப்பு இல்லை.")) else refused.value?.second ?: No("unpaired", if (memory.value.contact != null) t("Railcomet has lost the link to its server. It tries again by itself.", "Railcomet சர்வருடனான இணைப்பை இழந்தது. தானாக மீண்டும் முயலும்.") else t("Railcomet has not reached its server yet. It tries again by itself.", "Railcomet இன்னும் அதன் சர்வரை அடையவில்லை. தானாக மீண்டும் முயலும்."))
    /** The way to the server. A new phone is let in here by itself. [old] is a pass the server no longer takes. */
    suspend fun enter(old: Server? = null): Server? {
        if (old == null) server()?.let { return it }; if (!online.value || (Join.home == null && settings.value.server == null)) return null
        return joinLock.withLock {
            server()?.let { if (old == null || it.token != old.token || System.currentTimeMillis() - joined < rest) return@withLock it }
            if (refused.value?.let { System.currentTimeMillis() - it.first < rest / 2 } == true) return@withLock null
            when (val r = Join.go(app, settings.value.server)) {
                is No -> { refused.value = System.currentTimeMillis() to r; null }
                is Ok -> { refused.value = null; joined = System.currentTimeMillis(); val (base, pass) = r.kept.data; set { it.copy(server = base, token = pass) }; remember { it.copy(contact = Instant.now().toString(), say = null, registered = null, pushToken = null, tableAt = if (old == null) null else it.tableAt) }
                    scope.launch { Push.register(app); if (old == null) { fetchTimetable(true); fetchLocal(true); fillBooks(6) } }; server() }
            }
        }
    }
    /** Asks the server something. A pass that has run out is renewed once on the way. */
    suspend fun <T> reach(f: suspend (Server) -> Got<T>): Got<T> { val s = enter() ?: return outside; val r = f(s); return if (r is No && r.kind == "key") enter(s)?.let { f(it) } ?: outside else r }
    private suspend fun <T> ask(path: String, s: KSerializer<T>): Got<T> {
        val r = reach { it.get(path, s) }
        if (r is Ok) { val k = r.server?.let { Age.skew(it, Instant.now()) }; if (k != memory.value.skew) remember { it.copy(skew = k) } }
        return r
    }
    private val asked = HashMap<String, Pair<Long, Got<*>>>(); private val askLock = Mutex()
    /** Drops everything that came from a server the owner has left. */
    suspend fun forget() { askLock.withLock { asked.clear() }; books.clear(); items.clear("book"); health.value = null }
    /** The same question within [keep] seconds gets the same answer, which protects the free allowances. */
    @Suppress("UNCHECKED_CAST") private suspend fun <T> soon(path: String, s: KSerializer<T>, keep: Int): Got<T> {
        askLock.withLock { asked[path]?.let { (at, g) -> if (System.currentTimeMillis() - at < (if (g is Ok) keep else if ((g as? No)?.offline == true) 2 else 20) * 1000L) return g as Got<T> } }
        return ask(path, s).also { askLock.withLock { asked[path] = System.currentTimeMillis() to it; if (asked.size > 60) asked.clear() } }
    }

    /** [auto]: a look the app takes by itself. The server spreads those over the day and answers "paced" when it is too early for another one. */
    suspend fun live(no: String, start: LocalDate? = null, auto: Boolean = false): Got<Live> {
        val r = soon("/v1/live/$no" + listOfNotNull(start?.let { "date=$it" }, if (auto) "auto=1" else null, if (near(no, null)) "near=1" else null).joinToString("&").let { if (it.isEmpty()) it else "?$it" }, Live.serializer(), 60)
        if (r is Ok) { lives.value = lives.value + (no to r.kept); put("live", no, Kept.serializer(Live.serializer()), r.kept); heard(no, r.kept); take(listOfNotNull(LiveEvents.of(r.kept))); tracks(no, null) }; return r
    }
    /** From the phone first, then the server. A fetched timetable is kept so it works offline. */
    suspend fun schedule(no: String, renew: Boolean = false): Got<Train> {
        val had = tt.train(no)
        // The printed book is shown at once. A service's fuller and newer list replaces it as soon as it arrives.
        if (had != null && !renew && Timetable.edition(had) != null) { if (online.value && reachable && going.add(no)) scope.launch { try { full(no) } finally { going -= no } }; return Ok(Kept(had, source(had), Instant.EPOCH.toString())) }
        if (had != null && !renew) { val at = items.get("train", no)?.at; val days = if (had.src == "irctcdev") 1 else 30; if (at == null || System.currentTimeMillis() - at < days * 86_400_000L || !online.value || !reachable) return Ok(Kept(had, source(had), (at?.let { Instant.ofEpochMilli(it) } ?: Instant.EPOCH).toString())) }
        val r = full(no); if (had != null && !(r is Ok && r.kept.data.stops.size > 1)) return Ok(Kept(had, source(had), Instant.EPOCH.toString())); return r
    }
    private val going: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Every stop of a train, from the server, kept for use without internet. An alarm that was set by the printed times moves to the newer ones. */
    private suspend fun full(no: String): Got<Train> {
        val r = soon("/v1/schedule/$no", Train.serializer(), 3600); if (r is No && r.kind == "not_found") nobody(no, true); if (r !is Ok || r.kept.data.stops.size < 2) return r; nobody(no, false)
        if (needed(no, r.kept.data)) return r
        val book = tt.train(no) != null && thin(no); keepTrain(r.kept.data.copy(src = r.kept.source.id)); if (book) rearm(setOf(no)); return r
    }
    /** Remembers which train numbers no service knows any more. A new timetable gives many trains another number, and an alert for the old one would never come. */
    private suspend fun nobody(no: String, none: Boolean) { val had = memory.value.unknown; if (none != (no in had) || none) remember { m -> m.copy(unknown = if (none) (m.unknown + (no to now().ist().toLocalDate().toString())).entries.toList().takeLast(40).associate { it.toPair() } else m.unknown - no) } }
    /** A list without the station of an alarm that is set would silence that alarm, so the list it was set by stays until the journey is over. */
    private fun needed(no: String, new: Train?): Boolean { val had = tt.train(no) ?: return false; return trips.value.any { t -> t.train == no && t.on && !t.rang && listOf(t.from, t.to, t.plan.stop).any { had.index(it) >= 0 && (new == null || new.index(it) < 0) } } }
    private fun rearm(nos: Set<String>) { for (t in trips.value) if (t.train in nos && t.on && !t.rang && !t.tracking) Journeys.arm(app, t) }
    /** True when nothing is known about a train's stops, or only what the printed book says. */
    private fun thin(no: String) = tt.train(no)?.let { Timetable.edition(it) != null } ?: true
    suspend fun keepTrain(raw: Train) = keepTrains(listOf(raw))
    /** All in one step, so a file with hundreds of trains is added once and not hundreds of times. */
    suspend fun keepTrains(raw: List<Train>) = withContext(Dispatchers.Default) { val at = System.currentTimeMillis(); val l = raw.map { net.measured(it) }; trainLock.withLock { save(l, at); tt.plus(l) }; table.value++ }
    private val trainLock = Mutex()
    private suspend fun save(l: List<Train>, at: Long) { store(false) { items.put(l.map { Item("train", it.no, J.encodeToString(Train.serializer(), it), at) }) } }
    private val bookLock = Mutex()
    /** The printed timetable the owner keeps on their server. Every phone fetches it by itself, once a day at most, and drops it again when it is taken off the server. A fuller list from a service, or a file the owner added, always stays. */
    suspend fun fetchTimetable(now: Boolean = false) {
        ready.await(); if (!reachable || !online.value) return
        bookLock.withLock {
            enter() ?: return; val m = memory.value; val base = settings.value.server; val ago = instant(m.tableAt)?.let { Instant.now().epochSecond - it.epochSecond }; if (!now && ago != null && ago in 0 until 86_400) return
            val p = (ask("/v1/timetable?have=${m.table ?: ""}", Printed.serializer()) as? Ok)?.kept?.data ?: return; if (settings.value.server != base) return
            if (p.version != m.table) withContext(NonCancellable + Dispatchers.Default) {
                val new = p.trains.orEmpty().filter { usable(it) && Timetable.edition(it) != null }.map { net.measured(it) }; if (p.version != null && new.isEmpty()) return@withContext
                var late = false; var changed = emptySet<String>()
                trainLock.withLock {
                    val add = new.filter { thin(it.no) && !needed(it.no, it) }; changed = add.map { it.no }.toSet(); val old = tt.all.filter { Timetable.edition(it) != null }.map { it.no }.toSet() - changed; val drop = old.filter { n -> !needed(n, new.firstOrNull { it.no == n }) }.toSet(); late = drop.size < old.size
                    save(add, System.currentTimeMillis()); drop.chunked(400).forEach { items.drop("train", it) }; tt.swap(drop, add)
                }
                // If a set alarm still needs an old list, no version is noted, so the rest is done on a later day.
                table.value++; remember { it.copy(table = if (late) "" else p.version) }; rearm(changed)
            }
            remember { it.copy(tableAt = Instant.now().toString()) }
        }
    }
    private fun usable(x: Train) = x.stops.size > 1 && x.no.length in 4..5 && x.no.all(Char::isDigit)
    /** Reads the owner's own timetable file. Gives the number of trains, or null when it is not such a file; then nothing changes. */
    suspend fun addTimetable(text: String): Int? { val l = withContext(Dispatchers.Default) { runCatching { Timetable.parse(text) }.getOrNull() }?.filter(::usable); if (l.isNullOrEmpty()) return null; keepTrains(l); return l.size }
    fun source(x: Train) = when (x.src?.substringBefore(':')) { "railradar" -> Source("railradar", "RailRadar", Label.THIRD_PARTY); "railcore" -> Source("railcore", "RailCore", Label.THIRD_PARTY); "irctcdev" -> Source("irctcdev", "irctc.dev", Label.THIRD_PARTY); else -> Timetable.edition(x)?.let { Source("tag$it", "Trains at a Glance $it", Label.OFFICIAL) } ?: Source("import", t("Your own file", "உங்கள் கோப்பு"), Label.UNCONFIRMED) }
    suspend fun between(a: String, b: String, d: LocalDate): Got<Legs> { val key = "$a|$b|$d"; val r = soon("/v1/between?from=$a&to=$b&date=$d", Legs.serializer(), 3600); if (r is Ok) put("legs", key, Kept.serializer(Legs.serializer()), r.kept) else read("legs", key, Kept.serializer(Legs.serializer()))?.let { return Ok(it) }
        if (r !is Ok) { val own = tt.between(a, b, d); if (own.isNotEmpty()) return Ok(Kept(Legs(own.map { h -> Leg(h.train.no, h.train.name, h.train.type, a, b, h.depToday, h.depToday + h.minutes, h.train.days, h.train.classes) }), source(own[0].train), Instant.EPOCH.toString())) }; return r }
    suspend fun board(c: String, auto: Boolean = false, track: Boolean = false): Got<Board> { val r = soon("/v1/board/$c" + if (track) "?track=1" else listOfNotNull(if (auto) "auto=1" else null, if (near(null, c)) "near=1" else null).joinToString("&").let { if (it.isEmpty()) it else "?$it" }, Board.serializer(), 90); if (r is Ok) { put("board", c, Kept.serializer(Board.serializer()), r.kept); seenAt(c, r.kept.data); boards.value = boards.value + (c to r.kept); take(LiveEvents.of(r.kept, tt)); tracks(null, c) } else read("board", c, Kept.serializer(Board.serializer()))?.let { boards.value = boards.value + (c to it); if (!auto) return Ok(it) }; return r }
    /** The last board of each station that was looked at. */
    val boards = MutableStateFlow<Map<String, Kept<Board>>>(emptyMap())
    /** The platform of a train at one of its stops, from everything that is known. */
    fun track(x: Train, start: LocalDate, code: String, now: Instant = now()): Track? = Platforms.held(memory.value.tracks["${x.no}|$start|$code"], heardOf(x, start, code, now), now)
    private fun heardOf(x: Train, start: LocalDate, code: String, now: Instant): Track? = Platforms.of(x, start, code, lives.value[x.no], boards.value[code], now, source(x))
    /** Whoever is about to board hears at once when another platform is announced than the one that was known. */
    private suspend fun tracks(no: String?, station: String?) {
        val now = now()
        for ((t, start, c) in runs().distinct()) { if (c == null || (no != null && t != no) || (station != null && c != station)) continue; val x = tt.train(t) ?: continue; val s = statusOf(x, start, now); if (s.phase == Phase.OFF || s.phase == Phase.DONE) continue
            val due = s.expected(c) ?: x.stop(c)?.let { s.time(it) } ?: continue; if (due.epochSecond - now.epochSecond !in -600L..6 * 3600L) continue; val k = heardOf(x, start, c, now) ?: continue
            val key = "$t|$start|$c"; val had = memory.value.tracks[key]; val (new, was) = Platforms.moved(had, k); if (new == had) continue
            // The first announcement is told as well as every change. Nobody should have to look for it.
            if (new.said != null && new.said != had?.said) take(listOf(Platforms.event(x, start, c, was, k, stations.name(c), now))); noted(key) { o -> new.copy(tries = o?.tries ?: 0, tried = o?.tried) } }
    }
    private suspend fun noted(key: String, f: (Shown?) -> Shown) = remember { m -> m.copy(tracks = (m.tracks - key + (key to f(m.tracks[key]))).entries.toList().takeLast(12).associate { it.toPair() }) }
    /** Services that say when a platform is announced. RailRadar names only the usual one, so its board settles nothing here. */
    private val naming = setOf("railcore", "irctcdev"); private val standLock = Mutex()
    /** Asks the station for the platform of one journey when it is time for that, and gives the time of the next question. See [Platforms.next]. The alarm and the quarter-hourly look can come together; then the second one finds the question already asked. */
    suspend fun standAt(no: String, start: LocalDate, code: String, due: Instant): Instant? = standLock.withLock {
        val key = "$no|$start|$code"; fun next(): Instant? { val had = memory.value.tracks[key]; return Platforms.next(due, now(), had, listOfNotNull(instant(had?.tried), boards.value[code]?.takeIf { it.source.id in naming }?.time).maxOrNull()) }
        val at = next() ?: return@withLock null; if (now().isBefore(at)) return@withLock at; if (!online.value || !reachable) return@withLock now().plusSeconds(300)
        noted(key) { (it ?: Shown()).let { o -> o.copy(tries = o.tries + 1, tried = now().toString()) } }; kotlinx.coroutines.withTimeoutOrNull(12_000) { board(code, track = true) }; next()
    }
    /** Every journey of the owner in these days: the train, the day it leaves its first station, and where they board. */
    private fun runs(): List<Triple<String, LocalDate, String?>> { val day = now().ist().toLocalDate(); return trips.value.filter { it.on && !it.rang && !it.tracking }.map { Triple(it.train, LocalDate.parse(it.start), it.from) } + tickets.value.filter { !it.cancelled && it.complete && it.day != null }.map { Triple(it.train!!, startOf(it.train!!, it.from, it.day!!, it.dep), it.from) }.filter { it.second in day.minusDays(4)..day.plusDays(1) }.sortedBy { it.second } }
    /**
     * Whether a journey of the owner's own with this train, or from this station, starts within three hours or is on. For those hours the free requests are
     * saved: such a question is answered even when the share of the day is used up. Only "near" is said to the server, nothing about the journey.
     */
    internal fun near(no: String?, code: String?): Boolean { val now = now(); return runs().any { (t, start, c) -> if ((no != null && t != no) || (code != null && c != code)) return@any false; val x = tt.train(t) ?: return@any false; val s = statusOf(x, start, now)
        val left = ((c?.let { s.expected(it) ?: x.stop(it)?.let { q -> s.time(q) } } ?: s.time(x.stops.first()))?.epochSecond ?: return@any false) - now.epochSecond; s.phase != Phase.OFF && s.phase != Phase.DONE && left <= NEAR && (code == null || left > -900) } }
    private const val NEAR = 3 * 3600L
    fun standing(r: Rake, x: Train?, code: String?, mine: String?): Standing { val w = x?.let { route(it) }; return Rakes.at(r, x, code, mine) { c -> w?.bend(c) } }
    suspend fun coach(no: String): Got<Rake> { val r = soon("/v1/coach/$no" + if (near(no, null)) "?near=1" else "", Rake.serializer(), 1800); if (r is Ok) put("coach", no, Kept.serializer(Rake.serializer()), r.kept) else read("coach", no, Kept.serializer(Rake.serializer()))?.let { return Ok(it.copy(data = it.data.copy(confirmed = false))) }; return r }
    suspend fun seats(no: String, a: String, b: String, d: LocalDate, c: String, q: String) = soon("/v1/seats?train=$no&from=$a&to=$b&date=$d&class=$c&quota=$q", Seats.serializer(), 600)
    suspend fun fare(no: String, a: String, b: String, d: LocalDate, c: String, q: String) = soon("/v1/fare?train=$no&from=$a&to=$b&date=$d&class=$c&quota=$q", Fare.serializer(), 86_400)
    /** The road from here to a station, measured now, or as it usually is for being there at [till]. The place goes out rounded to about a hundred metres, and only after its owner has allowed it. Nobody keeps the answer: that is a rule of the service. */
    suspend fun way(p: Spotted, to: Station, till: Instant? = null): Got<Drive> { val r = { v: Double -> Math.round(v * 1000) / 1000.0 }; return reach { it.post("/v1/way", buildJsonObject { putJsonArray("from") { add(r(p.lat)); add(r(p.lon)) }; putJsonArray("to") { add(to.lat); add(to.lon) }; if (till != null) put("till", till.toString()) }, Drive.serializer()) } }
    /** The weather at a station. Only the station's place is sent. */
    suspend fun sky(s: Station): Got<Sky> = soon("/v1/sky?lat=%.2f&lon=%.2f".format(java.util.Locale.ROOT, s.lat, s.lon), Sky.serializer(), 3600)
    /** Never remembered here either, unless it belongs to a ticket the owner saved. [waiting]: somebody looks at the screen. Loko allows no other questions; the check after the chart goes to the server alone. */
    suspend fun pnr(p: String, waiting: Boolean = true): Got<Pnr> { val a = if (waiting) LokoLine.pnr(p) else null; if (a != null && !a.data.seatless) return Ok(a)
        // Confirmed, but without saying where: the other service may know the coach and the berth.
        val b = reach { it.post("/v1/pnr", buildJsonObject { put("pnr", p) }, Pnr.serializer()) }; return if (a == null || (b is Ok && !b.kept.data.seatless)) b else Ok(a) }
    /** Without a connection the last known list stays, and the page marks it as offline. */
    suspend fun checkHealth(): Got<Healths> { val r = ask("/v1/health", Healths.serializer()); if (!(r is No && r.offline && health.value is Ok)) health.value = r; return r }
    /** The answer takes a while. A ticket that was changed or deleted meanwhile stays that way. */
    suspend fun checkTicket(t: Ticket, waiting: Boolean = true): Got<Pnr> { val no = t.pnr ?: return No("bad_request", t("This ticket has no PNR.", "இந்த டிக்கெட்டில் PNR இல்லை.")); val r = pnr(no, waiting); if (r is Ok) changeTicket(t.id) { if (it.pnr == t.pnr) applied(it, r.kept) else it }; return r }
    fun applied(x: Ticket, k: Kept<Pnr>): Ticket = x.checked(k.data, k.at, k.source.name)

    fun route(x: Train): Route? = route(x.stops.map { it.c })
    fun route(codes: List<String>): Route? = synchronized(routes) { routes.getOrPut(codes.joinToString("|")) { net.route(codes) } }
    /** Where a timetable distance lies on the real track. */
    fun roadKm(x: Train, r: Route, km: Double): Double { val l = x.stops.mapNotNull { s -> s.km?.let { k -> r.km(s.c)?.let { k to it } } }; if (l.size < 2) return 0.0; val i = l.indexOfLast { it.first <= km }.coerceIn(0, l.size - 2); val (a, ra) = l[i]; val (b, rb) = l[i + 1]; return if (b <= a) ra else ra + (rb - ra) * ((km - a) / (b - a)).coerceIn(0.0, 1.0) }
    fun statusOf(x: Train, on: LocalDate? = null, now: Instant = now()): Status { val d = on ?: Status.run(x, now); return Status.of(x, d, lives.value[x.no], now, alerts.value.any { it.train == x.no && it.kind == Kind.CANCELLED && it.source.label != Label.UNCONFIRMED && it.state != AlertState.RESTORED && (d.toString() in it.dates) }) }

    /** Whether the railway's notices have taken a train off the board of a station: it is cancelled that day, or does not come as far as here. */
    fun gone(no: String, code: String, at: Instant?): Boolean = alerts.value.any { it.train == no } && Ahead.notices(alerts.value, tt.train(no) ?: Train(no, no), startOf(no, code, (at ?: now()).ist().toLocalDate()), code, tt).first

    // ---- What the owner cares about most right now
    data class Mine(val train: String, val start: LocalDate, val from: String?, val to: String?, val ticket: Ticket?, val trip: Trip?)
    /** The day the train leaves its first station, worked out from the day the owner boards. */
    fun startOf(no: String, from: String?, day: LocalDate, dep: String? = null): LocalDate = starts(no, from, day, dep) ?: day
    /** The same, but null when it cannot be known for certain. A train that is on its way for more than one day may have left the day before, and an alarm set for the wrong run would ring a day late. */
    fun starts(no: String?, from: String?, day: LocalDate, dep: String? = null): LocalDate? {
        val x = tt.train(no) ?: return null; x.stop(from ?: "")?.at?.let { return day.minusDays((it / 1440).toLong()) }; val a = x.stops.firstOrNull()?.at ?: return null; val z = x.stops.last().at ?: return null; if (z < 1440) return day
        // The time on the ticket often fits only one of the days.
        val m = dep?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] * 60 + it[1] } ?: return null; return (0..z / 1440).filter { it * 1440 + m in a..z }.singleOrNull()?.let { day.minusDays(it.toLong()) }
    }
    /** The ticket for this very run of a train. Without a day, the next one. Two tickets for the same train on two days are two journeys. */
    fun ticketOn(no: String?, start: String? = null, l: List<Ticket> = tickets.value): Ticket? { val mine = l.filter { it.train == no && !it.cancelled && it.day != null }.sortedBy { it.seat == null }; val old = now().ist().toLocalDate().minusDays(3)
        return if (start != null) mine.firstOrNull { startOf(no!!, it.from, it.day!!, it.dep).toString() == start } else mine.filter { !it.day!!.isBefore(old) }.minByOrNull { it.date!! } }
    /** What is really looked out for: the owner's own list, and by itself the very run of every ticket and every journey with an alarm. */
    fun watched(): List<Watch> {
        val out = ArrayList(watches.value); val old = now().ist().toLocalDate().minusDays(4); val late = settings.value.delayMin
        for (t in tickets.value) { val d = t.day ?: continue; if (t.cancelled || !t.complete || d.isBefore(old)) continue
            // As long as the first day is not certain, every day it can be counts.
            val days = starts(t.train, t.from, d, t.dep)?.let { listOf(it) } ?: (0L..(tt.train(t.train)?.stops?.lastOrNull()?.at ?: 0) / 1440).map { d.minusDays(it) }
            for (s in days) out += Watch("ticket:${t.id}:$s", WatchType.TRAIN, t.train, from = t.from, to = t.to, on = s.toString(), delayMin = late) }
        for (t in trips.value) if (t.on) out += Watch("trip:${t.id}", WatchType.TRAIN, t.train, from = t.from, to = t.plan.stop, on = t.start, delayMin = late); return out
    }
    fun mine(now: Instant = now()): Mine? {
        val today = now.ist().toLocalDate(); val l = ArrayList<Pair<Instant, Mine>>()
        fun add(m: Mine) { val x = tt.train(m.train); val zero = m.start.atStartOfDay(IST).toInstant(); val leave = x?.stop(m.from ?: "")?.at?.let { zero.plusSeconds(it * 60L) } ?: zero; val end = (x?.stop(m.to ?: "")?.arr ?: x?.stops?.lastOrNull()?.arr)?.let { zero.plusSeconds((it + (lives.value[m.train]?.data?.delayMin ?: 0) + 90) * 60L) } ?: m.start.plusDays(1).atStartOfDay(IST).toInstant(); if (end.isAfter(now)) l += leave to m }
        for (t in trips.value) add(Mine(t.train, LocalDate.parse(t.start), t.from, t.to, ticketOn(t.train, t.start), t))
        for (t in tickets.value) if (!t.cancelled && t.complete && t.day != null) { val s = startOf(t.train!!, t.from, t.day!!, t.dep); if (l.none { it.second.train == t.train && it.second.start == s }) add(Mine(t.train!!, s, t.from, t.to, t, null)) }
        l.minByOrNull { it.first }?.let { return it.second }
        val w = watches.value.filter { it.type == WatchType.TRAIN && !it.muted }.sortedByDescending { it.pinned }.firstOrNull { tt.train(it.train) != null } ?: return null; val x = tt.train(w.train)!!; return Mine(x.no, Status.run(x, now).let { if (it.isBefore(today.minusDays(4))) today else it }, x.stops.first().c, x.stops.last().c, null, null)
    }
    /** A train between two stations, with its full timetable if the phone has it. */
    data class Ride(val leg: Leg, val train: Train, val start: LocalDate)
    fun rides(l: Legs, day: LocalDate): List<Ride> = l.trains.map { g -> val x = tt.train(g.no, day)?.takeIf { it.index(g.from) in 0 until it.index(g.to) }; if (x != null) Ride(g, x, day.minusDays(((x.stop(g.from)?.at ?: 0) / 1440).toLong())) else Ride(g, Train(g.no, g.name, g.type ?: "OTH", null, g.classes ?: emptyList(), src = "leg", stops = listOf(Stop(g.from, null, g.dep, 0.0), Stop(g.to, g.arr, null, route(listOf(g.from, g.to))?.length ?: 1.0))), day) }.sortedBy { it.leg.dep ?: 9999 }

    // ---- Alerts
    private val syncLock = Mutex(); val busy = MutableStateFlow(false)
    private fun engine() = AlertEngine(Matcher(tt) { no -> books.values.firstNotNullOfOrNull { it.legs[no] }?.let { g -> stub(g) } }, stations) { tt.train(it)?.name ?: books.values.firstNotNullOfOrNull { b -> b.legs[it] }?.name }
    private fun stub(g: Leg) = Train(g.no, g.name, g.type ?: "OTH", null, g.classes ?: emptyList(), src = "leg", stops = listOf(Stop(g.from, null, g.dep, 0.0), Stop(g.to, g.arr, null, null)))

    // ---- The trains on the watched routes and stations
    private val books = java.util.concurrent.ConcurrentHashMap<String, Book>()
    private fun key(w: Watch) = if (w.type == WatchType.ROUTE) "${w.from}|${w.to}" else w.station!!
    /** Trains no service could answer for, so the others get their turn. Tried again when the app next starts. */
    private val tried: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** Learns, a little at a time, every train on each watched route and its full timetable. Lists are asked for again after a week. */
    suspend fun fillBooks(limit: Int = 4) {
        ready.await(); if (!reachable || !online.value) return; var left = limit; val now = Instant.now(); val today = now().ist().toLocalDate()
        for (w in watches.value.filter { !it.muted && it.type == WatchType.ROUTE && it.from != null && it.to != null }.sortedByDescending { it.pinned }) for (n in 0L..6L) {
            if (left <= 0) break; val d = today.plusDays(n); val slot = d.dayOfWeek.name; val had = books[key(w)] ?: Book(); if ((instant(had.asked[slot])?.let { now.epochSecond - it.epochSecond } ?: Long.MAX_VALUE) < 7 * 86_400) continue
            left--; val r = ask("/v1/between?from=${w.from}&to=${w.to}&date=$d", Legs.serializer()); if (r !is Ok) return; val old = now.minusSeconds(15 * 86_400L).toString(); val seen = had.seen.filterValues { it > old } + r.kept.data.trains.associate { it.no to now.toString() }
            val b = Book((had.legs + r.kept.data.trains.associateBy { it.no }).filterKeys { it in seen }, seen, had.asked + (slot to now.toString())); books[key(w)] = b; put("book", key(w), Book.serializer(), b)
        }
        for (no in books.values.flatMap { it.legs.keys }.distinct().filter { thin(it) && it !in tried }) { if (left-- <= 0) break; val r = full(no); if (r is No && r.kind !in setOf("not_found", "bad_data")) break; if (thin(no)) tried += no; if (r is No) break }
    }
    /** Every train seen on a station's board is remembered for that station. */
    private suspend fun seenAt(c: String, b: Board) { if (watches.value.none { it.type == WatchType.STATION && it.station == c }) return; val now = Instant.now().toString(); val had = books[c] ?: Book(); val n = had.copy(seen = had.seen + b.rows.associate { it.trainNo to now }); books[c] = n; put("book", c, Book.serializer(), n) }
    /** The trips that are on use the newest known lateness for their timetable alarm. */
    private suspend fun heard(no: String, k: Kept<Live>) { val l = k.data; val at = (instant(l.reportedAt)?.takeIf { it.isBefore(k.time) } ?: k.time).toString(); for (t in trips.value) if (t.train == no && t.on && !t.rang && !t.tracking && (l.startDate == null || l.startDate == t.start) && l.delayMin != null) changeTrip(t.id) { if (it.tracking) it else it.copy(delay = l.delayMin!!.coerceAtLeast(0), delayAt = at) }?.let { Journeys.arm(app, it) } }
    /** Reads the railway's own words: the server passes them on untouched. */
    private val notices by lazy { NoticeParser(stations) }
    /** Fetches what is new and tells the owner about what matters. Safe to call at any time and from anywhere. */
    suspend fun sync(why: String = "app"): Got<EventPage> {
        ready.await(); if (!reachable) return outside; busy.value = true
        try { return syncLock.withLock {
            val round = fresh.get(); var c = memory.value.cursor; var last: Got<EventPage>; var rounds = 0; val all = ArrayList<RailEvent>()
            do { last = ask("/v1/events" + (c?.let { "?since=$it" } ?: ""), EventPage.serializer()); val p = (last as? Ok)?.kept?.data; if (p != null) { all += p.events.flatMap { words(it) }; c = p.cursor; remember { it.copy(contact = Instant.now().toString(), say = null) } } else remember { it.copy(say = (last as No).say) } } while (p != null && p.events.size >= 200 && ++rounds < 20)
            // Marked as read only after the alerts are out. If Android stops the app before that, the same notices come again.
            weigh(all) { remember { if (fresh.get() == round) it.copy(cursor = c) else it } }; pulse(last); last
        }.also { if (why == "app") scope.launch { look() } else look() } } finally { busy.value = false }
    }

    // ---- What stands only in the pictures of a post
    /** A post whose picture is still to be read. */
    @Serializable private data class Unseen(val e: RailEvent, val tries: Int = 0)
    private val lookLock = Mutex(); private val reader by lazy { PictureReader(stations) }
    /** What a notice says in words. One with a picture that may say more is first written down, and [look] tells it together with its picture. */
    private suspend fun words(e: RailEvent): List<RailEvent> {
        if (!notices.wants(e)) return notices.read(e); val s = read("seen", e.id, Gleaned.serializer()); if (s != null || e.at.isBefore(now().minusSeconds(10 * 86_400L))) return notices.read(e, s)
        if (items.get("unseen", e.id) == null) put("unseen", e.id, Unseen.serializer(), Unseen(e)); return emptyList()
    }
    /**
     * Reads the pictures that are still waiting, the newest first, on this phone. Nobody waits longer than [limit] ms for an alert: after that
     * the words are told alone and the picture follows. What was read is kept, so a phone that stops the app in the middle goes on where it was.
     */
    suspend fun look(limit: Long = 40_000) {
        ready.await(); if (!lookLock.tryLock()) return; var more = false
        try {
            val end = System.currentTimeMillis() + limit; val done = HashSet<String>(); val out = ArrayList<RailEvent>(); val after = ArrayList<suspend () -> Unit>()
            while (true) {
                val x = list("unseen", Unseen.serializer()).filter { it.e.id !in done }.maxByOrNull { it.e.at } ?: break; done += x.e.id; val late = System.currentTimeMillis() > end; val r = if (late) null else seen(x.e); val s = (r as? Ok)?.kept?.data
                if (s != null) put("seen", x.e.id, Gleaned.serializer(), s); out += notices.read(x.e, s); val no = r as? No
                if (s != null || no?.kind == "not_found" || x.tries >= 5 || x.e.at.isBefore(now().minusSeconds(3 * 86_400L))) after += { items.drop("unseen", x.e.id) } else { if (late) more = true; if (no != null && !no.offline) after += { put("unseen", x.e.id, Unseen.serializer(), x.copy(tries = x.tries + 1)) } }
            }
            if (out.isNotEmpty()) syncLock.withLock { weigh(out) { after.forEach { it() }; items.older("seen", System.currentTimeMillis() - 60L * 86_400_000) } }
        } finally { lookLock.unlock() }
        if (more) scope.launch { look(120_000) }
    }
    private suspend fun seen(e: RailEvent): Got<Gleaned> {
        val all = ArrayList<List<List<Ink>>>(); for (i in e.pics.indices) { val r = picture("${e.id}/$i"); if (r is No) { if (r.kind == "not_found") continue; return r }
            all += Scan.looks(app, (r as Ok).kept.data) { l -> (l.size == 2 && l.none { q -> q.any { w -> Regex("\\d{5}").containsMatchIn(w.s) } }) || (l.size > 1 && reader.read(listOf(l), e.at, NoticeParser.numbers(e.original)).enough) } ?: return No("bad_data", "") }
        return if (all.isEmpty()) No("not_found", "") else Ok(Kept(reader.read(all, e.at, NoticeParser.numbers(e.original)), e.source, Instant.now().toString()), null)
    }
    /** A picture of a post: from this phone, or from the server. X never learns who looks at it. */
    suspend fun picture(p: String): Got<ByteArray> {
        if (!Regex("[A-Za-z0-9-]{1,80}/[0-3]").matches(p)) return No("not_found", ""); val f = File(File(app.cacheDir, "pics").apply { mkdirs() }, p.replace('/', '-'))
        withContext(Dispatchers.IO) { runCatching { f.takeIf { it.length() > 0 }?.readBytes() }.getOrNull() }?.let { return Ok(Kept(it, Source("server", "", Label.THIRD_PARTY), Instant.now().toString()), null) }
        val r = reach { it.picture("/v1/pic/$p") }; if (r is Ok) withContext(Dispatchers.IO) { runCatching { val n = File(f.path + ".new"); n.writeBytes(r.kept.data); n.renameTo(f); f.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(30)?.forEach { it.delete() } } }; return r
    }
    /** The first start of a version that reads pictures: the posts of the last days are gone through once more. */
    suspend fun firstPictures() { ready.await(); if (memory.value.pictured) return; if (memory.value.cursor != null) lookAgain(); remember { it.copy(pictured = true) } }
    /** The phone watches the server too. What says nothing about the server, such as no internet or a wrong date, changes nothing. */
    private suspend fun pulse(r: Got<EventPage>) {
        val f = when (r) { is Ok -> Watchman.judge(r.kept.data.looked, r.kept.data.posts, r.server ?: now()); is No -> when (r.kind) { "quota" -> Fault.SPENT; "offline", "down", "bad_data" -> if (online.value && Join.internet()) Fault.SILENT else return; else -> return } }
        val had = memory.value.pulse; val (p, say) = Watchman.next(had, f, now()); if (p != had) remember { it.copy(pulse = p) }; Notify.pulse(app, say, p)
    }
    /** The quarter-hourly look notes that it ran. When it could not for half a day although the phone was on, the phone had stopped the app. */
    suspend fun beat() { val m = memory.value; val now = Instant.now(); val h = instant(m.beat)?.let { minOf(now.epochSecond - it.epochSecond, android.os.SystemClock.elapsedRealtime() / 1000) / 3600 } ?: 0; remember { it.copy(beat = now.toString(), cut = if (h >= 8) h else it.cut) } }
    /** Raises alerts. A notice about a train whose stops could not be asked for just now is kept, and tried again next time. */
    private suspend fun weigh(new: List<RailEvent>, done: suspend () -> Unit = {}) {
        val kept = list("later", RailEvent.serializer()); val all = (new + kept).distinctBy { it.id }; val missing = needTrains(all)
        withContext(NonCancellable) { tell(all); val old = now().minusSeconds(3 * 86_400L); val wait = all.filter { it.trainNo in missing && it.at.isAfter(old) }; wait.forEach { put("later", it.id, RailEvent.serializer(), it) }; kept.filter { it !in wait }.forEach { items.drop("later", it.id) }; done() }
    }
    /** Lateness or a cancellation learnt from a live answer goes through the same rules as a notice. */
    private suspend fun take(e: List<RailEvent>) { if (e.isNotEmpty()) syncLock.withLock { withContext(NonCancellable) { tell(e) } } }
    /** Station and route watches need a train's stops. Only trains known to use a watched place, or named after one, are looked up. */
    private suspend fun needTrains(e: List<RailEvent>): Set<String> {
        val w = watches.value.filter { !it.muted }; val want = watched().filter { !it.muted }.mapNotNull { it.train }.toSet() + books.values.flatMap { it.legs.keys + it.seen.keys }; val names = w.flatMap { listOfNotNull(it.station, it.from, it.to) }.mapNotNull { stations.mark(it) }.toSet()
        val nos = e.filter { it.trainNo != null && thin(it.trainNo!!) && it.days.let { d -> d.isEmpty() || d.any { x -> !x.isBefore(now().ist().toLocalDate().minusDays(1)) } } && (it.trainNo in want || Fuzzy.sound(it.trainName.orEmpty() + " " + it.original).let { s -> names.any { n -> n in s } }) }.map { it.trainNo!! }.distinct().sortedBy { if (it in want) 0 else 1 }
        // In a cyclone a hundred trains can be cancelled at once. Ten are asked about each time; the others wait their turn and are not lost. A train no service knows is not asked for again.
        val wait = LinkedHashSet<String>(); for ((i, no) in nos.withIndex()) { if (i >= 10) { wait += nos.drop(i); break }; val r = full(no); if (r is No && r.kind !in setOf("not_found", "bad_data")) { wait += nos.drop(i); break } }; return wait
    }
    private suspend fun tell(events: List<RailEvent>) {
        if (events.isEmpty()) return; val shown = list("news", NewsItem.serializer()).filter { it.official }.toMutableList(); for (n in events.mapNotNull { News.original(it) }) if (shown.none { it.id != n.id && News.twin(it, n) }) { shown += n; put("news", n.id, NewsItem.serializer(), n) }; val eng = engine(); val known = LinkedHashMap(list("alert", Alert.serializer()).associateBy { it.key } + homeless); val out = ArrayList<Decision>(); val now = now(); val all = watched(); val redo = LinkedHashSet<String>(); val off = LinkedHashSet<Int>()
        for (e in events.filter { it.parsed }.sortedBy { it.at }) { val d = eng.decide(e, all, known.values, now, settings.value.quiet) ?: continue
            // An alert can lose some of its days to a newer word, or all of them.
            for (k in d.gone) { known.remove(k)?.let { off += it.notif }; homeless.remove(k); items.drop("alert", k); out.removeAll { it.alert.key == k } }; for (a in d.rest) { known[a.key] = a; keepAlert(a); redo += a.key; val i = out.indexOfFirst { it.alert.key == a.key }; if (i >= 0) out[i] = out[i].copy(alert = a) }; if (d.fresh) redo += d.alert.key
            known[d.alert.key] = d.alert; keepAlert(d.alert); val was = out.firstOrNull { it.alert.key == d.alert.key }; if (was != null) out -= was; out += if (was == null) d else d.copy(notify = d.notify || was.notify, sound = d.sound || was.sound) }
        renew("alert", Alert.serializer(), alerts); val (special, news) = out.filter { it.notify }.partition { it.alert.kind == Kind.SPECIAL }; val sum = eng.summary(news)
        off -= known.values.map { it.notif }.toSet(); off.forEach { Notify.cancel(app, it) }
        if (sum != null) Notify.summary(app, sum, news) else news.forEach { Notify.alert(app, it) }
        // What is still on the lock screen must not go on saying something that is no longer true.
        Specials.hear(app, special.map { it.alert }); Specials.know(app, out.filter { !it.notify && it.alert.kind == Kind.SPECIAL }.map { it.alert }); val said = (news + special).map { it.alert.key }.toSet(); val (sp, rest) = redo.filter { it !in said }.partition { known[it]?.kind == Kind.SPECIAL }; if (sp.isNotEmpty()) Specials.redo(app, sp); for (k in rest) known[k]?.let { Notify.again(app, it) }
        items.older("alert", System.currentTimeMillis() - 60L * 86_400_000)
        // A train that is cancelled or leaves later changes when to set off.
        if (known.values.any { a -> tickets.value.any { it.train == a.train } }) scope.launch { Planner.look(app) }
    }
    /** A public post of Southern Railway's General Manager, as the X app showed it. Read with the same strict rules as a press notice. It comes only once, so it is written down before anything else. */
    suspend fun post(text: String, at: Instant) { ready.await(); val e = notices.read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), text.trim(), Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL, "https://x.com/GMSRailway"), at, Instant.now(), parsed = false)); e.forEach { put("later", it.id, RailEvent.serializer(), it) }; syncLock.withLock { weigh(emptyList()) } }
    /** Alerts about special trains that an older version misread are put right from their own words, silently. */
    suspend fun mend() { ready.await(); syncLock.withLock { val l = savedAlerts().filter { it.kind == Kind.SPECIAL && it.name?.let(NoticeParser::fit) == false }; if (l.isEmpty()) return; val eng = engine(); for (a in l) keepAlert(eng.mend(a, notices)); renew("alert", Alert.serializer(), alerts) } }
    suspend fun readAll() { for (a in alerts.value.filter { !it.read }) items.get("alert", a.key)?.let { i -> items.put(i.copy(json = J.encodeToString(Alert.serializer(), a.copy(read = true)))) } }
    /** News comes straight to the phone and is always marked unconfirmed. */
    suspend fun fetchNews(force: Boolean = false) {
        if (!settings.value.news || !online.value) return; val last = instant(memory.value.newsAt); if (!force && last != null && Instant.now().epochSecond - last.epochSecond < 1500) return
        val got = Papers.fetch() ?: return; remember { it.copy(newsAt = Instant.now().toString()) }; val had = news.value; val add = ArrayList<NewsItem>()
        for (n in got) { if (had.any { it.id == n.id } || (had + add).any { News.same(it.title, n.title) }) continue; if (News.isLocal(n.title)) add += n }
        val week = Instant.now().minusSeconds(3 * 86_400); take(add.filter { News.isSpecial(it.title) && (instant(it.at) ?: Instant.EPOCH).isAfter(week) }.map { News.event(it) }); for (n in add) put("news", n.id, NewsItem.serializer(), n); items.older("news", System.currentTimeMillis() - 21L * 86_400_000)
    }

    // ---- Watched trains, checked from the phone within the free allowance
    /** Only a brake for the case that something goes wrong. The server knows what the free services still give, and spreads it over the day. */
    const val AUTO = 100
    /** Asks about the most important watched trains that are due now. Returns how many questions it used. */
    suspend fun checkWatched(limit: Int = 2): Int {
        ready.await(); if (!reachable || !online.value) return 0; val today = now().ist().toLocalDate().toString(); if (memory.value.autoDay != today) remember { it.copy(autoDay = today, autoUsed = 0, dry = false) }
        var used = 0; val now = now(); fun old(at: String?) = (instant(at)?.let { now.epochSecond - it.epochSecond } ?: Long.MAX_VALUE) > 40 * 60
        val done = HashSet<String>()
        // A journey that is on comes first: its alarm depends on the lateness. Then the platform: this is only the net below the exact alarms of [Planner].
        for ((no, start, c) in runs().distinct()) { if (used >= limit || memory.value.autoUsed + used >= AUTO) break; val x = tt.train(no) ?: continue; val s = statusOf(x, start, now); val due = c?.let { s.expected(it) ?: x.stop(it)?.let { q -> s.time(q) } } ?: continue
            if (s.phase != Phase.OFF && s.phase != Phase.DONE) { val key = "$no|$start|$c"; val had = memory.value.tracks[key]?.tries ?: 0; standAt(no, start, c, due); if ((memory.value.tracks[key]?.tries ?: 0) > had) { done.add(c); used++ } } }
        for ((no, start) in runs().map { it.first to it.second }.distinct()) { if (used >= limit || memory.value.autoUsed + used >= AUTO) break; val x = tt.train(no) ?: continue; val s = statusOf(x, start, now); val leave = s.time(x.stops.first())?.let { (it.epochSecond - now.epochSecond) / 60 } ?: 0; if ((s.phase == Phase.ON || (s.phase == Phase.WAIT && leave in 0..90)) && old(lives.value[x.no]?.at) && done.add(x.no)) { live(x.no, s.start); used++ } }
        // Whatever is only watched uses what the free services can spare. "Paced" means a little later; only "quota" means that there is nothing left.
        var enough = false; suspend fun said(r: Got<*>) { val k = (r as? No)?.kind; if (k != "paced") used++; if (k == "paced" || k == "quota") enough = true; val dry = if (k == "quota") true else if (r is Ok) false else memory.value.dry; if (dry != memory.value.dry) remember { it.copy(dry = dry) } }
        for (w in watches.value.filter { !it.muted && it.type != WatchType.SPECIALS }.sortedByDescending { it.pinned }) {
            if (used >= limit || memory.value.autoUsed + used >= AUTO || enough) break
            if (w.type == WatchType.TRAIN) { if (memory.value.unknown[w.train] == today) continue; val x = tt.train(w.train) ?: (schedule(w.train!!) as? Ok)?.kept?.data ?: continue; val s = statusOf(x, null, now); val leave = s.time(x.stops.first())?.let { (it.epochSecond - now.epochSecond) / 60 } ?: 0; if ((s.phase == Phase.ON || (s.phase == Phase.WAIT && leave in 0..90)) && old(lives.value[x.no]?.at) && done.add(x.no)) said(live(x.no, s.start, true)) }
            else { val c = (if (w.type == WatchType.ROUTE) w.from else w.station) ?: continue; val h = now.ist().hour; if (h in 4..23 && done.add(c) && old(items.get("board", c)?.let { Instant.ofEpochMilli(it.at).toString() })) said(board(c, true)) }
        }
        if (used > 0) remember { it.copy(autoUsed = it.autoUsed + used) }; return used
    }

    // ---- The backup file
    @Serializable private data class Pack(val items: List<Triple<String, String, String>>, val files: Map<String, String>)
    /** One thing of the app's own bookkeeping. */
    suspend fun <T> saved(id: String, s: KSerializer<T>): T? = read("set", id, s)
    /** When something was last changed that a copy should not miss. */
    suspend fun changed(): Long = listOf("watch", "ticket", "paper", "trip").maxOf { k -> items.all(k).firstOrNull()?.at ?: 0 }
    suspend fun backup(pw: CharArray, withPapers: Boolean = true, random: Boolean = false): ByteArray = withContext(Dispatchers.Default) { val l = listOfNotNull("watch", "ticket", if (withPapers) "paper" else null, "trip", "recent", "mast", "train").flatMap { k -> items.all(k).map { Triple(it.kind, it.id, it.json) } } + Triple("set", "settings", J.encodeToString(Settings.serializer(), settings.value.copy(phone = "", server = null, token = null)))
        val files = (tickets.value.mapNotNull { it.pdf } + if (withPapers) papers.value.map { it.id } else emptyList()).distinct().mapNotNull { id -> Vault.load(app, id)?.let { id to android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) } }.toMap(); Vault.pack(J.encodeToString(Pack.serializer(), Pack(l, files)).toByteArray(), pw, random) }
    /** The owner knows that saved data was given up. */
    suspend fun heard() { Db.lost = false; remember { it.copy(lost = false) }; app.getSystemService(android.app.NotificationManager::class.java).cancel(io.github.vikramma27.railcomet.alerts.Notify.HEALTH) }
    /** Null means the password is wrong or the file is damaged; nothing is changed then. */
    suspend fun restore(file: ByteArray, pw: CharArray): Int? = withContext(Dispatchers.Default) {
        val p = Vault.unpack(file, pw)?.let { runCatching { J.decodeFromString(Pack.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull() } ?: return@withContext null
        p.files.forEach { (id, b) -> if (id.matches(Regex("[A-Za-z0-9-]{1,80}"))) Vault.save(app, id, android.util.Base64.decode(b, android.util.Base64.NO_WRAP)) }
        val allowed = setOf("watch", "ticket", "paper", "trip", "recent", "mast", "train"); val now = System.currentTimeMillis(); val had = setOf("trip", "train", "mast").associateWith { k -> items.all(k).map { it.id }.toSet() }
        // What this phone knows may be newer than the file: a chart that came yesterday, a journey under way, a fuller list of stops. The file only fills in what is missing.
        items.put(p.items.filter { it.first in allowed && it.first != "ticket" && it.second !in had[it.first].orEmpty() }.mapNotNull { (k, id, json) -> if (k != "trip") Item(k, id, json, now) else decode(Trip.serializer(), json)?.let { Item(k, id, J.encodeToString(Trip.serializer(), it.copy(tracking = false)), now) } })
        withTickets { l -> for (x in p.items.filter { it.first == "ticket" }.mapNotNull { decode(Ticket.serializer(), it.third) }) { val mine = l.firstOrNull { it.id == x.id || (x.pnr != null && it.pnr == x.pnr) }; val n = if (mine == null) x else TicketReader.merge(x, mine).copy(id = mine.id, pdf = mine.pdf ?: x.pdf); put("ticket", n.id, Ticket.serializer(), n) } }
        p.items.firstOrNull { it.first == "set" }?.let { s -> decode(Settings.serializer(), s.third)?.let { n -> set { o -> n.copy(phone = o.phone, server = o.server, token = o.token, welcomed = true, autostart = o.autostart) } } }; tt.plus(list("train", Train.serializer())); table.value++; heard(); renew("watch", Watch.serializer(), watches); renew("ticket", Ticket.serializer(), tickets); renew("trip", Trip.serializer(), trips); Push.start(app)
        // The alarms of the journeys in the file are set on this phone too, and every notice is read again for them.
        Journeys.rearm(app); scope.launch { again() }; p.items.size
    }
}
