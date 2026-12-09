package it.ponte.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.ponte.MEALS
import it.ponte.Slot

/** Bolla di vetro con un'icona, della grandezza voluta. */
@Composable
internal fun GlyphBubble(glyph: Int, size: Dp = 28.dp, tint: Color = Canone.colors.accent) {
    Box(Modifier.size(size).drop(isDark(), tint = tint.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        TabGlyph(glyph, Color.White, false, Modifier.size(size * 0.57f))
    }
}

/** Icona piccola davanti a un'etichetta, del colore del testo. */
@Composable
internal fun Glyph(glyph: Int, color: Color, size: Dp = 14.dp) = TabGlyph(glyph, color, false, Modifier.size(size))

/** Le righe del pasto com'è scritto nel piano; senza testo, gli alimenti con i grammi. */
@Composable
internal fun MealLines(s: Slot, big: Boolean = false, dim: Boolean = false) {
    val c = Canone.colors
    val body = if (big) CanoneType.title3.copy(fontWeight = FontWeight.Normal) else CanoneType.body
    val lines = s.text.ifEmpty { s.items.map { "-" + num(it.grams) + "g " + it.name } }
    Column(verticalArrangement = Arrangement.spacedBy(if (big) 6.dp else 3.dp)) {
        lines.forEach { raw ->
            val t = raw.trim()
            when {
                t == "/" -> Text("—", style = body, color = c.labelTertiary)
                t.startsWith("-") -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = if (big) 12.dp else 9.dp).size(5.dp).clip(CircleShape).background(if (dim) c.labelTertiary else c.accent))
                    Text(t.removePrefix("-").trim(), style = body, color = if (dim) c.labelTertiary else c.labelPrimary)
                }
                else -> Text(
                    t.removeSuffix(":"),
                    style = body.copy(fontWeight = FontWeight.SemiBold, textDecoration = if (dim) TextDecoration.LineThrough else null),
                    color = if (dim) c.labelTertiary else c.labelPrimary,
                )
            }
        }
    }
}

/** La preparazione, passo per passo. */
@Composable
internal fun PrepSteps(prep: List<String>, big: Boolean = false) {
    val c = Canone.colors
    val body = if (big) CanoneType.title3.copy(fontWeight = FontWeight.Normal) else CanoneType.body
    Column(verticalArrangement = Arrangement.spacedBy(if (big) Space.s3 else Space.s2)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph(Gly.CHEF, c.accent, if (big) 20.dp else 16.dp)
            Text("Preparazione", style = (if (big) CanoneType.bodyMedium else CanoneType.footnote).copy(fontWeight = FontWeight.SemiBold), color = c.accent)
        }
        prep.forEachIndexed { i, p ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(if (big) 26.dp else 22.dp).clip(CircleShape).background(c.bgSunken), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold, fontSize = if (big) 14.sp else 12.sp), color = c.labelSecondary)
                }
                Text(p, style = body, color = c.labelPrimary, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Le porzioni pesate del pasto (quelle che finiscono nel diario), con grammi e calorie. */
@Composable
internal fun Portions(s: Slot, onItem: ((Int) -> Unit)? = null) {
    val c = Canone.colors
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = Space.s1)) {
            Glyph(Gly.SCALE, c.labelSecondary, 15.dp)
            Text("Porzioni", style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.labelSecondary, modifier = Modifier.weight(1f))
            Text("${num(s.total.kcal)} kcal · P ${num(s.total.p)} · C ${num(s.total.c)} · G ${num(s.total.f)}", style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary)
        }
        s.items.forEachIndexed { k, i ->
            val m = if (onItem != null) Modifier.clip(RoundedCornerShape(8.dp)).dropClickable({ onItem(k) }, corner = 8.dp) else Modifier
            Row(Modifier.fillMaxWidth().then(m).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                Text(i.name, style = CanoneType.footnote.copy(fontSize = 14.sp), color = c.labelSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(num(i.grams) + " g", style = CanoneType.footnote.copy(fontSize = 14.sp, fontFeatureSettings = "tnum"), color = c.labelTertiary)
                if (onItem != null) Glyph(Gly.SWAP, c.labelTertiary, 13.dp)
            }
        }
    }
}

/** Acqua da bere con il pasto: goccia e millilitri. */
@Composable
internal fun WaterBadge(ml: Int, big: Boolean = false) {
    if (ml <= 0) return
    val c = Canone.colors
    Row(
        Modifier.clip(CircleShape).background(c.accent.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Glyph(Gly.DROP, c.accent, if (big) 16.dp else 13.dp)
        Text("$ml ml", style = (if (big) CanoneType.body else CanoneType.footnote).copy(fontFeatureSettings = "tnum"), color = c.accent)
    }
}

/**
 * Un pasto da guardare: icona, ora, nome, acqua e righe com'è scritto. Toccando l'intestazione si apre preparazione e porzioni.
 * [overline] sta sopra il nome (es. "Adesso"), [footer] sotto tutto (es. il tasto per registrare).
 */
@Composable
internal fun MealCard(
    s: Slot, index: Int, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, overline: String? = null, done: Boolean = false,
    big: Boolean = false, onItem: ((Int) -> Unit)? = null, footer: (@Composable () -> Unit)? = null,
) {
    val c = Canone.colors
    GlassTile(modifier.fillMaxWidth(), Tint.blue, index, onToggle) {
        Column(Modifier.padding(if (big) Space.s5 else Space.s4 + 2.dp), verticalArrangement = Arrangement.spacedBy(if (big) Space.s4 else Space.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                GlyphBubble(mealGlyph(s.meal, s.label), if (big) 44.dp else 36.dp, if (done) c.labelTertiary else c.accent)
                Column(Modifier.weight(1f)) {
                    if (overline != null) Text(overline, style = CanoneType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent)
                    Text(
                        s.label.ifBlank { MEALS[s.meal] }, style = (if (big) CanoneType.title2 else CanoneType.title3).copy(textDecoration = if (done) TextDecoration.LineThrough else null),
                        color = if (done) c.labelTertiary else c.labelPrimary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Glyph(Gly.CLOCK, c.labelTertiary, 12.dp)
                        Text(
                            hhmm(s.minute) + (if (s.items.isNotEmpty()) "  ·  ${num(s.total.kcal)} kcal" else "") + (if (s.train) "  ·  allenamento" else ""),
                            style = CanoneType.footnote.copy(fontFeatureSettings = "tnum"), color = c.labelTertiary,
                        )
                    }
                }
                WaterBadge(s.water, big)
            }
            MealLines(s, big, done)
            val more = s.prep.isNotEmpty() || s.items.isNotEmpty()
            AnimatedVisibility(expanded && more, enter = fadeIn() + expandVertically(spring(1f, 400f)), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(c.lineSeparator))
                    if (s.prep.isNotEmpty()) PrepSteps(s.prep, big)
                    if (s.items.isNotEmpty()) Portions(s, onItem)
                }
            }
            if (!expanded && more) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (s.prep.isNotEmpty()) { Glyph(Gly.CHEF, c.labelTertiary, 13.dp); Text("Preparazione", style = CanoneType.footnote, color = c.labelTertiary); Box(Modifier.width(6.dp)) }
                if (s.items.isNotEmpty()) { Glyph(Gly.SCALE, c.labelTertiary, 13.dp); Text("Porzioni", style = CanoneType.footnote, color = c.labelTertiary) }
            }
            footer?.invoke()
        }
    }
}
