package it.ponte

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Valori nutrizionali: kcal, proteine, carboidrati (di cui zuccheri), grassi, fibre e sale, in grammi. Per 100 g negli alimenti, per la quantità nel diario. */
data class Nut(val kcal: Float = 0f, val p: Float = 0f, val c: Float = 0f, val sugar: Float = 0f, val f: Float = 0f, val fiber: Float = 0f, val salt: Float = 0f) {
    operator fun plus(o: Nut) = Nut(kcal + o.kcal, p + o.p, c + o.c, sugar + o.sugar, f + o.f, fiber + o.fiber, salt + o.salt)
    operator fun times(k: Float) = Nut(kcal * k, p * k, c * k, sugar * k, f * k, fiber * k, salt * k)
    fun toJson(): JSONArray = JSONArray().put(kcal.toDouble()).put(p.toDouble()).put(c.toDouble()).put(sugar.toDouble()).put(f.toDouble()).put(fiber.toDouble()).put(salt.toDouble())

    companion object {
        fun of(a: JSONArray?): Nut = if (a == null) Nut() else Nut(
            a.optDouble(0, 0.0).toFloat(), a.optDouble(1, 0.0).toFloat(), a.optDouble(2, 0.0).toFloat(), a.optDouble(3, 0.0).toFloat(),
            a.optDouble(4, 0.0).toFloat(), a.optDouble(5, 0.0).toFloat(), a.optDouble(6, 0.0).toFloat(),
        )
    }
}

/** Un alimento salvato: i valori sono per 100 g, [serving] è la porzione abituale in grammi. */
data class Food(val id: String, val name: String, val brand: String, val serving: Int, val per100: Nut)
/** Una voce del diario: [meal] 0 colazione, 1 pranzo, 2 cena, 3 spuntino. I valori sono già per la quantità mangiata. */
data class Entry(val id: String, val day: String, val meal: Int, val ts: Long, val name: String, val grams: Float, val n: Nut, val foodId: String)
data class PlanItem(val foodId: String, val name: String, val grams: Float, val n: Nut)
/** Un pasto del piano settimanale: [dow] 0 lunedì … 6 domenica, [minute] orario in minuti dalla mezzanotte. */
/**
 * Pasto del piano. [text] sono le righe com'è scritto (dalla nutrizionista o a mano), [prep] la preparazione,
 * [water] l'acqua da bere con il pasto; [items] servono per calorie e diario.
 */
data class Slot(
    val id: String, val dow: Int, val minute: Int, val meal: Int, val label: String, val items: List<PlanItem>, val train: Boolean = false,
    val text: List<String> = emptyList(), val prep: List<String> = emptyList(), val water: Int = 0,
) {
    val total: Nut get() = items.fold(Nut()) { a, i -> a + i.n }
}
data class Weigh(val day: String, val kg10: Int) { val kg: Float get() = kg10 / 10f }
/** Obiettivi giornalieri e dati per calcolarli. [sex] 0 uomo, 1 donna. [act] livello di attività 0..4. */
data class Goals(
    val kcal: Int = 2200, val p: Int = 140, val c: Int = 250, val f: Int = 70, val fiber: Int = 30,
    val goalKg10: Int = 0, val height: Int = 0, val sex: Int = 0, val age: Int = 0, val act: Int = 1, val water: Int = 2000,
)

/** Palestra: schede, esercizi con serie e ripetizioni obiettivo, serie registrate. I pesi sono in decimi di kg. */
data class Routine(val id: String, val name: String, val order: Int)
data class Exercise(val id: String, val routine: String, val name: String, val sets: Int, val lo: Int, val hi: Int, val step10: Int, val rest: Int, val order: Int)
data class GymSet(val id: String, val day: String, val ex: String, val name: String, val reps: Int, val kg10: Int, val ts: Long) {
    /** Massimale stimato (Epley). */
    val e1rm: Float get() = kg10 / 10f * (1f + reps / 30f)
}
/** Cosa fare oggi in un esercizio: doppia progressione, si sale di peso quando tutte le serie arrivano al massimo delle ripetizioni. */
data class Target(val kg10: Int, val reps: Int, val lastDay: String?, val last: List<GymSet>, val up: Boolean)

internal fun strs(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

fun exKey(name: String) = name.trim().lowercase(Locale.ITALY)

fun target(e: Exercise, sets: List<GymSet>, today: String): Target {
    val hist = sets.filter { exKey(it.name) == exKey(e.name) && it.day < today }.groupBy { it.day }
    val lastDay = hist.keys.maxOrNull() ?: return Target(0, e.lo, null, emptyList(), false)
    val last = hist[lastDay]!!.sortedBy { it.ts }
    val top = last.maxOf { it.kg10 }
    val atTop = last.filter { it.kg10 == top }
    val done = atTop.size >= e.sets && atTop.all { it.reps >= e.hi }
    return if (done) Target(top + e.step10, e.lo, lastDay, last, true)
    else Target(top, (atTop.minOf { it.reps } + 1).coerceIn(e.lo, e.hi), lastDay, last, false)
}

data class BodyState(
    val foods: List<Food> = emptyList(), val entries: List<Entry> = emptyList(), val slots: List<Slot> = emptyList(),
    val weights: List<Weigh> = emptyList(), val goals: Goals = Goals(),
    val routines: List<Routine> = emptyList(), val exercises: List<Exercise> = emptyList(), val sets: List<GymSet> = emptyList(),
    val water: Map<String, Int> = emptyMap(), val trainMask: Int = 0b0011111,
) {
    /** Giorno di allenamento: previsto nella settimana oppure con serie registrate. */
    fun training(day: String): Boolean {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = keyTime(day) }
        val dow = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7
        return (trainMask shr dow) and 1 == 1 || sets.any { it.day == day }
    }
}

val MEALS = listOf("Colazione", "Pranzo", "Cena", "Spuntino")
private val KEY = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
fun dayKey(t: Long = System.currentTimeMillis()): String = KEY.format(Date(t))
fun keyTime(k: String): Long = try { KEY.parse(k)!!.time } catch (_: Exception) { 0L }

/**
 * Corpo: alimenti e valori nutrizionali, diario delle calorie, piano settimanale, pesate e foto fisiche.
 * Stesso modello di Agenda e Finanze: gruppi di registri "l'ultimo che scrive vince" sincronizzati dal server (/api/body) e tra i dispositivi.
 * Le foto restano sul telefono che le scatta, nella cartella body/.
 */
class Body(private val ctx: Context, private val r: Router) {
    private val file = File(ctx.filesDir, "body.json")
    private val dir = File(ctx.filesDir, "body").also { it.mkdirs() }
    private val groups = listOf("fd", "lg", "sl", "wt", "cfg", "rt", "ex", "ws", "wa")
    private val doc = HashMap<String, HashMap<String, JSONObject>>().also { m -> groups.forEach { m[it] = HashMap() } }
    val state = MutableStateFlow(BodyState())
    /** Giorni con la foto fisica, dal più vecchio al più recente. */
    val photos = MutableStateFlow<List<String>>(emptyList())
    private val http = okhttp3.OkHttpClient.Builder().connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS).readTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
    private var syncJob: kotlinx.coroutines.Job? = null

    init {
        OpenFood.assets = ctx.assets
        try { merge(JSONObject(file.readText())) } catch (_: Exception) {}
        publish(); scanPhotos()
    }

    @Synchronized
    private fun merge(o: JSONObject): Boolean {
        var changed = false
        for (g in groups) {
            val j = o.optJSONObject(g) ?: continue
            val m = doc[g]!!
            j.keys().forEach { id ->
                val v = j.optJSONObject(id) ?: return@forEach
                if ((m[id]?.optLong("u") ?: -1L) < v.optLong("u")) { m[id] = v; changed = true }
            }
        }
        return changed
    }

    private fun live(g: String) = doc[g]!!.entries.filter { it.value.optInt("d") != 1 }

    private fun publish() {
        val cfg = doc["cfg"]!!["g"]?.takeIf { it.optInt("d") != 1 }
        state.value = BodyState(
            live("fd").map { (id, v) -> Food(id, v.optString("n"), v.optString("b"), v.optInt("s", 100), Nut.of(v.optJSONArray("v"))) }.sortedBy { it.name.lowercase() },
            live("lg").map { (id, v) -> Entry(id, v.optString("d"), v.optInt("m"), v.optLong("t"), v.optString("n"), v.optDouble("g", 0.0).toFloat(), Nut.of(v.optJSONArray("v")), v.optString("f")) }.sortedBy { it.ts },
            live("sl").map { (id, v) ->
                val it = v.optJSONArray("it") ?: JSONArray()
                Slot(id, v.optInt("w"), v.optInt("h"), v.optInt("m"), v.optString("l"), (0 until it.length()).map { i ->
                    val x = it.getJSONObject(i); PlanItem(x.optString("f"), x.optString("n"), x.optDouble("g", 0.0).toFloat(), Nut.of(x.optJSONArray("v")))
                }, v.optInt("tr") == 1, strs(v.optJSONArray("tx")), strs(v.optJSONArray("pr")), v.optInt("aq"))
            }.sortedWith(compareBy({ it.dow }, { it.minute })),
            live("wt").map { (id, v) -> Weigh(id, v.optInt("k")) }.filter { it.kg10 > 0 }.sortedBy { it.day },
            if (cfg == null) Goals() else Goals(
                cfg.optInt("k", 2200), cfg.optInt("p", 140), cfg.optInt("c", 250), cfg.optInt("f", 70), cfg.optInt("fi", 30),
                cfg.optInt("gw"), cfg.optInt("h"), cfg.optInt("sx"), cfg.optInt("a"), cfg.optInt("ac", 1), cfg.optInt("wa", 2000),
            ),
            live("rt").map { (id, v) -> Routine(id, v.optString("n"), v.optInt("o")) }.sortedWith(compareBy({ it.order }, { it.name })),
            live("ex").map { (id, v) -> Exercise(id, v.optString("r"), v.optString("n"), v.optInt("s", 3), v.optInt("lo", 8), v.optInt("hi", 12), v.optInt("st", 25), v.optInt("rs", 90), v.optInt("o")) }.sortedBy { it.order },
            live("ws").map { (id, v) -> GymSet(id, v.optString("d"), v.optString("e"), v.optString("n"), v.optInt("r"), v.optInt("k"), v.optLong("t")) }.sortedBy { it.ts },
            live("wa").associate { (id, v) -> id to v.optInt("ml") },
            doc["cfg"]!!["tr"]?.takeIf { it.optInt("d") != 1 }?.optInt("m", 0b0011111) ?: 0b0011111,
        )
    }

    private fun toJson() = JSONObject().also { o -> for (g in groups) o.put(g, JSONObject().also { j -> doc[g]!!.forEach { (id, v) -> j.put(id, v) } }) }
    @Synchronized private fun save() { try { file.writeText(toJson().toString()) } catch (_: Exception) {} }

    @Synchronized
    private fun mutate(f: () -> Unit) {
        f(); publish(); save()
        syncJob?.cancel()
        syncJob = r.scope.launch { kotlinx.coroutines.delay(800); push() }
    }

    private fun put(g: String, id: String, f: JSONObject.() -> Unit) { doc[g]!![id] = JSONObject().apply(f).put("u", System.currentTimeMillis()) }
    private fun del(g: String, id: String) { doc[g]!![id]?.let { doc[g]!![id] = JSONObject(it.toString()).put("d", 1).put("u", System.currentTimeMillis()) } }
    private fun id() = UUID.randomUUID().toString().take(12)

    // ---------------------------------------------------------------- sincronizzazione
    suspend fun syncServer(): Boolean {
        val base = r.prefs.httpBase()?.toHttpUrlOrNull()?.newBuilder()?.addPathSegments("api/body")?.build() ?: return false
        return try {
            val body = toJson().toString().toRequestBody("application/json".toMediaType())
            http.newCall(Request.Builder().url(base).header("Authorization", "Bearer ${r.prefs.token}").post(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) return false
                if (merge(JSONObject(resp.body!!.string()))) { publish(); save() }
                true
            }
        } catch (_: Exception) { false }
    }

    private fun broadcast() { val d = toJson(); if (d.toString().length < 400_000) r.send(newMsg("body", "doc" to d)) }
    suspend fun push() { syncServer(); broadcast() }

    fun onRemote(d: JSONObject?) { if (d != null && merge(d)) { publish(); save() } }

    fun start() {
        r.scope.launch {
            var first = true
            while (true) { syncServer(); if (first) { first = false; loadPreset() }; kotlinx.coroutines.delay(10 * 60_000L) }
        }
    }

    /**
     * Piano della nutrizionista (ricomposizione corporea, 2026): sostituisce una volta il piano settimanale,
     * porta gli obiettivi alla media dei giorni feriali e mette il "pre nanna" solo nei giorni di allenamento.
     */
    private fun loadPreset() {
        if ((doc["cfg"]!!["pv"]?.optInt("v") ?: 0) >= 3) return
        val foods = HashMap<String, Food>()
        fun reg(f: Food): String { foods[f.id] = f; return f.id }
        fun cr(display: String, crea: String): Food? = OpenFood.crea(crea)?.let { it.copy(id = "p" + crea.hashCode().toUInt().toString(16), name = display, brand = "CREA") }
        fun pi(display: String, crea: String, g: Int): PlanItem {
            val f = cr(display, crea) ?: return PlanItem("", display, g.toFloat(), Nut())
            reg(f.copy(name = crea.substringBefore(",")))
            return PlanItem(f.id, display, g.toFloat(), f.per100 * (g / 100f))
        }
        /** Alimenti che il CREA non ha (valori medi da etichetta, per 100 g). */
        fun cu(display: String, n: Nut, g: Int): PlanItem {
            val id = "q" + display.hashCode().toUInt().toString(16)
            reg(Food(id, display, "Piano", g, n))
            return PlanItem(id, display, g.toFloat(), n * (g / 100f))
        }
        val whey = Nut(380f, 78f, 6f, 4f, 6f, 0f, 0.4f)
        fun prot(g: Int = 20) = cu("Proteine in polvere", whey, g)
        fun yogM() = pi("Yogurt bianco magro", "Yogurt da latte, scremato", 200)
        fun miele(g: Int = 10) = pi("Miele", "Miele", g)
        fun corn() = pi("Cornflakes senza zuccheri", "Corn flakes", 30)
        fun olio() = pi("Olio extravergine", "Olio di oliva extra vergine", 10)
        fun grana(g: Int) = pi("Grana Padano", "Grana Padano, DOP", g)
        fun noci(g: Int) = pi("Noci", "Noci, secche", g)
        fun mandorle(g: Int) = pi("Mandorle", "Mandorle dolci, secche", g)
        fun carotine() = pi("Carotine baby", "Carote, crude", 100)
        fun pane80() = pi("Pane proteico o di segale", "Pane di segale", 80)
        fun yogIntero() = cu("Yogurt intero bianco", Nut(66f, 3.8f, 4.5f, 4.5f, 3.5f, 0f, 0.1f), 125)
        fun dessert() = cu("Dessert proteico", Nut(75f, 10f, 6f, 5f, 1.2f, 0.5f, 0.2f), 175)
        fun frittata() = listOf(
            pi("Verdure (zucchine, spinaci, cipolle)", "Zucchine, crude", 200), pi("Uova", "Uova di gallina, intero", 120),
            pi("Patate", "Patate, crude", 300), olio(), grana(10),
        )
        val col = listOf(
            listOf(yogM(), miele(), prot(), corn()),
            listOf(prot(), pi("Latte scremato", "Latte di vacca, pastorizzato, scremato", 200), pi("Pane integrale", "Pane di tipo integrale", 50), pi("Marmellata", "Marmellata", 20)),
            listOf(pane80(), pi("Fiocchi di latte light", "Fiocchi di formaggio magro", 50), miele(), noci(20)),
            listOf(pi("Uova", "Uova di gallina, intero", 120), cu("Pancarrè", Nut(270f, 8f, 48f, 4f, 4.5f, 3f, 1.2f), 50)),
            listOf(pane80(), cu("Ricotta light", Nut(90f, 9.5f, 4f, 4f, 4f, 0f, 0.2f), 50), pi("Marmellata", "Marmellata", 10)),
            emptyList(),
            listOf(yogM(), miele(), prot(), corn()),
        )
        val spu = listOf(
            listOf(pi("Frutti di bosco", "Fragole, fresche", 200), mandorle(20)),
            listOf(pi("Banana", "Banane, fresche", 200), noci(20)),
            listOf(pi("Mela", "Mele, fresche, con buccia", 200), carotine()),
            listOf(pi("Mandarini", "Mandarini, freschi", 200), mandorle(20)),
            listOf(pi("Pere", "Pere, fresche, William", 200), pi("Nocciole", "Nocciole, secche", 20)),
            listOf(pi("Banana", "Banane, fresche", 200), carotine()),
            listOf(pi("Mela", "Mele, fresche, con buccia", 200), carotine()),
        )
        val pra = listOf(
            listOf(pi("Cavolo viola, carote, pomodorini", "Cavolo cappuccio, rosso, crudo", 200), pi("Riso o quinoa", "Riso, brillato", 80), pi("Pollo o edamame", "Pollo, petto, crudo", 150), pi("Avocado", "Avocado, fresco", 40), olio()),
            frittata(),
            listOf(pi("Zucchine", "Zucchine, crude", 200), pi("Piselli in scatola", "Piselli, in scatola, scolati", 150), pi("Riso", "Riso, brillato", 80), grana(20)),
            listOf(pi("Finocchi, capperi, olive, insalata", "Finocchi, crudi", 200), pi("Pane integrale", "Pane di tipo integrale", 100), cu("Burger (anche veg)", Nut(190f, 18f, 3f, 1f, 12f, 1f, 1.1f), 100), pi("Hummus di ceci", "Hummus", 35)),
            listOf(pi("Verdure a piacere", "Pomodori, da insalata, freschi", 200), cu("Gallette di mais", Nut(380f, 8f, 80f, 1f, 3f, 5f, 0.3f), 70), pi("Fesa di tacchino", "Tacchino, fesa, crudo", 150), olio()),
            listOf(pi("Funghi o passata", "Funghi coltivati, prataioli, crudi", 250), pi("Lonza", "Maiale, lombo, crudo", 100), pi("Farina", "Farina di frumento, tipo 00", 15), olio()),
            listOf(pi("Verdure a piacere", "Zucchine, crude", 250), cu("Purè cotto", Nut(80f, 2.5f, 13f, 2f, 1.5f, 1.2f, 0.4f), 200), pi("Pesce bianco", "Merluzzo o nasello", 180), olio()),
        )
        val mer = listOf(
            listOf(pi("Frutta fresca", "Mele, fresche, con buccia", 200), noci(10)),
            listOf(pi("Pere", "Pere, fresche, William", 200), grana(20)),
            listOf(pi("Arancia", "Arance Tarocco, fresche", 200), pi("Cioccolato fondente", "Cioccolato, fondente", 20)),
            listOf(pi("Banana", "Banane, fresche", 200), pi("Crackers", "Crackers, salati", 25)),
            listOf(pi("Mandarini", "Mandarini, freschi", 200), noci(10)),
            listOf(pi("Frutta fresca", "Mele, fresche, con buccia", 200)),
            listOf(pi("Banana", "Banane, fresche", 200), mandorle(10)),
        )
        val cen = listOf(
            frittata(),
            listOf(pi("Zucchine", "Zucchine, crude", 200), pi("Riso", "Riso, brillato", 80), cu("Macinato magro di pollo", Nut(130f, 20f, 0f, 0f, 5.5f, 0f, 0.2f), 100), olio()),
            listOf(pi("Passata e soffritto di verdure", "Pomodori, passata", 200), pi("Pasta integrale", "Pasta di semola, integrale", 80), cu("Mozzarella light", Nut(150f, 20f, 1.5f, 1f, 6f, 0f, 0.5f), 90), olio()),
            listOf(pi("Verdure (zucchine, peperoni)", "Peperoni, crudi", 200), pi("Farro o cous cous", "Farro perlato, crudo", 80), pi("Piselli in scatola", "Piselli, in scatola, scolati", 200), grana(20)),
            listOf(pi("Mix di verdure", "Zucchine, crude", 200), pi("Gamberetti", "Gamberi sgusciati, surgelati", 100), cu("Edamame", Nut(120f, 11.5f, 9f, 2f, 5f, 5f, 0f), 100), pi("Riso", "Riso, brillato", 80), olio()),
            emptyList(),
            listOf(pi("Verdure (carote, zucca, bieta)", "Zucca gialla, fresca", 300), pi("Ceci in scatola", "Ceci, in scatola, scolati", 200), pi("Crostini di pane", "Pane di tipo integrale", 100), grana(10)),
        )
        val slots = ArrayList<Slot>()
        for (d in 0..6) {
            fun mk(k: Int, suffix: Char, minute: Int, meal: Int, items: List<PlanItem>, train: Boolean = false) =
                Slot("nb$d$suffix", d, minute, meal, PlanText.MEAL[k], items, train, PlanText.TEXT[k][d], PlanText.PREP[k][d], PlanText.WATER[k])
            slots += mk(0, 'a', 7 * 60, 0, col[d])
            slots += mk(1, 'b', 10 * 60 + 30, 3, spu[d])
            slots += mk(2, 'c', 13 * 60 + 30, 1, pra[d])
            slots += mk(3, 'd', 16 * 60 + 30, 3, mer[d])
            slots += mk(4, 'e', 20 * 60 + 30, 2, cen[d])
            if (d <= 4) slots += mk(5, 'f', 22 * 60 + 30, 3, if (d % 2 == 0) listOf(yogIntero(), miele()) else listOf(dessert()), train = true)
        }
        val week = (0..4).map { d -> slots.filter { it.dow == d }.fold(Nut()) { a, x -> a + x.total } }
        fun avg(f: (Nut) -> Float) = Math.round(week.map(f).average()).toInt()
        val g0 = state.value.goals
        mutate {
            state.value.slots.forEach { del("sl", it.id) }
            foods.values.forEach { f -> if (state.value.foods.none { it.id == f.id }) put("fd", f.id) { put("n", f.name); put("b", f.brand); put("s", f.serving); put("v", f.per100.toJson()) } }
            slots.forEach { putSlot(it.id, it) }
            putGoals(g0.copy(kcal = avg { it.kcal }, p = avg { it.p }, c = avg { it.c }, f = avg { it.f }, fiber = maxOf(30, avg { it.fiber }), water = 2000,
                height = if (g0.height == 0) 186 else g0.height, age = if (g0.age == 0) 19 else g0.age))
            put("cfg", "pv") { put("v", 3) }
        }
    }

    /** Equivalenze della nutrizionista: stesso gruppo, grammature che si scambiano tra loro. */
    fun substitutes(): Map<String, List<PlanItem>> {
        fun pi(display: String, crea: String, g: Int): PlanItem? = OpenFood.crea(crea)?.let { PlanItem("p" + crea.hashCode().toUInt().toString(16), display, g.toFloat(), it.per100 * (g / 100f)) }
        fun cu(display: String, n: Nut, g: Int) = PlanItem("q" + display.hashCode().toUInt().toString(16), display, g.toFloat(), n * (g / 100f))
        return linkedMapOf(
            "Carboidrati" to listOfNotNull(
                pi("Patate", "Patate, crude", 300), pi("Pasta", "Pasta di semola", 80), pi("Pasta integrale", "Pasta di semola, integrale", 80), pi("Riso", "Riso, brillato", 80),
                pi("Farro", "Farro perlato, crudo", 80), pi("Quinoa", "Quinoa, cruda", 80), pi("Cous cous", "Couscous, crudo", 80), pi("Gnocchi", "Gnocchi di patate, crudi", 200),
                pi("Pane integrale", "Pane di tipo integrale", 100), pi("Farina", "Farina di frumento, tipo 00", 45), cu("Purè cotto", Nut(80f, 2.5f, 13f, 2f, 1.5f, 1.2f, 0.4f), 200),
                pi("Polenta cotta", "Polenta, cotta", 200), cu("Wasa integrali (6-7)", Nut(340f, 9f, 63f, 2f, 1.5f, 19f, 1f), 70), pi("Crackers integrali", "Crackers, integrali", 25),
            ),
            "Proteine" to listOfNotNull(
                pi("Legumi secchi", "Lenticchie, secche", 50), pi("Legumi cotti", "Ceci, in scatola, scolati", 200), pi("Pollo", "Pollo, petto, crudo", 150), pi("Tacchino", "Tacchino, fesa, crudo", 150),
                pi("Lonza", "Maiale, lombo, crudo", 100), pi("Uova (2)", "Uova di gallina, intero", 120), pi("Albume", "Uova di gallina, albume", 350), pi("Pesce magro", "Merluzzo o nasello", 180),
                pi("Tartare di salmone o tonno", "Tonno", 100), pi("Salmone affumicato", "Salmone, affumicato", 100), cu("Macinato magro", Nut(130f, 20f, 0f, 0f, 5.5f, 0f, 0.2f), 100),
                pi("Crostacei", "Gamberi", 200), cu("Tofu", Nut(125f, 13f, 1.5f, 0.5f, 7.5f, 1f, 0f), 100), cu("Formaggio light", Nut(130f, 15f, 3f, 3f, 6f, 0f, 0.6f), 90),
                pi("Tonno al naturale", "Tonno in salamoia, sgocciolato", 80), pi("Tonno sott'olio sgocciolato", "Tonno sott'olio, sgocciolato", 80), pi("Bresaola", "Bresaola della Valtellina IGP", 70),
            ),
            "Grassi" to listOfNotNull(
                pi("Olio extravergine", "Olio di oliva extra vergine", 10), pi("Grana", "Grana Padano, DOP", 20), pi("Frutta secca", "Mandorle dolci, secche", 10),
                cu("Pesto", Nut(450f, 5f, 6f, 2f, 45f, 2f, 2.5f), 25), cu("Semi (lino, chia, sesamo)", Nut(520f, 20f, 8f, 1f, 42f, 27f, 0f), 10), pi("Avocado", "Avocado, fresco", 40), pi("Hummus", "Hummus", 35),
            ),
        )
    }

    // ---------------------------------------------------------------- alimenti
    fun saveFood(f: Food): String {
        val id = f.id.ifEmpty { id() }
        mutate { put("fd", id) { put("n", f.name.trim()); put("b", f.brand.trim()); put("s", f.serving); put("v", f.per100.toJson()) } }
        return id
    }
    fun removeFood(id: String) = mutate { del("fd", id) }

    // ---------------------------------------------------------------- diario
    fun addEntry(day: String, meal: Int, name: String, grams: Float, n: Nut, foodId: String = "") = mutate {
        put("lg", id()) { put("d", day); put("m", meal); put("t", System.currentTimeMillis()); put("n", name); put("g", grams.toDouble()); put("v", n.toJson()); put("f", foodId) }
    }
    fun removeEntry(id: String) = mutate { del("lg", id) }

    /** Cambia la quantità di una voce: con l'alimento ancora salvato ricalcola dai suoi valori, altrimenti in proporzione. */
    fun setGrams(e: Entry, grams: Float) {
        if (grams <= 0f) return
        val food = state.value.foods.firstOrNull { it.id == e.foodId }
        val n = if (food != null) food.per100 * (grams / 100f) else if (e.grams > 0f) e.n * (grams / e.grams) else e.n
        mutate { put("lg", e.id) { put("d", e.day); put("m", e.meal); put("t", e.ts); put("n", e.name); put("g", grams.toDouble()); put("v", n.toJson()); put("f", e.foodId) } }
    }

    // ---------------------------------------------------------------- piano settimanale
    private fun putSlot(id: String, s: Slot, dow: Int = s.dow) = put("sl", id) {
        put("w", dow); put("h", s.minute); put("m", s.meal); put("l", s.label); if (s.train) put("tr", 1)
        if (s.text.isNotEmpty()) put("tx", JSONArray(s.text)); if (s.prep.isNotEmpty()) put("pr", JSONArray(s.prep)); if (s.water > 0) put("aq", s.water)
        put("it", JSONArray().also { a -> s.items.forEach { i -> a.put(JSONObject().put("f", i.foodId).put("n", i.name).put("g", i.grams.toDouble()).put("v", i.n.toJson())) } })
    }
    fun saveSlot(s: Slot) { val id = s.id.ifEmpty { id() }; mutate { putSlot(id, s) } }
    fun removeSlot(id: String) = mutate { del("sl", id) }

    /** Copia i pasti di un giorno della settimana sugli altri indicati (quelli già presenti nel giorno di arrivo vengono sostituiti). */
    fun copyDay(from: Int, to: List<Int>) {
        val src = state.value.slots.filter { it.dow == from }
        mutate {
            for (d in to.filter { it != from }) {
                state.value.slots.filter { it.dow == d }.forEach { del("sl", it.id) }
                src.forEach { s -> putSlot(id(), s, d) }
            }
        }
    }

    /** Registra nel diario di [day] tutto ciò che il piano prevede per quel pasto. */
    fun logSlot(s: Slot, day: String) = mutate {
        s.items.forEach { i -> put("lg", id()) { put("d", day); put("m", s.meal); put("t", System.currentTimeMillis()); put("n", i.name); put("g", i.grams.toDouble()); put("v", i.n.toJson()); put("f", i.foodId) } }
        if (s.water > 0) put("wa", day) { put("ml", (state.value.water[day] ?: 0) + s.water) }
    }

    // ---------------------------------------------------------------- peso e obiettivi
    fun setWeight(day: String, kg10: Int) = mutate { put("wt", day) { put("k", kg10) } }
    fun clearWeight(day: String) = mutate { del("wt", day) }

    fun saveGoals(g: Goals) = mutate { putGoals(g) }
    private fun putGoals(g: Goals) {
        put("cfg", "g") { put("k", g.kcal); put("p", g.p); put("c", g.c); put("f", g.f); put("fi", g.fiber); put("gw", g.goalKg10); put("h", g.height); put("sx", g.sex); put("a", g.age); put("ac", g.act); put("wa", g.water) }
    }

    // ---------------------------------------------------------------- acqua e allenamento
    fun addWater(day: String, ml: Int) = mutate { put("wa", day) { put("ml", ((state.value.water[day] ?: 0) + ml).coerceAtLeast(0)) } }
    fun setTrainMask(m: Int) = mutate { put("cfg", "tr") { put("m", m) } }

    // ---------------------------------------------------------------- palestra
    fun saveRoutine(r: Routine): String {
        val id = r.id.ifEmpty { id() }
        val order = if (r.id.isEmpty()) (state.value.routines.maxOfOrNull { it.order } ?: -1) + 1 else r.order
        mutate { put("rt", id) { put("n", r.name); put("o", order) } }
        return id
    }
    fun removeRoutine(id: String) = mutate { del("rt", id); state.value.exercises.filter { it.routine == id }.forEach { del("ex", it.id) } }
    fun saveExercise(e: Exercise) {
        val id = e.id.ifEmpty { id() }
        val order = if (e.id.isEmpty()) (state.value.exercises.filter { it.routine == e.routine }.maxOfOrNull { it.order } ?: -1) + 1 else e.order
        mutate { put("ex", id) { put("r", e.routine); put("n", e.name); put("s", e.sets); put("lo", e.lo); put("hi", e.hi); put("st", e.step10); put("rs", e.rest); put("o", order) } }
    }
    fun removeExercise(id: String) = mutate { del("ex", id) }
    fun moveExercise(e: Exercise, dir: Int) {
        val list = state.value.exercises.filter { it.routine == e.routine }
        val i = list.indexOfFirst { it.id == e.id }; val j = i + dir
        if (i < 0 || j !in list.indices) return
        mutate {
            list.forEachIndexed { k, x ->
                val o = when (k) { i -> j; j -> i; else -> k }
                put("ex", x.id) { put("r", x.routine); put("n", x.name); put("s", x.sets); put("lo", x.lo); put("hi", x.hi); put("st", x.step10); put("rs", x.rest); put("o", o) }
            }
        }
    }
    fun addSet(day: String, e: Exercise, reps: Int, kg10: Int) = mutate {
        put("ws", id()) { put("d", day); put("e", e.id); put("n", e.name); put("r", reps); put("k", kg10); put("t", System.currentTimeMillis()) }
    }
    fun updateSet(s: GymSet, reps: Int, kg10: Int) = mutate {
        put("ws", s.id) { put("d", s.day); put("e", s.ex); put("n", s.name); put("r", reps); put("k", kg10); put("t", s.ts) }
    }
    fun removeSet(id: String) = mutate { del("ws", id) }

    // ---------------------------------------------------------------- foto
    fun photoFile(day: String) = File(dir, "ph_$day.jpg")
    fun thumbFile(day: String) = File(dir, "th_$day.jpg")

    private fun scanPhotos() {
        photos.value = (dir.listFiles() ?: emptyArray()).mapNotNull { f -> f.name.takeIf { it.startsWith("ph_") && it.endsWith(".jpg") }?.substring(3, 11) }.sorted()
    }

    /** Salva la foto del giorno (grande, 3:4) e la sua miniatura per il time lapse e la galleria. */
    fun savePhoto(day: String, bmp: Bitmap) {
        try {
            photoFile(day).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val th = Bitmap.createScaledBitmap(bmp, 360, (360f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
            thumbFile(day).outputStream().use { th.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            if (th !== bmp) th.recycle()
        } catch (_: Exception) {}
        scanPhotos()
    }

    fun deletePhoto(day: String) { photoFile(day).delete(); thumbFile(day).delete(); scanPhotos() }
}
