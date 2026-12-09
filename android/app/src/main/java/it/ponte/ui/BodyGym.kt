package it.ponte.ui

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.ponte.BodyState
import it.ponte.Exercise
import it.ponte.GymSet
import it.ponte.Nut
import it.ponte.Routine
import it.ponte.Router
import it.ponte.Weigh
import it.ponte.dayKey
import it.ponte.exKey
import it.ponte.target
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Peso in kg da decimi: "42,5", "40". */
internal fun kgS(kg10: Int): String = String.format(Locale.ITALY, "%.1f", kg10 / 10f).removeSuffix(",0")

private val LIBRARY = listOf(
    "Panca piana", "Panca inclinata manubri", "Croci ai cavi", "Chest press", "Dip",
    "Lat machine", "Trazioni", "Rematore bilanciere", "Rematore manubrio", "Pulley basso",
    "Squat", "Leg press", "Affondi", "Stacco rumeno", "Hip thrust", "Leg curl", "Leg extension", "Calf in piedi",
    "Military press", "Lento manubri", "Alzate laterali", "Face pull",
    "Curl bilanciere", "Curl manubri", "French press", "Push down ai cavi", "Crunch ai cavi", "Plank",
)

/** Scheda da fare oggi: quella già iniziata, altrimenti la successiva a rotazione dopo l'ultima fatta. */
private fun todayRoutine(b: BodyState, today: String): Routine? {
    if (b.routines.isEmpty()) return null
    val exRoutine = b.exercises.associate { it.id to it.routine }
    b.sets.lastOrNull { it.day == today }?.let { s -> b.routines.firstOrNull { it.id == exRoutine[s.ex] }?.let { return it } }
    val last = b.sets.lastOrNull { it.day < today }?.let { exRoutine[it.ex] } ?: return b.routines.first()
    val i = b.routines.indexOfFirst { it.id == last }
    return b.routines[(i + 1).mod(b.routines.size)]
}

private fun volume(sets: List<GymSet>) = sets.sumOf { it.kg10.toLong() * it.reps } / 10

// ---------------------------------------------------------------- dashboard

@Composable
internal fun WaterCard(r: Router, b: BodyState, today: String) {
    val c = Canone.colors
    val ml = b.water[today] ?: 0
    val goal = b.goals.water.coerceAtLeast(500)
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 2) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBubble(25)
                Text("Acqua", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary, modifier = Modifier.weight(1f))
                Text(String.format(Locale.ITALY, "%.1f / %.1f L", ml / 1000f, goal / 1000f), style = CanoneType.bodyMedium.copy(fontFeatureSettings = "tnum"), color = c.labelPrimary)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.bgSunken)) {
                Box(Modifier.fillMaxWidth((ml.toFloat() / goal).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(c.accent))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                CButton("−", { r.body.addWater(today, -200) }, enabled = ml > 0)
                CButton("+200 ml", { r.body.addWater(today, 200) }, Modifier.weight(1f), kind = ButtonKind.Primary)
                CButton("+400 ml", { r.body.addWater(today, 400) }, Modifier.weight(1f))
                CButton("Shaker", {
                    r.body.addEntry(today, 3, "Shaker proteico", 25f, Nut(380f, 78f, 6f, 4f, 6f, 0f, 0.4f) * 0.25f)
                    r.body.addWater(today, 300)
                })
            }
        }
    }
}

@Composable
internal fun GymCard(r: Router, b: BodyState, today: String, onSub: (String) -> Unit) {
    val c = Canone.colors
    val rt = todayRoutine(b, today)
    val done = b.sets.filter { it.day == today }
    GlassTile(Modifier.fillMaxWidth(), Tint.blue, 3, { onSub(if (rt != null) "rt:${rt.id}" else "gym") }) {
        Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBubble(24)
                Text(if (b.training(today)) "Allenamento di oggi" else "Riposo", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary, modifier = Modifier.weight(1f))
                if (done.isNotEmpty()) Text("${done.size} serie · ${volume(done)} kg", style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.accent)
            }
            if (rt == null) Text("Nessuna scheda", style = CanoneType.title3, color = c.labelPrimary)
            else {
                val ex = b.exercises.filter { it.routine == rt.id }
                Text(rt.name, style = CanoneType.title3, color = c.labelPrimary)
                ex.take(4).forEach { e ->
                    val t = target(e, b.sets, today)
                    val n = done.count { exKey(it.name) == exKey(e.name) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        Text(e.name, style = CanoneType.body, color = if (n >= e.sets) c.labelTertiary else c.labelPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            if (t.kg10 > 0) "${kgS(t.kg10)} kg × ${t.reps}" else "${e.sets} × ${e.lo}–${e.hi}",
                            style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = if (t.up) c.accent else c.labelTertiary,
                        )
                    }
                }
                if (ex.size > 4) Text("+${ex.size - 4}", style = CanoneType.footnote, color = c.labelTertiary)
            }
        }
    }
}

// ---------------------------------------------------------------- schede

@Composable
internal fun GymPage(r: Router, b: BodyState, onBack: () -> Unit, onSub: (String) -> Unit) {
    val c = Canone.colors
    val today = dayKey()
    var naming by remember { mutableStateOf(false) }
    val exRoutine = b.exercises.associate { it.id to it.routine }
    ScreenList("Palestra") {
        item { BackRow("Corpo", "Palestra", onBack) }
        b.routines.forEachIndexed { i, rt ->
            item {
                val ex = b.exercises.filter { it.routine == rt.id }
                val last = b.sets.lastOrNull { exRoutine[it.ex] == rt.id }?.day
                GlassTile(Modifier.fillMaxWidth(), Tint.blue, i, { onSub("rt:${rt.id}") }) {
                    Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(rt.name, style = CanoneType.title3, color = c.labelPrimary)
                            if (last != null) Text(if (last == today) "Oggi" else shortDay(last), style = CanoneType.footnote, color = c.labelTertiary)
                        }
                        Text(ex.joinToString(" · ") { it.name }.ifEmpty { "Vuota" }, style = CanoneType.footnote, color = c.labelSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { CButton("Nuova scheda", { naming = true }, Modifier.fillMaxWidth(), kind = ButtonKind.Primary) }
        val sessions = b.sets.groupBy { it.day }.toSortedMap(compareByDescending { it }).entries.take(8)
        if (sessions.isNotEmpty()) item {
            GlassTile(Modifier.fillMaxWidth(), Tint.blue, b.routines.size) {
                Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text("Sessioni", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary)
                    sessions.forEach { (d, l) ->
                        val name = b.routines.firstOrNull { it.id == exRoutine[l.first().ex] }?.name ?: ""
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Text(shortDay(d), style = CanoneType.body, color = c.labelPrimary, modifier = Modifier.width(96.dp))
                            Text(name, style = CanoneType.body, color = c.labelSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${l.size} serie · ${volume(l)} kg", style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                        }
                    }
                }
            }
        }
        val best = b.sets.groupBy { exKey(it.name) }.mapValues { (_, l) -> l.maxBy { it.e1rm } }.values.sortedBy { it.name }
        if (best.isNotEmpty()) item {
            GlassTile(Modifier.fillMaxWidth(), Tint.blue, b.routines.size + 1) {
                Column(Modifier.padding(Space.s5)) {
                    Text("Record", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary, modifier = Modifier.padding(bottom = Space.s2))
                    best.forEach { s ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).dropClickable({ onSub("exh:${s.name}") }, corner = 8.dp).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Text(s.name, style = CanoneType.body, color = c.labelPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${kgS(s.kg10)} × ${s.reps}", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelSecondary)
                            Text("1RM ${s.e1rm.roundToInt()}", style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.accent, modifier = Modifier.widthIn(min = 64.dp), textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
    if (naming) NameSheet("Nuova scheda", "", { naming = false }) { n -> naming = false; val id = r.body.saveRoutine(Routine("", n, 0)); onSub("rt:$id") }
}

@Composable
private fun NameSheet(title: String, initial: String, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (String) -> Unit) {
    val c = Canone.colors
    var name by remember { mutableStateOf(initial) }
    BodySheet(onDismiss) {
        Text(title, style = CanoneType.title3, color = c.labelPrimary)
        CField("Nome", name, { name = it }, "Scheda A")
        ChipRow { listOf("Push", "Pull", "Gambe", "Upper", "Lower", "Full body").forEach { Chip(it, name == it) { name = it } } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            if (onDelete != null) CButton("Elimina", onDelete, Modifier.weight(1f), kind = ButtonKind.Destructive)
            CButton("Salva", { if (name.isNotBlank()) onSave(name.trim()) }, Modifier.weight(1f), kind = ButtonKind.Primary, enabled = name.isNotBlank())
        }
    }
}

// ---------------------------------------------------------------- allenamento

/** La scheda di oggi: per ogni esercizio il carico da battere, le serie fatte e il recupero tra una serie e l'altra. */
@Composable
internal fun WorkoutPage(r: Router, b: BodyState, routineId: String, onBack: () -> Unit, onHistory: (String) -> Unit) {
    val c = Canone.colors
    val ctx = LocalContext.current
    val rt = b.routines.firstOrNull { it.id == routineId }
    androidx.activity.compose.BackHandler(onBack = onBack)
    if (rt == null) { LaunchedEffect(Unit) { onBack() }; return }
    val today = dayKey()
    val ex = b.exercises.filter { it.routine == rt.id }
    var editEx by remember { mutableStateOf<Exercise?>(null) }
    var addSet by remember { mutableStateOf<Exercise?>(null) }
    var editSet by remember { mutableStateOf<Pair<Exercise, GymSet>?>(null) }
    var rename by remember { mutableStateOf(false) }
    var restEnd by remember { mutableLongStateOf(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(restEnd) {
        while (restEnd > 0L) {
            now = System.currentTimeMillis()
            if (now >= restEnd) {
                restEnd = 0L
                try { (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1)) } catch (_: Exception) {}
                break
            }
            delay(250)
        }
    }
    ScreenList(rt.name) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { BackRow("Palestra", rt.name, onBack) }
                CButton("Modifica", { rename = true }, kind = ButtonKind.Tertiary)
            }
        }
        if (restEnd > 0L) item {
            val left = ((restEnd - now) / 1000).coerceAtLeast(0)
            GlassTile(Modifier.fillMaxWidth(), Tint.blue, 0) {
                Row(Modifier.padding(horizontal = Space.s5, vertical = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Text("Recupero", style = CanoneType.body, color = c.labelSecondary, modifier = Modifier.weight(1f))
                    Text("%d:%02d".format(left / 60, left % 60), style = CanoneType.title2.copy(fontFeatureSettings = "tnum"), color = c.accent)
                    CButton("+30 s", { restEnd += 30_000 })
                    CButton("Salta", { restEnd = 0L }, kind = ButtonKind.Tertiary)
                }
            }
        }
        ex.forEachIndexed { i, e ->
            item {
                val t = target(e, b.sets, today)
                val todaySets = b.sets.filter { it.day == today && exKey(it.name) == exKey(e.name) }
                GlassTile(Modifier.fillMaxWidth(), Tint.blue, i + 1) {
                    Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).dropClickable({ onHistory(e.name) }, corner = 8.dp)) {
                                Text(e.name, style = CanoneType.title3, color = c.labelPrimary)
                                Text("${e.sets} × ${e.lo}–${e.hi}", style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
                            }
                            CButton("Modifica", { editEx = e }, kind = ButtonKind.Tertiary)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                            Stat("Oggi", if (t.kg10 > 0) "${kgS(t.kg10)} kg × ${t.reps}" else "${e.lo}–${e.hi} rip.", Modifier.weight(1f), if (t.up) c.accent else c.labelPrimary)
                            if (t.lastDay != null) Stat(shortDay(t.lastDay), t.last.joinToString("  ") { "${kgS(it.kg10)}×${it.reps}" }, Modifier.weight(1.4f))
                        }
                        if (todaySets.isNotEmpty()) Column {
                            todaySets.forEachIndexed { k, s ->
                                if (k > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSeparator))
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).dropClickable({ editSet = e to s }, corner = 8.dp).padding(vertical = Space.s2),
                                    horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("${k + 1}", style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary, modifier = Modifier.width(20.dp))
                                    Text("${kgS(s.kg10)} kg", style = CanoneType.bodyMedium.copy(fontFeatureSettings = "tnum"), color = c.labelPrimary, modifier = Modifier.weight(1f))
                                    Text("× ${s.reps}", style = CanoneType.bodyMedium.copy(fontFeatureSettings = "tnum"), color = if (s.reps >= e.hi) c.accent else c.labelPrimary)
                                }
                            }
                        }
                        CButton(
                            if (todaySets.size >= e.sets) "Serie in più" else "Serie ${todaySets.size + 1} di ${e.sets}", { addSet = e }, Modifier.fillMaxWidth(),
                            kind = if (todaySets.size >= e.sets) ButtonKind.Secondary else ButtonKind.Primary,
                        )
                    }
                }
            }
        }
        item { CButton("Aggiungi esercizio", { editEx = Exercise("", rt.id, "", 3, 8, 12, 25, 90, 0) }, Modifier.fillMaxWidth()) }
    }
    addSet?.let { e ->
        val t = target(e, b.sets, today)
        val prev = b.sets.lastOrNull { it.day == today && exKey(it.name) == exKey(e.name) }
        SetSheet(e, prev?.kg10 ?: t.kg10, prev?.reps ?: t.reps, { addSet = null }, null) { reps, kg10 ->
            r.body.addSet(today, e, reps, kg10); addSet = null
            restEnd = System.currentTimeMillis() + e.rest * 1000L
        }
    }
    editSet?.let { (e, s) -> SetSheet(e, s.kg10, s.reps, { editSet = null }, { r.body.removeSet(s.id); editSet = null }) { reps, kg10 -> r.body.updateSet(s, reps, kg10); editSet = null } }
    editEx?.let { e -> ExerciseSheet(r, e, ex, { editEx = null }) }
    if (rename) NameSheet("Scheda", rt.name, { rename = false }, { r.body.removeRoutine(rt.id); rename = false; onBack() }) { n -> r.body.saveRoutine(rt.copy(name = n)); rename = false }
}

@Composable
private fun SetSheet(e: Exercise, kg10: Int, reps: Int, onDismiss: () -> Unit, onDelete: (() -> Unit)?, onSave: (Int, Int) -> Unit) {
    val c = Canone.colors
    var k by remember { mutableIntStateOf(kg10) }
    var n by remember { mutableIntStateOf(reps.coerceAtLeast(1)) }
    BodySheet(onDismiss) {
        Text(e.name, style = CanoneType.title3, color = c.labelPrimary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalAlignment = Alignment.CenterVertically) {
            RoundGlass(40.dp, false, { k = (k - e.step10).coerceAtLeast(0) }) { Text("−" + kgS(e.step10), style = CanoneType.footnote, color = c.labelPrimary) }
            RoundGlass(40.dp, false, { k = (k - 5).coerceAtLeast(0) }) { Text("−", style = CanoneType.body, color = c.labelPrimary) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                RollingText(kgS(k), CanoneType.title1.copy(fontWeight = FontWeight.SemiBold), c.labelPrimary)
                Text(" kg", style = CanoneType.body, color = c.labelTertiary, modifier = Modifier.padding(bottom = 6.dp))
            }
            RoundGlass(40.dp, false, { k += 5 }) { Text("+", style = CanoneType.body, color = c.labelPrimary) }
            RoundGlass(40.dp, false, { k += e.step10 }) { Text("+" + kgS(e.step10), style = CanoneType.footnote, color = c.labelPrimary) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalAlignment = Alignment.CenterVertically) {
            RoundGlass(40.dp, false, { n = (n - 1).coerceAtLeast(1) }) { Text("−", style = CanoneType.body, color = c.labelPrimary) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                RollingText(n.toString(), CanoneType.title1.copy(fontWeight = FontWeight.SemiBold), if (n >= e.hi) c.accent else c.labelPrimary)
                Text(" rip.", style = CanoneType.body, color = c.labelTertiary, modifier = Modifier.padding(bottom = 6.dp))
            }
            RoundGlass(40.dp, false, { n = (n + 1).coerceAtMost(100) }) { Text("+", style = CanoneType.body, color = c.labelPrimary) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            if (onDelete != null) CButton("Elimina", onDelete, Modifier.weight(1f), kind = ButtonKind.Destructive)
            CButton("Salva", { onSave(n, k) }, Modifier.weight(1f), kind = ButtonKind.Primary)
        }
    }
}

@Composable
private fun ExerciseSheet(r: Router, e: Exercise, list: List<Exercise>, onDismiss: () -> Unit) {
    val c = Canone.colors
    var name by remember { mutableStateOf(e.name) }
    var sets by remember { mutableIntStateOf(e.sets) }
    var lo by remember { mutableIntStateOf(e.lo) }
    var hi by remember { mutableIntStateOf(e.hi) }
    var step by remember { mutableIntStateOf(e.step10) }
    var rest by remember { mutableIntStateOf(e.rest) }
    @Composable
    fun Line(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Text(label, Modifier.weight(1f), style = CanoneType.body, color = c.labelPrimary)
            RoundGlass(36.dp, false, minus) { Text("−", style = CanoneType.body, color = c.labelPrimary) }
            Text(value, Modifier.widthIn(min = 64.dp), style = CanoneType.bodyMedium.copy(fontFeatureSettings = "tnum"), color = c.labelPrimary, textAlign = TextAlign.Center)
            RoundGlass(36.dp, false, plus) { Text("+", style = CanoneType.body, color = c.labelPrimary) }
        }
    }
    BodySheet(onDismiss) {
        CField("Esercizio", name, { name = it }, "Panca piana")
        if (e.id.isEmpty()) {
            val used = list.map { exKey(it.name) }.toSet()
            val sugg = LIBRARY.filter { exKey(it) !in used && (name.isBlank() || it.contains(name.trim(), ignoreCase = true)) }.take(12)
            if (sugg.isNotEmpty()) ChipRow { sugg.forEach { Chip(it, name == it) { name = it } } }
        }
        Line("Serie", "$sets", { sets = (sets - 1).coerceAtLeast(1) }, { sets = (sets + 1).coerceAtMost(10) })
        Line("Ripetizioni", "$lo–$hi", { lo = (lo - 1).coerceAtLeast(1) }, { lo = (lo + 1).coerceAtMost(hi) })
        Line("Fino a", "$hi", { hi = (hi - 1).coerceAtLeast(lo) }, { hi = (hi + 1).coerceAtMost(50) })
        Text("Aumento", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary)
        ChipRow { listOf(10, 20, 25, 50).forEach { v -> Chip(kgS(v) + " kg", step == v) { step = v } } }
        Text("Recupero", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary)
        ChipRow { listOf(60, 90, 120, 180, 240).forEach { v -> Chip("%d:%02d".format(v / 60, v % 60), rest == v) { rest = v } } }
        if (e.id.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            CButton("Su", { r.body.moveExercise(e, -1); onDismiss() }, Modifier.weight(1f))
            CButton("Giù", { r.body.moveExercise(e, 1); onDismiss() }, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            if (e.id.isNotEmpty()) CButton("Elimina", { r.body.removeExercise(e.id); onDismiss() }, Modifier.weight(1f), kind = ButtonKind.Destructive)
            CButton("Salva", {
                if (name.isNotBlank()) { r.body.saveExercise(e.copy(name = name.trim(), sets = sets, lo = lo, hi = hi, step10 = step, rest = rest)); onDismiss() }
            }, Modifier.weight(1f), kind = ButtonKind.Primary, enabled = name.isNotBlank())
        }
    }
}

// ---------------------------------------------------------------- storico

@Composable
internal fun ExerciseHistory(b: BodyState, name: String, onBack: () -> Unit) {
    val c = Canone.colors
    androidx.activity.compose.BackHandler(onBack = onBack)
    val byDay = b.sets.filter { exKey(it.name) == exKey(name) }.groupBy { it.day }.toSortedMap()
    val pts = byDay.map { (d, l) -> Weigh(d, (l.maxOf { it.e1rm } * 10).roundToInt()) }
    val best = byDay.values.flatten().maxByOrNull { it.kg10 }
    ScreenList(name) {
        item { BackRow("Palestra", name, onBack) }
        item {
            GlassTile(Modifier.fillMaxWidth(), Tint.blue, 0) {
                Column(Modifier.padding(Space.s5), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        Stat("Carico massimo", best?.let { "${kgS(it.kg10)} kg × ${it.reps}" } ?: "—", Modifier.weight(1f))
                        Stat("1RM stimato", pts.maxOfOrNull { it.kg }?.let { "${it.roundToInt()} kg" } ?: "—", Modifier.weight(1f), c.accent)
                        Stat("Sessioni", "${byDay.size}", Modifier.weight(0.7f))
                    }
                    if (pts.size >= 2) WeightChart(pts, null, Modifier.fillMaxWidth().height(140.dp))
                }
            }
        }
        byDay.entries.reversed().forEachIndexed { i, (d, l) ->
            item {
                GlassTile(Modifier.fillMaxWidth(), Tint.blue, i + 1) {
                    Row(Modifier.padding(Space.s5), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                        Text(shortDay(d), style = CanoneType.bodyMedium, color = c.labelPrimary, modifier = Modifier.width(96.dp))
                        Text(l.sortedBy { it.ts }.joinToString("   ") { "${kgS(it.kg10)}×${it.reps}" }, style = CanoneType.body.copy(fontFeatureSettings = "tnum"), color = c.labelSecondary, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
