package it.ponte.ui

import android.content.Context
import android.media.RingtoneManager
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ponte.BodyState
import it.ponte.MEALS
import it.ponte.Router
import it.ponte.Slot
import it.ponte.dayKey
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

/**
 * Relay Cucina: il Corpo su un tablet in cucina, a tutto schermo e sempre acceso.
 * Ora, pasti di oggi con quello che c'è da preparare, il pranzo da portare domani, acqua, timer, calorie e spesa della settimana.
 */
@Composable
fun KitchenScreen(r: Router, onSetup: () -> Unit) {
    val c = Canone.colors
    val b by r.body.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000L - now % 1000L) } }
    Box(Modifier.fillMaxSize().background(c.bgCanvas)) {
        if (r.prefs.token.isEmpty()) {
            Column(Modifier.align(Alignment.Center).padding(Space.s6), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                Text("Relay Cucina", style = CanoneType.title1, color = c.labelPrimary)
                CButton("Collega questo tablet", onSetup, kind = ButtonKind.Primary)
            }
            return@Box
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(Space.s5)) {
            val wide = maxWidth >= 840.dp
            if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                Col(Modifier.weight(1f)) { ClockCard(now); WaterTile(r, b); TimerCard() }
                Col(Modifier.weight(1.45f)) { TodayCard(r, b, now); TomorrowCard(b, now) }
                Col(Modifier.weight(1f)) { IntakeCard(b); ShopCard(b, now) }
            } else Col(Modifier.fillMaxSize()) {
                ClockCard(now); TodayCard(r, b, now); WaterTile(r, b); TimerCard(); TomorrowCard(b, now); IntakeCard(b); ShopCard(b, now)
            }
        }
    }
}

@Composable
private fun Col(modifier: Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s5)) { content() }
}

@Composable
private fun Head(text: String, glyph: Int? = null, trailing: String? = null) {
    val c = Canone.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (glyph != null) IconBubble(glyph)
        Text(text, style = CanoneType.body.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
    }
}

// ---------------------------------------------------------------- ora

@Composable
private fun ClockCard(now: Long) {
    val c = Canone.colors
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 0) {
        Column(Modifier.padding(Space.s5)) {
            Text(fmt(now, "HH:mm"), style = CanoneType.title1.copy(fontSize = 88.sp, lineHeight = 92.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = c.labelPrimary)
            Text(cap(fmt(now, "EEEE d MMMM")), style = CanoneType.title3, color = c.labelSecondary)
        }
    }
}

// ---------------------------------------------------------------- oggi

@Composable
private fun TodayCard(r: Router, b: BodyState, now: Long) {
    val c = Canone.colors
    val today = dayKey(now)
    val slots = daySlots(b, now)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val cur = slots.firstOrNull { !logged(b, it, today) && it.minute >= minute - 60 } ?: slots.lastOrNull { !logged(b, it, today) }
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 1) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Da preparare oggi", 23, if (b.training(today)) "Allenamento" else null)
            if (slots.isEmpty()) Text("Nessun pasto nel piano", style = CanoneType.title3, color = c.labelTertiary)
            slots.forEachIndexed { k, s ->
                val done = logged(b, s, today)
                val focus = s.id == cur?.id
                if (k > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSeparator))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Text(
                        hhmm(s.minute), style = (if (focus) CanoneType.title2 else CanoneType.title3).copy(fontFeatureSettings = "tnum"),
                        color = if (done) c.labelTertiary else if (focus) c.accent else c.labelSecondary, modifier = Modifier.width(if (focus) 92.dp else 72.dp),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Text(
                                s.label.ifBlank { MEALS[s.meal] }, style = (if (focus) CanoneType.title2 else CanoneType.title3).copy(textDecoration = if (done) TextDecoration.LineThrough else null),
                                color = if (done) c.labelTertiary else c.labelPrimary, modifier = Modifier.weight(1f),
                            )
                            if (s.items.isNotEmpty()) Text(num(s.total.kcal) + " kcal", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                        }
                        if (focus || !done) s.items.forEach { i ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                                Text(i.name, style = if (focus) CanoneType.title3 else CanoneType.body, color = if (focus) c.labelPrimary else c.labelSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(num(i.grams) + " g", style = (if (focus) CanoneType.title3 else CanoneType.body).copy(fontFeatureSettings = "tnum"), color = if (focus) c.accent else c.labelTertiary)
                            }
                        }
                        if (focus && s.items.isNotEmpty()) CButton("Registra", { r.body.logSlot(s, today) }, Modifier.padding(top = Space.s2), kind = ButtonKind.Primary)
                    }
                }
            }
        }
    }
}

/** Il pranzo di domani da portare in università e la cena di stasera da cucinare in più. */
@Composable
private fun TomorrowCard(b: BodyState, now: Long) {
    val c = Canone.colors
    val tomorrow = now + 86_400_000L
    val lunch = daySlots(b, tomorrow).filter { it.meal == 1 }
    if (lunch.isEmpty() || lunch.all { it.items.isEmpty() }) return
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 2) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Head("Pranzo di domani", 11, cap(fmt(tomorrow, "EEEE")))
            lunch.forEach { s ->
                Text(s.label.ifBlank { MEALS[s.meal] }, style = CanoneType.title3, color = c.labelPrimary)
                s.items.forEach { i ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        Text(i.name, style = CanoneType.body, color = c.labelSecondary, modifier = Modifier.weight(1f))
                        Text(num(i.grams) + " g", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- acqua

@Composable
private fun WaterTile(r: Router, b: BodyState) {
    val c = Canone.colors
    val today = dayKey()
    val ml = b.water[today] ?: 0
    val goal = b.goals.water.coerceAtLeast(500)
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 3) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Acqua", 25)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(String.format(Locale.ITALY, "%.1f", ml / 1000f), style = CanoneType.title1.copy(fontSize = 56.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = c.labelPrimary)
                Text(String.format(Locale.ITALY, " / %.1f L", goal / 1000f), style = CanoneType.title3, color = c.labelTertiary, modifier = Modifier.padding(bottom = 10.dp))
            }
            val glasses = (goal / 200).coerceIn(1, 15)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(glasses) { k ->
                    Box(Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 8.dp, bottomEnd = 8.dp)).background(if ((k + 1) * 200 <= ml) c.accent else c.bgSunken))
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
private fun TimerCard() {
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
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Timer", 16)
            val s = (left + 999) / 1000
            Text(
                "%d:%02d".format(s / 60, s % 60), style = CanoneType.title1.copy(fontSize = 56.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                color = if (ringing) Tint.third else if (end > 0L) c.accent else c.labelTertiary,
            )
            if (ringing) CButton("Ferma", { stop() }, Modifier.fillMaxWidth(), kind = ButtonKind.Primary)
            else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    listOf(1, 5, 10, 15).forEach { m -> CButton("+$m min", { end = (if (end > 0L) end else System.currentTimeMillis()) + m * 60_000L }, Modifier.weight(1f)) }
                }
                if (end > 0L) CButton("Annulla", { stop() }, Modifier.fillMaxWidth(), kind = ButtonKind.Tertiary)
            }
        }
    }
}

// ---------------------------------------------------------------- calorie

@Composable
private fun IntakeCard(b: BodyState) {
    val c = Canone.colors
    val tot = dayTotal(b.entries, dayKey())
    val g = b.goals
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 5) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            Head("Oggi", 23)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s5), verticalAlignment = Alignment.CenterVertically) {
                Ring(if (g.kcal > 0) tot.kcal / g.kcal else 0f, Modifier.size(120.dp), 12f) {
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

// ---------------------------------------------------------------- spesa

/** Quanto serve da oggi a domenica, sommando i pasti del piano; le voci prese restano spuntate per la settimana. */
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
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 6) {
        Column(Modifier.padding(Space.s5)) {
            Head("Spesa fino a domenica", 2, "${need.count { it.first !in took }}")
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
                        if (on) Icon24(Ico.CHECK, androidx.compose.ui.graphics.Color.White, Modifier.size(13.dp))
                    }
                    Text(n, style = CanoneType.body.copy(textDecoration = if (on) TextDecoration.LineThrough else null), color = if (on) c.labelTertiary else c.labelPrimary, modifier = Modifier.weight(1f))
                    Text(if (g >= 1000f) String.format(Locale.ITALY, "%.1f kg", g / 1000f) else "${g.roundToInt()} g", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                }
            }
        }
    }
}
