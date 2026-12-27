package io.github.vikramma27.railcomet.data

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network as Link
import android.net.NetworkCapabilities
import android.util.Log
import io.github.vikramma27.railcomet.alerts.Notify
import io.github.vikramma27.railcomet.alerts.Push
import io.github.vikramma27.railcomet.widget.NextTrain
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import railcomet.core.*
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Serializable data class Settings(
    val tamil: Boolean = false, val theme: String = "auto", val calm: Boolean = false, val quiet: Quiet = Quiet(), val delayMin: Int = 10, val news: Boolean = true, val welcomed: Boolean = false, /** The page where some phones let an app start by itself was opened. Android cannot say whether it was switched on. */ val autostart: Boolean = false,
    val alarmKm: Double = 30.0, val alarmMin: Int = 25, val towers: Boolean = true, val server: String? = null, val token: String? = null, val phone: String = UUID.randomUUID().toString(),
)
/** What the app remembers about its own work. */
@Serializable data class Memory(
    val cursor: String? = null, /** The day the owner was last told that a source needs them. */ val care: String? = null, val contact: String? = null, val push: String? = null, val pushToken: String? = null, val registered: String? = null, val testAt: String? = null, val skew: Long? = null,
    val autoDay: String? = null, val autoUsed: Int = 0, val autoFull: Boolean = false, /** What this phone listens to for news, when it is not sent messages of its own. */ val topic: String? = null, val newsAt: String? = null, val say: String? = null, val firebase: FirebaseConfig? = null, val fresh: Boolean = true,
    /** The edition of the private timetable on this phone, and when the server was last asked about it. */ val table: String? = null, val tableAt: String? = null,
    /** When a booking message last became a ticket, and when a post by the railway was last read. */ val smsAt: String? = null, val postAt: String? = null,
    /** Saved data had to be given up. Kept until the owner has read it, because it may happen while nobody is looking. */ val lost: Boolean = false,
    /** The day the map last fell from the sky to the owner's train, which it does once on a day of travel. */ val shown: String? = null,
)
@Serializable data class Trip(val id: String, val train: String, val start: String, val from: String, val to: String, val plan: AlarmPlan, val on: Boolean = true, val delay: Int = 0, val lastKm: Double? = null, val lastAt: String? = null, val guide: Guide = Guide.TIMETABLE, val rang: Boolean = false, val coach: String? = null, val tracking: Boolean = false)
@Serializable data class Paper(val id: String, val name: String, val mime: String, val size: Long, val addedAt: String)
/** Which trains use a watched route or station, so a notice about any of them is recognised. */
@Serializable data class Book(val legs: Map<String, Leg> = emptyMap(), val seen: Map<String, String> = emptyMap(), val asked: Map<String, String> = emptyMap())
@Serializable data class Recent(val kind: String, val id: String, val title: String, val sub: String = "")

/** The one place the screens, the background work and the widget get facts from. */
object Repo {
    lateinit var app: Application; private set
    lateinit var db: Db; private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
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
    private val routes = HashMap<String, Route?>()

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
            city = asset("rail/suburban.json")?.let { J.decodeFromString(City.serializer(), it) } ?: City(); metro = asset("rail/metro.json")?.let { J.decodeFromString(City.serializer(), it) } ?: City()
            lives.value = list("live", Kept.serializer(Live.serializer())).associateBy { it.data.trainNo }; items.all("book").forEach { i -> decode(Book.serializer(), i.json)?.let { books[i.id] = it } }
            if (memory.value.fresh) {
                put("watch", "w-down", Watch.serializer(), Watch("w-down", WatchType.ROUTE, from = "MS", to = "MDU", pinned = true)); put("watch", "w-up", Watch.serializer(), Watch("w-up", WatchType.ROUTE, from = "MDU", to = "MS", pinned = true)); put("watch", "w-special", Watch.serializer(), Watch("w-special", WatchType.SPECIALS))
                remember { it.copy(fresh = false) }
            }
            watch("watch", Watch.serializer(), watches); watch("alert", Alert.serializer(), alerts); watch("ticket", Ticket.serializer(), tickets); watch("paper", Paper.serializer(), papers); watch("trip", Trip.serializer(), trips); watch("recent", Recent.serializer(), recents); watch("news", NewsItem.serializer(), news)
            renew("watch", Watch.serializer(), watches); renew("alert", Alert.serializer(), alerts); renew("ticket", Ticket.serializer(), tickets); renew("trip", Trip.serializer(), trips)
            if (Db.lost) { remember { it.copy(lost = true) }; io.github.vikramma27.railcomet.alerts.Notify.lost(a) }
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
    private suspend fun <T> write(kind: String, id: String, s: KSerializer<T>, v: T) = items.put(Item(kind, id, J.encodeToString(s, v), System.currentTimeMillis()))
    private suspend fun <T> list(kind: String, s: KSerializer<T>): List<T> = items.all(kind).mapNotNull { decode(s, it.json) }
    private val turns = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    /** Reads a list for the screen again. Only one reading at a time, so an older one never replaces a newer one: a storm of notices does not flicker, and a station that was just changed does not come back for a moment. */
    private suspend fun <T> renew(kind: String, s: KSerializer<T>, to: MutableStateFlow<List<T>>) = turns.getOrPut(kind) { Mutex() }.withLock { to.value = list(kind, s) }
    private fun <T> watch(kind: String, s: KSerializer<T>, to: MutableStateFlow<List<T>>) { scope.launch { items.flow(kind).collect { renew(kind, s, to); if (kind == "trip" || kind == "watch") scope.launch { NextTrain.refresh(app) } } } }
    suspend fun <T> put(kind: String, id: String, s: KSerializer<T>, v: T) = write(kind, id, s, v)
    suspend fun drop(kind: String, id: String) = items.drop(kind, id)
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
    suspend fun saveTicket(t: Ticket) = put("ticket", t.id, Ticket.serializer(), t)
    suspend fun saveWatch(w: Watch) { put("watch", w.id, Watch.serializer(), w); renew("watch", Watch.serializer(), watches); scope.launch { fillBooks(); lookAgain(); sync() } }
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
    private val joinLock = Mutex(); @Volatile private var joined = 0L; @Volatile private var refused: Pair<Long, No>? = null
    /** A pass is asked for at most this often. The phone tests do not wait. */
    @Volatile var rest = 30_000L
    /** Why this phone has not been let in. Null while it is in, or while the first try is still on its way. */
    fun shut(): No? = if (server() != null) null else if (!online.value || refused != null || !reachable) outside else null
    /** The owner does not want to wait for the next try. */
    suspend fun retry() { refused = null; joined = 0; enter(); sync() }
    /** Why there is no answer when this phone has not been let in yet. */
    private val outside: No get() = if (!online.value) No("offline", t("No connection to the server.", "சர்வருடன் இணைப்பு இல்லை.")) else refused?.second ?: No("unpaired", t("Railcomet has not reached its server yet. It tries again by itself.", "Railcomet இன்னும் அதன் சர்வரை அடையவில்லை. தானாக மீண்டும் முயலும்."))
    /** The way to the server. A new phone is let in here by itself. [old] is a pass the server no longer takes. */
    suspend fun enter(old: Server? = null): Server? {
        if (old == null) server()?.let { return it }; if (!online.value || (Join.home == null && settings.value.server == null)) return null
        return joinLock.withLock {
            server()?.let { if (old == null || it.token != old.token || System.currentTimeMillis() - joined < rest) return@withLock it }
            if (refused?.let { System.currentTimeMillis() - it.first < rest / 2 } == true) return@withLock null
            when (val r = Join.go(app, settings.value.server)) {
                is No -> { refused = System.currentTimeMillis() to r; null }
                is Ok -> { refused = null; joined = System.currentTimeMillis(); val (base, pass) = r.kept.data; set { it.copy(server = base, token = pass) }; remember { it.copy(contact = Instant.now().toString(), say = null, registered = null, pushToken = null, tableAt = if (old == null) null else it.tableAt) }
                    scope.launch { Push.register(app); if (old == null) { fetchTimetable(true); fillBooks(6) } }; server() }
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

    suspend fun live(no: String, start: LocalDate? = null): Got<Live> {
        val r = soon("/v1/live/$no" + (start?.let { "?date=$it" } ?: ""), Live.serializer(), 60)
        if (r is Ok) { lives.value = lives.value + (no to r.kept); put("live", no, Kept.serializer(Live.serializer()), r.kept); heard(no, r.kept.data); take(listOfNotNull(LiveEvents.of(r.kept))) }; return r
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
        val r = soon("/v1/schedule/$no", Train.serializer(), 3600); if (r !is Ok || r.kept.data.stops.size < 2) return r
        if (needed(no, r.kept.data)) return r
        val book = tt.train(no) != null && thin(no); keepTrain(r.kept.data.copy(src = r.kept.source.id)); if (book) rearm(setOf(no)); return r
    }
    /** A list without the station of an alarm that is set would silence that alarm, so the list it was set by stays until the journey is over. */
    private fun needed(no: String, new: Train?): Boolean { val had = tt.train(no) ?: return false; return trips.value.any { t -> t.train == no && t.on && !t.rang && listOf(t.from, t.to, t.plan.stop).any { had.index(it) >= 0 && (new == null || new.index(it) < 0) } } }
    private fun rearm(nos: Set<String>) { for (t in trips.value) if (t.train in nos && t.on && !t.rang && !t.tracking) io.github.vikramma27.railcomet.trip.Journeys.arm(app, t) }
    /** True when nothing is known about a train's stops, or only what the printed book says. */
    private fun thin(no: String) = tt.train(no)?.let { Timetable.edition(it) != null } ?: true
    suspend fun keepTrain(raw: Train) = keepTrains(listOf(raw))
    /** All in one step, so a file with hundreds of trains is added once and not hundreds of times. */
    suspend fun keepTrains(raw: List<Train>) = withContext(Dispatchers.Default) { val at = System.currentTimeMillis(); val l = raw.map { net.measured(it) }; trainLock.withLock { save(l, at); tt.plus(l) }; table.value++ }
    private val trainLock = Mutex()
    private suspend fun save(l: List<Train>, at: Long) = items.put(l.map { Item("train", it.no, J.encodeToString(Train.serializer(), it), at) })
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
    suspend fun board(c: String): Got<Board> { val r = soon("/v1/board/$c", Board.serializer(), 90); if (r is Ok) { put("board", c, Kept.serializer(Board.serializer()), r.kept); seenAt(c, r.kept.data); take(LiveEvents.of(r.kept, tt)) } else read("board", c, Kept.serializer(Board.serializer()))?.let { return Ok(it) }; return r }
    suspend fun coach(no: String): Got<Rake> { val r = soon("/v1/coach/$no", Rake.serializer(), 1800); if (r is Ok) put("coach", no, Kept.serializer(Rake.serializer()), r.kept) else read("coach", no, Kept.serializer(Rake.serializer()))?.let { return Ok(it.copy(data = it.data.copy(confirmed = false))) }; return r }
    suspend fun seats(no: String, a: String, b: String, d: LocalDate, c: String, q: String) = soon("/v1/seats?train=$no&from=$a&to=$b&date=$d&class=$c&quota=$q", Seats.serializer(), 600)
    suspend fun fare(no: String, a: String, b: String, d: LocalDate, c: String, q: String) = soon("/v1/fare?train=$no&from=$a&to=$b&date=$d&class=$c&quota=$q", Fare.serializer(), 86_400)
    /** Never remembered here either, unless it belongs to a ticket the owner saved. */
    suspend fun pnr(p: String): Got<Pnr> = reach { it.post("/v1/pnr", buildJsonObject { put("pnr", p) }, Pnr.serializer()) }
    /** Without a connection the last known list stays, and the page marks it as offline. */
    suspend fun checkHealth(): Got<Healths> { val r = ask("/v1/health", Healths.serializer()); if (!(r is No && r.offline && health.value is Ok)) health.value = r; return r }
    /** The answer takes a while. A ticket that was changed or deleted meanwhile stays that way. */
    suspend fun checkTicket(t: Ticket): Got<Pnr> { val r = pnr(t.pnr ?: return No("bad_request", t("This ticket has no PNR.", "இந்த டிக்கெட்டில் PNR இல்லை."))); if (r is Ok) read("ticket", t.id, Ticket.serializer())?.takeIf { it.pnr == t.pnr }?.let { saveTicket(applied(it, r.kept)) }; return r }
    fun applied(x: Ticket, k: Kept<Pnr>): Ticket { val p = k.data; return x.copy(train = p.trainNo ?: x.train, trainName = p.trainName ?: x.trainName, date = p.date ?: x.date, from = p.from ?: x.from, to = p.to ?: x.to, cls = p.cls ?: x.cls, chart = p.chart, checkedAt = k.at, checkedBy = k.source.name,
        riders = p.passengers.mapIndexed { i, r -> val o = x.riders.getOrNull(i); Rider(o?.name, o?.age, r.booking ?: o?.booking, r.current, r.coach ?: o?.coach, r.berth ?: o?.berth) }.ifEmpty { x.riders }) }

    fun route(x: Train): Route? = route(x.stops.map { it.c })
    fun route(codes: List<String>): Route? = synchronized(routes) { routes.getOrPut(codes.joinToString("|")) { net.route(codes) } }
    /** Where a timetable distance lies on the real track. */
    fun roadKm(x: Train, r: Route, km: Double): Double { val l = x.stops.mapNotNull { s -> s.km?.let { k -> r.km(s.c)?.let { k to it } } }; if (l.size < 2) return 0.0; val i = l.indexOfLast { it.first <= km }.coerceIn(0, l.size - 2); val (a, ra) = l[i]; val (b, rb) = l[i + 1]; return if (b <= a) ra else ra + (rb - ra) * ((km - a) / (b - a)).coerceIn(0.0, 1.0) }
    fun statusOf(x: Train, on: LocalDate? = null, now: Instant = now()): Status { val d = on ?: Status.run(x, now); return Status.of(x, d, lives.value[x.no], now, alerts.value.any { it.train == x.no && it.kind == Kind.CANCELLED && it.source.label != Label.UNCONFIRMED && it.state != AlertState.RESTORED && (d.toString() in it.dates) }) }

    // ---- What the owner cares about most right now
    data class Mine(val train: String, val start: LocalDate, val from: String?, val to: String?, val ticket: Ticket?, val trip: Trip?)
    /** The day the train leaves its first station, worked out from the day the owner boards. */
    fun startOf(no: String, from: String?, day: LocalDate): LocalDate = day.minusDays(((tt.train(no)?.stop(from ?: "")?.at ?: 0) / 1440).toLong())
    fun mine(now: Instant = now()): Mine? {
        val today = now.ist().toLocalDate(); val l = ArrayList<Pair<Instant, Mine>>()
        fun add(m: Mine) { val x = tt.train(m.train); val zero = m.start.atStartOfDay(IST).toInstant(); val leave = x?.stop(m.from ?: "")?.at?.let { zero.plusSeconds(it * 60L) } ?: zero; val end = (x?.stop(m.to ?: "")?.arr ?: x?.stops?.lastOrNull()?.arr)?.let { zero.plusSeconds((it + (lives.value[m.train]?.data?.delayMin ?: 0) + 90) * 60L) } ?: m.start.plusDays(1).atStartOfDay(IST).toInstant(); if (end.isAfter(now)) l += leave to m }
        for (t in trips.value) add(Mine(t.train, LocalDate.parse(t.start), t.from, t.to, tickets.value.firstOrNull { it.train == t.train && !it.cancelled && it.day != null && startOf(t.train, it.from, it.day!!).toString() == t.start }, t))
        for (t in tickets.value) if (!t.cancelled && t.complete && t.day != null) { val s = startOf(t.train!!, t.from, t.day!!); if (l.none { it.second.train == t.train && it.second.start == s }) add(Mine(t.train!!, s, t.from, t.to, t, null)) }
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
    private suspend fun heard(no: String, l: Live) { for (t in trips.value) if (t.train == no && t.on && !t.rang && !t.tracking && (l.startDate == null || l.startDate == t.start) && l.delayMin != null && l.delayMin != t.delay) changeTrip(t.id) { if (it.tracking) it else it.copy(delay = l.delayMin!!.coerceAtLeast(0)) }?.let { io.github.vikramma27.railcomet.trip.Journeys.arm(app, it) } }
    /** Reads the railway's own words: the server passes them on untouched. */
    private val notices by lazy { NoticeParser(stations) }
    /** Fetches what is new and tells the owner about what matters. Safe to call at any time and from anywhere. */
    suspend fun sync(why: String = "app"): Got<EventPage> {
        ready.await(); if (!reachable) return outside; busy.value = true
        try { return syncLock.withLock {
            val round = fresh.get(); var c = memory.value.cursor; var last: Got<EventPage>; var rounds = 0; val all = ArrayList<RailEvent>()
            do { last = ask("/v1/events" + (c?.let { "?since=$it" } ?: ""), EventPage.serializer()); val p = (last as? Ok)?.kept?.data; if (p != null) { all += p.events.flatMap { notices.read(it) }; c = p.cursor; remember { it.copy(contact = Instant.now().toString(), say = null) } } else remember { it.copy(say = (last as No).say) } } while (p != null && p.events.size >= 200 && ++rounds < 20)
            // Marked as read only after the alerts are out. If Android stops the app before that, the same notices come again.
            weigh(all) { remember { if (fresh.get() == round) it.copy(cursor = c) else it } }; last
        } } finally { busy.value = false }
    }
    /** Raises alerts. A notice about a train whose stops could not be asked for just now is kept, and tried again next time. */
    private suspend fun weigh(new: List<RailEvent>, done: suspend () -> Unit = {}) {
        val kept = list("later", RailEvent.serializer()); val all = (new + kept).distinctBy { it.id }; val missing = needTrains(all)
        withContext(NonCancellable) { tell(all); val old = now().minusSeconds(3 * 86_400L); val wait = all.filter { it.trainNo in missing && it.at.isAfter(old) }; wait.forEach { put("later", it.id, RailEvent.serializer(), it) }; kept.filter { it !in wait }.forEach { items.drop("later", it.id) }; done() }
    }
    /** Lateness or a cancellation learnt from a live answer goes through the same rules as a notice. */
    private suspend fun take(e: List<RailEvent>) { if (e.isNotEmpty()) syncLock.withLock { withContext(NonCancellable) { tell(e) } } }
    /** Station and route watches need a train's stops. Only trains known to use a watched place, or named after one, are looked up. */
    private suspend fun needTrains(e: List<RailEvent>): Set<String> {
        val w = watches.value.filter { !it.muted }; val want = w.mapNotNull { it.train }.toSet() + books.values.flatMap { it.legs.keys + it.seen.keys }; val names = w.flatMap { listOfNotNull(it.station, it.from, it.to) }.distinct().mapNotNull { stations[it]?.name?.lowercase()?.takeIf { n -> n.length > 3 } }
        val nos = e.filter { it.trainNo != null && thin(it.trainNo!!) && it.days.let { d -> d.isEmpty() || d.any { x -> !x.isBefore(now().ist().toLocalDate().minusDays(1)) } } && (it.trainNo in want || (it.trainName + " " + it.original).lowercase().let { s -> names.any { n -> n in s } }) }.map { it.trainNo!! }.distinct().sortedBy { if (it in want) 0 else 1 }.take(10); return nos.filter { (full(it) as? No)?.offline == true }.toSet()
    }
    private suspend fun tell(events: List<RailEvent>) {
        if (events.isEmpty()) return; val shown = list("news", NewsItem.serializer()).filter { it.official }.toMutableList(); for (n in events.mapNotNull { News.original(it) }) if (shown.none { it.id != n.id && News.twin(it, n) }) { shown += n; put("news", n.id, NewsItem.serializer(), n) }; val eng = engine(); val known = LinkedHashMap(list("alert", Alert.serializer()).associateBy { it.key }); val out = ArrayList<Decision>(); val now = now()
        for (e in events.filter { it.parsed }.sortedBy { it.at }) { val d = eng.decide(e, watches.value, known.values, now, settings.value.quiet) ?: continue; known[d.alert.key] = d.alert; put("alert", d.alert.key, Alert.serializer(), d.alert); out.removeAll { it.alert.key == d.alert.key && !it.notify }; out += d }
        renew("alert", Alert.serializer(), alerts); val news = out.filter { it.notify }.distinctBy { it.alert.key }; val sum = eng.summary(news)
        if (sum != null) Notify.summary(app, sum, news) else news.forEach { Notify.alert(app, it) }
        items.older("alert", System.currentTimeMillis() - 60L * 86_400_000)
    }
    /** A public post of Southern Railway's General Manager, as the X app showed it. Read with the same strict rules as a press notice. It comes only once, so it is written down before anything else. */
    suspend fun post(text: String, at: Instant) { ready.await(); val e = notices.read(NoticeParser.event(Kind.NOTICE, null, null, emptyList(), text.trim(), Source("gmsr-x", "GM Southern Railway on X", Label.OFFICIAL, "https://x.com/GMSRailway"), at, Instant.now(), parsed = false)); e.forEach { put("later", it.id, RailEvent.serializer(), it) }; syncLock.withLock { weigh(emptyList()) } }
    suspend fun readAll() { for (a in alerts.value.filter { !it.read }) items.get("alert", a.key)?.let { i -> items.put(i.copy(json = J.encodeToString(Alert.serializer(), a.copy(read = true)))) } }
    /** News comes straight to the phone and is always marked unconfirmed. */
    suspend fun fetchNews(force: Boolean = false) {
        if (!settings.value.news || !online.value) return; val last = instant(memory.value.newsAt); if (!force && last != null && Instant.now().epochSecond - last.epochSecond < 1500) return
        val got = Papers.fetch() ?: return; remember { it.copy(newsAt = Instant.now().toString()) }; val had = news.value; val add = ArrayList<NewsItem>()
        for (n in got) { if (had.any { it.id == n.id } || (had + add).any { News.same(it.title, n.title) }) continue; if (News.isLocal(n.title)) add += n }
        val week = Instant.now().minusSeconds(3 * 86_400); take(add.filter { News.isSpecial(it.title) && (instant(it.at) ?: Instant.EPOCH).isAfter(week) }.map { News.event(it) }); for (n in add) put("news", n.id, NewsItem.serializer(), n); items.older("news", System.currentTimeMillis() - 21L * 86_400_000)
    }

    // ---- Watched trains, checked from the phone within the free allowance
    const val AUTO = 14
    /** Asks about the most important watched trains that are due now. Returns how many questions it used. */
    suspend fun checkWatched(limit: Int = 2): Int {
        ready.await(); if (!reachable || !online.value) return 0; val today = now().ist().toLocalDate().toString(); if (memory.value.autoDay != today) remember { it.copy(autoDay = today, autoUsed = 0, autoFull = false) }
        var used = 0; val now = now(); fun old(at: String?) = (instant(at)?.let { now.epochSecond - it.epochSecond } ?: Long.MAX_VALUE) > 40 * 60
        val done = HashSet<String>()
        // A journey that is on comes first: its alarm depends on the lateness.
        for (t in trips.value.filter { it.on && !it.rang && !it.tracking }) { if (used >= limit || memory.value.autoUsed + used >= AUTO) break; val x = tt.train(t.train) ?: continue; val s = statusOf(x, LocalDate.parse(t.start), now); val leave = s.time(x.stops.first())?.let { (it.epochSecond - now.epochSecond) / 60 } ?: 0; if ((s.phase == Phase.ON || (s.phase == Phase.WAIT && leave in 0..90)) && old(lives.value[x.no]?.at) && done.add(x.no)) { live(x.no, s.start); used++ } }
        for (w in watches.value.filter { !it.muted && it.type != WatchType.SPECIALS }.sortedByDescending { it.pinned }) {
            if (used >= limit) break; if (memory.value.autoUsed + used >= AUTO) { if (!memory.value.autoFull) remember { it.copy(autoFull = true) }; break }
            if (w.type == WatchType.TRAIN) { val x = tt.train(w.train) ?: (schedule(w.train!!) as? Ok)?.kept?.data ?: continue; val s = statusOf(x, null, now); val leave = s.time(x.stops.first())?.let { (it.epochSecond - now.epochSecond) / 60 } ?: 0; if ((s.phase == Phase.ON || (s.phase == Phase.WAIT && leave in 0..90)) && old(lives.value[x.no]?.at) && done.add(x.no)) { live(x.no, s.start); used++ } }
            else { val c = (if (w.type == WatchType.ROUTE) w.from else w.station) ?: continue; val h = now.ist().hour; if (h in 4..23 && done.add(c) && old(items.get("board", c)?.let { Instant.ofEpochMilli(it.at).toString() })) { board(c); used++ } }
        }
        if (used > 0) remember { it.copy(autoUsed = it.autoUsed + used) }; return used
    }

    // ---- The backup file
    @Serializable private data class Pack(val items: List<Triple<String, String, String>>, val files: Map<String, String>)
    suspend fun backup(pw: CharArray): ByteArray = withContext(Dispatchers.Default) { val l = listOf("watch", "ticket", "paper", "trip", "recent", "mast", "train").flatMap { k -> items.all(k).map { Triple(it.kind, it.id, it.json) } } + Triple("set", "settings", J.encodeToString(Settings.serializer(), settings.value.copy(phone = "", server = null, token = null)))
        val files = (tickets.value.mapNotNull { it.pdf } + papers.value.map { it.id }).distinct().mapNotNull { id -> Vault.load(app, id)?.let { id to android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP) } }.toMap(); Vault.pack(J.encodeToString(Pack.serializer(), Pack(l, files)).toByteArray(), pw) }
    /** The owner knows that saved data was given up. */
    suspend fun heard() { Db.lost = false; remember { it.copy(lost = false) }; app.getSystemService(android.app.NotificationManager::class.java).cancel(io.github.vikramma27.railcomet.alerts.Notify.HEALTH) }
    /** Null means the password is wrong or the file is damaged; nothing is changed then. */
    suspend fun restore(file: ByteArray, pw: CharArray): Int? = withContext(Dispatchers.Default) {
        val p = Vault.unpack(file, pw)?.let { runCatching { J.decodeFromString(Pack.serializer(), it.toString(Charsets.UTF_8)) }.getOrNull() } ?: return@withContext null
        p.files.forEach { (id, b) -> if (id.matches(Regex("[A-Za-z0-9-]{1,80}"))) Vault.save(app, id, android.util.Base64.decode(b, android.util.Base64.NO_WRAP)) }
        val allowed = setOf("watch", "ticket", "paper", "trip", "recent", "mast", "train"); items.put(p.items.filter { it.first in allowed }.map { Item(it.first, it.second, it.third, System.currentTimeMillis()) })
        p.items.firstOrNull { it.first == "set" }?.let { s -> decode(Settings.serializer(), s.third)?.let { n -> set { o -> n.copy(phone = o.phone, server = o.server, token = o.token, welcomed = true, autostart = o.autostart) } } }; tt.plus(list("train", Train.serializer())); table.value++; heard(); Push.start(app); p.items.size
    }
}
