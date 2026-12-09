package it.ponte.ui

import android.content.Context
import android.media.RingtoneManager
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ponte.BodyState
import it.ponte.Router
import it.ponte.Slot
import it.ponte.dayKey
import it.ponte.exKey
import it.ponte.target
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private fun dowOf(t: Long) = (Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.DAY_OF_WEEK) + 5) % 7

private fun logged(b: BodyState, s: Slot, day: String) =
    s.items.isNotEmpty() && s.items.all { i -> b.entries.any { e -> e.day == day && e.meal == s.meal && e.name == i.name && e.foodId == i.foodId } }

private fun daySlots(b: BodyState, t: Long): List<Slot> {
    val d = dayKey(t)
    return b.slots.filter { it.dow == dowOf(t) && (!it.train || b.training(d)) }.sortedBy { it.minute }
}

/** Il pasto imminente: il primo non ancora registrato da un'ora fa in poi, altrimenti l'ultimo rimasto. */
private fun imminent(b: BodyState, now: Long): Slot? {
    val today = dayKey(now)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val slots = daySlots(b, now).filter { it.items.isNotEmpty() || it.text.isNotEmpty() }
    return slots.firstOrNull { !logged(b, it, today) && it.minute >= minute - 60 } ?: slots.lastOrNull { !logged(b, it, today) }
}

// ---------------------------------------------------------------- disposizione dei widget

private class Widget(val id: String, val title: String, val glyph: Int)

private val WIDGETS = listOf(
    Widget("clock", "Ora", Gly.CLOCK), Widget("now", "Prossimo pasto", Gly.CHEF), Widget("today", "Pasti di oggi", Gly.CUTLERY),
    Widget("tomorrow", "Pranzo di domani", Gly.BAG), Widget("water", "Acqua", Gly.DROP), Widget("timer", "Timer", Gly.TIMER),
    Widget("intake", "Calorie", Gly.TARGET), Widget("shop", "Spesa", Gly.CART), Widget("gym", "Allenamento", Gly.DUMBBELL),
)
private const val DEFAULT_LAYOUT = "clock:0,water:0,timer:0,today:1,tomorrow:1,intake:2,shop:2"

/** Dove sta un widget: colonna, e l'ordine è quello della lista; quelli che mancano sono nascosti. */
private data class Place(val id: String, val col: Int)

private fun parseLayout(s: String): List<Place> = s.split(',').mapNotNull { p ->
    val parts = p.split(':')
    val id = parts.getOrNull(0)
    val col = parts.getOrNull(1)?.toIntOrNull()
    if (id != null && col != null && WIDGETS.any { it.id == id }) Place(id, col.coerceIn(0, 2)) else null
}.distinctBy { it.id }

private fun layoutString(l: List<Place>) = l.joinToString(",") { "${it.id}:${it.col}" }

/**
 * Relay Cucina: il Corpo su un tablet in cucina (o sul telefono), a tutto schermo e sempre acceso.
 * Con la matita i widget si tolgono, si rimettono e si spostano tra le colonne.
 */
@Composable
fun KitchenScreen(r: Router, onSetup: () -> Unit) {
    val c = Canone.colors
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("kitchen", Context.MODE_PRIVATE) }
    val b by r.body.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var layout by remember { mutableStateOf(parseLayout(sp.getString("layout", DEFAULT_LAYOUT) ?: DEFAULT_LAYOUT)) }
    var editing by remember { mutableStateOf(false) }
    fun save(l: List<Place>) { layout = l; sp.edit().putString("layout", layoutString(l)).apply() }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000L - now % 1000L) } }
    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        if (r.prefs.token.isEmpty()) {
            Column(Modifier.align(Alignment.Center).padding(Space.s6), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                GlyphBubble(Gly.CHEF, 64.dp)
                Text("Relay Cucina", style = CanoneType.title1, color = c.labelPrimary)
                CButton("Collega questo dispositivo", onSetup, kind = ButtonKind.Primary)
            }
            return@Box
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cols = when { maxWidth >= 900.dp -> 3; maxWidth >= 600.dp -> 2; else -> 1 }
            val compact = cols == 1
            val pad = if (compact) Space.s4 else Space.s5
            fun colOf(p: Place) = p.col.coerceAtMost(cols - 1)
            fun move(p: Place, dCol: Int, dPos: Int) {
                val l = layout.toMutableList()
                val i = l.indexOfFirst { it.id == p.id }
                if (i < 0) return
                if (dCol != 0) {
                    val nc = (colOf(p) + dCol).coerceIn(0, cols - 1)
                    l.removeAt(i); l.add(Place(p.id, nc))
                } else {
                    val same = if (cols == 1) l.indices.sortedBy { colOf(l[it]) } else l.indices.filter { colOf(l[it]) == colOf(p) }
                    val k = same.indexOf(i)
                    val j = same.getOrNull(k + dPos) ?: return
                    val t = l[i]; l[i] = l[j]; l[j] = t
                }
                save(l)
            }

            @Composable
            fun KCol(col: Int, modifier: Modifier) {
                Column(
                    modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = pad),
                    verticalArrangement = Arrangement.spacedBy(if (compact) Space.s4 else Space.s5),
                ) {
                    if (col == 0) TopBar(compact, editing) { editing = !editing }
                    val mine = if (cols == 1) layout.sortedBy { colOf(it) } else layout.filter { colOf(it) == col }
                    mine.forEach { p ->
                        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                            if (editing) EditBar(WIDGETS.first { it.id == p.id }, cols, colOf(p),
                                { move(p, 0, -1) }, { move(p, 0, 1) }, { move(p, -1, 0) }, { move(p, 1, 0) }) { save(layout.filter { it.id != p.id }) }
                            WidgetBody(p.id, r, b, now, compact)
                        }
                    }
                    if (editing && col == cols - 1) {
                        val hidden = WIDGETS.filter { w -> layout.none { it.id == w.id } }
                        if (hidden.isNotEmpty()) GlassTile(Modifier.fillMaxWidth(), Tint.blue, 9) {
                            Column(Modifier.padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                                hidden.forEach { w ->
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).dropClickable({ save(layout + Place(w.id, cols - 1)) }, corner = 12.dp).padding(Space.s2),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3),
                                    ) {
                                        GlyphBubble(w.glyph, 30.dp, c.labelTertiary)
                                        Text(w.title, style = CanoneType.bodyMedium, color = c.labelSecondary, modifier = Modifier.weight(1f))
                                        Text("+", style = CanoneType.title2, color = c.accent)
                                    }
                                }
                            }
                        }
                        CButton("Ripristina", { save(parseLayout(DEFAULT_LAYOUT)) }, Modifier.fillMaxWidth(), kind = ButtonKind.Tertiary)
                    }
                }
            }

            Row(Modifier.fillMaxSize().padding(horizontal = pad), horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                when (cols) {
                    3 -> { KCol(0, Modifier.weight(1f)); KCol(1, Modifier.weight(1.45f)); KCol(2, Modifier.weight(1f)) }
                    2 -> { KCol(0, Modifier.weight(1f)); KCol(1, Modifier.weight(1.3f)) }
                    else -> KCol(0, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TopBar(compact: Boolean, editing: Boolean, onEdit: () -> Unit) {
    val c = Canone.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        GlyphBubble(Gly.CHEF, if (compact) 32.dp else 36.dp)
        Text("Cucina", style = if (compact) CanoneType.title3 else CanoneType.title2, color = c.labelPrimary, modifier = Modifier.weight(1f))
        RoundGlass(if (compact) 40.dp else 44.dp, editing, onEdit) {
            if (editing) Icon24(Ico.CHECK, if (isDark()) Color.White else c.accent, Modifier.size(18.dp)) else Glyph(Gly.PENCIL, c.labelPrimary, 18.dp)
        }
    }
}

@Composable
private fun EditBar(w: Widget, cols: Int, col: Int, up: () -> Unit, down: () -> Unit, left: () -> Unit, right: () -> Unit, hide: () -> Unit) {
    val c = Canone.colors
    @Composable
    fun Arrow(t: String, enabled: Boolean, on: () -> Unit) {
        RoundGlass(36.dp, false, { if (enabled) on() }) { Text(t, style = CanoneType.bodyMedium, color = if (enabled) c.labelPrimary else c.labelTertiary) }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = 0.10f)).padding(horizontal = Space.s3, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Glyph(w.glyph, c.accent, 16.dp)
        Text(w.title, style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Arrow("↑", true, up); Arrow("↓", true, down)
        if (cols > 1) { Arrow("←", col > 0, left); Arrow("→", col < cols - 1, right) }
        RoundGlass(36.dp, false, hide) { Icon24(Ico.EYE_OFF, c.labelSecondary, Modifier.size(16.dp)) }
    }
}

@Composable
private fun WidgetBody(id: String, r: Router, b: BodyState, now: Long, compact: Boolean) {
    when (id) {
        "clock" -> ClockCard(now, compact)
        "now" -> NowWidget(r, b, now, compact)
        "today" -> TodayWidget(r, b, now, compact)
        "tomorrow" -> TomorrowCard(b, now, compact)
        "water" -> WaterTile(r, b, compact)
        "timer" -> TimerCard(compact)
        "intake" -> IntakeCard(b, compact)
        "shop" -> ShopCard(b, now)
        "gym" -> GymWidget(b, now)
    }
}

@Composable
private fun Head(text: String, glyph: Int, trailing: String? = null, compact: Boolean = false) {
    val c = Canone.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        GlyphBubble(glyph, if (compact) 30.dp else 34.dp)
        Text(text, style = if (compact) CanoneType.bodyMedium else CanoneType.title3, color = c.labelPrimary, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
    }
}

private fun pad(compact: Boolean): Dp = if (compact) Space.s4 + 2.dp else Space.s5

// ---------------------------------------------------------------- ora

@Composable
private fun ClockCard(now: Long, compact: Boolean) {
    val c = Canone.colors
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 0) {
        Column(Modifier.padding(pad(compact))) {
            Text(
                fmt(now, "HH:mm"), color = c.labelPrimary,
                style = CanoneType.title1.copy(fontSize = if (compact) 64.sp else 96.sp, lineHeight = if (compact) 68.sp else 100.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            )
            Text(cap(fmt(now, "EEEE d MMMM")), style = if (compact) CanoneType.body else CanoneType.title3, color = c.labelSecondary)
        }
    }
}

// ---------------------------------------------------------------- pasti

@Composable
private fun NowWidget(r: Router, b: BodyState, now: Long, compact: Boolean) {
    val today = dayKey(now)
    val s = imminent(b, now) ?: return
    var open by remember(s.id) { mutableStateOf(true) }
    MealCard(s, 1, open, { open = !open }, overline = "Prossimo pasto", big = !compact, footer = {
        if (s.items.isNotEmpty()) CButton("Registra", { r.body.logSlot(s, today) }, Modifier.fillMaxWidth(), kind = ButtonKind.Primary)
    })
}

@Composable
private fun TodayWidget(r: Router, b: BodyState, now: Long, compact: Boolean) {
    val c = Canone.colors
    val today = dayKey(now)
    val slots = daySlots(b, now)
    val cur = imminent(b, now)
    var open by remember(cur?.id) { mutableStateOf(setOfNotNull(cur?.id)) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(Modifier.padding(horizontal = Space.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Text("Oggi", style = if (compact) CanoneType.title3 else CanoneType.title2, color = c.labelPrimary, modifier = Modifier.weight(1f))
            if (b.training(today)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Glyph(Gly.DUMBBELL, c.accent, 16.dp)
                Text("Allenamento", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
            }
        }
        if (slots.isEmpty()) Text("—", style = CanoneType.title3, color = c.labelTertiary)
        slots.forEachIndexed { k, s ->
            val focus = s.id == cur?.id
            MealCard(
                s, k + 1, s.id in open, { open = if (s.id in open) open - s.id else open + s.id },
                overline = if (focus) "Adesso" else null, done = logged(b, s, today), big = focus && !compact,
                footer = { if (focus && s.items.isNotEmpty()) CButton("Registra", { r.body.logSlot(s, today) }, Modifier.fillMaxWidth(), kind = ButtonKind.Primary) },
            )
        }
    }
}

/** Il pranzo di domani da portare in università, così si prepara la sera. */
@Composable
private fun TomorrowCard(b: BodyState, now: Long, compact: Boolean) {
    val tomorrow = now + 86_400_000L
    val lunch = daySlots(b, tomorrow).firstOrNull { it.meal == 1 } ?: return
    var open by remember { mutableStateOf(false) }
    MealCard(lunch, 2, open, { open = !open }, overline = "Domani · " + cap(fmt(tomorrow, "EEEE")), big = !compact)
}

// ---------------------------------------------------------------- acqua

@Composable
private fun WaterTile(r: Router, b: BodyState, compact: Boolean) {
    val c = Canone.colors
    val today = dayKey()
    val ml = b.water[today] ?: 0
    val goal = b.goals.water.coerceAtLeast(500)
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 3) {
        Column(Modifier.padding(pad(compact)), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Acqua", Gly.DROP, compact = compact)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(String.format(Locale.ITALY, "%.1f", ml / 1000f), style = CanoneType.title1.copy(fontSize = if (compact) 44.sp else 56.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = c.labelPrimary)
                Text(String.format(Locale.ITALY, " / %.1f L", goal / 1000f), style = CanoneType.title3, color = c.labelTertiary, modifier = Modifier.padding(bottom = 8.dp))
            }
            val glasses = (goal / 200).coerceIn(1, 15)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(glasses) { k ->
                    val full = ((ml - k * 200) / 200f).coerceIn(0f, 1f)
                    Box(
                        Modifier.weight(1f).height(if (compact) 24.dp else 30.dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 9.dp, bottomEnd = 9.dp)).background(c.bgSunken),
                        contentAlignment = Alignment.BottomCenter,
                    ) { Box(Modifier.fillMaxWidth().fillMaxHeight(full).background(c.accent)) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                CButton("−", { r.body.addWater(today, -200) }, enabled = ml > 0)
                CButton("+200 ml", { r.body.addWater(today, 200) }, Modifier.weight(1f), kind = ButtonKind.Primary)
                CButton("+400 ml", { r.body.addWater(today, 400) }, Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------- timer

@Composable
private fun TimerCard(compact: Boolean) {
    val c = Canone.colors
    val ctx = LocalContext.current
    var end by remember { mutableLongStateOf(0L) }
    var left by remember { mutableLongStateOf(0L) }
    var ringing by remember { mutableStateOf(false) }
    val tone = remember { try { RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)) } catch (_: Exception) { null } }
    DisposableEffect(Unit) { onDispose { try { tone?.stop() } catch (_: Exception) {} } }
    LaunchedEffect(end) {
        while (end > 0L) {
            left = (end - System.currentTimeMillis()).coerceAtLeast(0L)
            if (left == 0L) { end = 0L; ringing = true; try { tone?.play() } catch (_: Exception) {}; break }
            delay(250)
        }
    }
    fun stop() { ringing = false; end = 0L; left = 0L; try { tone?.stop() } catch (_: Exception) {} }
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 4, if (ringing) ({ stop() }) else null) {
        Column(Modifier.padding(pad(compact)), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Timer", Gly.TIMER, compact = compact)
            val s = (left + 999) / 1000
            Text(
                "%d:%02d".format(s / 60, s % 60), style = CanoneType.title1.copy(fontSize = if (compact) 44.sp else 56.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = if (ringing) Tint.third else if (end > 0L) c.accent else c.labelTertiary,
            )
            if (ringing) CButton("Ferma", { stop() }, Modifier.fillMaxWidth(), kind = ButtonKind.Primary)
            else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    listOf(1, 5, 10, 15).forEach { m -> CButton("+$m", { end = (if (end > 0L) end else System.currentTimeMillis()) + m * 60_000L }, Modifier.weight(1f)) }
                }
                if (end > 0L) CButton("Annulla", { stop() }, Modifier.fillMaxWidth(), kind = ButtonKind.Tertiary)
            }
        }
    }
}

// ---------------------------------------------------------------- calorie

@Composable
private fun IntakeCard(b: BodyState, compact: Boolean) {
    val c = Canone.colors
    val tot = dayTotal(b.entries, dayKey())
    val g = b.goals
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 5) {
        Column(Modifier.padding(pad(compact)), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Calorie", Gly.TARGET, compact = compact)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s5), verticalAlignment = Alignment.CenterVertically) {
                Ring(if (g.kcal > 0) tot.kcal / g.kcal else 0f, Modifier.size(if (compact) 100.dp else 120.dp), 12f) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tot.kcal.roundToInt().toString(), style = CanoneType.title2.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = c.labelPrimary)
                        Text("/ ${g.kcal}", style = CanoneType.footnote, color = c.labelTertiary)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    MacroBar("Proteine", tot.p, g.p, MacroP)
                    MacroBar("Carboidrati", tot.c, g.c, MacroC)
                    MacroBar("Grassi", tot.f, g.f, MacroF)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- allenamento

@Composable
private fun GymWidget(b: BodyState, now: Long) {
    val c = Canone.colors
    val today = dayKey(now)
    val rt = gymToday(b, today) ?: return
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 6) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Head(rt.name, Gly.DUMBBELL, if (b.training(today)) "Oggi" else "Riposo")
            b.exercises.filter { it.routine == rt.id }.forEach { e ->
                val t = target(e, b.sets, today)
                val n = b.sets.count { it.day == today && exKey(it.name) == exKey(e.name) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Text(e.name, style = CanoneType.body, color = if (n >= e.sets) c.labelTertiary else c.labelPrimary, modifier = Modifier.weight(1f))
                    Text(
                        if (t.kg10 > 0) "${kgS(t.kg10)} kg × ${t.reps}" else "${e.sets} × ${e.lo}–${e.hi}",
                        style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = if (t.up) c.accent else c.labelTertiary,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- spesa

/** Quanto serve da oggi a domenica, sommando le porzioni del piano; le voci prese restano spuntate per la settimana. */
@Composable
private fun ShopCard(b: BodyState, now: Long) {
    val c = Canone.colors
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("kitchen", Context.MODE_PRIVATE) }
    val week = fmt(now, "yyyy-ww")
    var took by remember(week) { mutableStateOf(sp.getStringSet("shop_$week", emptySet())!!.toSet()) }
    val from = dowOf(now)
    val need = remember(b.slots, from) {
        b.slots.filter { it.dow >= from }.flatMap { it.items }.groupBy { it.name }
            .map { (n, l) -> n to l.sumOf { it.grams.toDouble() }.toFloat() }.sortedBy { it.first.lowercase() }
    }
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 7) {
        Column(Modifier.padding(Space.s5)) {
            Head("Spesa fino a domenica", Gly.CART, "${need.count { it.first !in took }}")
            Box(Modifier.height(Space.s2))
            need.forEach { (n, g) ->
                val on = n in took
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).dropClickable({
                        took = if (on) took - n else took + n
                        sp.edit().putStringSet("shop_$week", took).apply()
                    }, corner = 10.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3),
                ) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(if (on) c.accent else c.bgSunken), contentAlignment = Alignment.Center) {
                        if (on) Icon24(Ico.CHECK, Color.White, Modifier.size(13.dp))
                    }
                    Text(n, style = CanoneType.body.copy(textDecoration = if (on) TextDecoration.LineThrough else null), color = if (on) c.labelTertiary else c.labelPrimary, modifier = Modifier.weight(1f))
                    Text(if (g >= 1000f) String.format(Locale.ITALY, "%.1f kg", g / 1000f) else "${g.roundToInt()} g", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                }
            }
        }
    }
}
