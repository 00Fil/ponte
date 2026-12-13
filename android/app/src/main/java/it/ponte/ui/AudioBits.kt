package it.ponte.ui

import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import it.ponte.NotifListener
import kotlin.math.roundToInt

/** Cosa sta suonando ora su questo telefono (serve l'accesso alle notifiche, lo stesso usato per le notifiche sul PC). */
class NowPlaying(val title: String, val artist: String, val app: String, val art: Bitmap?, val playing: Boolean, val controller: MediaController)

val LocalNowPlaying = androidx.compose.runtime.compositionLocalOf<NowPlaying?> { null }

/**
 * Un solo osservatore delle sessioni multimediali per tutta l'app, condiviso da chi mostra il brano in riproduzione.
 * Legge i metadati (e la copertina, che arriva da un altro processo ed è pesante) solo quando cambiano davvero,
 * riduce la copertina una volta sola e aggiorna lo stato solo se qualcosa di visibile è cambiato.
 */
object NowPlayingHub {
    val state = mutableStateOf<NowPlaying?>(null)
    private var users = 0
    private var stop: (() -> Unit)? = null

    fun acquire(ctx: Context) { if (users++ == 0) stop = watch(ctx.applicationContext) }
    fun release() { if (users > 0 && --users == 0) { stop?.invoke(); stop = null; state.value = null } }

    /** Copertina al massimo di 640 px di lato: basta per lo schermo intero e pesa al più 1,6 MB. */
    private fun shrink(b: Bitmap?): Bitmap? {
        if (b == null) return null
        val side = maxOf(b.width, b.height)
        if (side <= 640) return b
        val k = 640f / side
        return try { Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) } catch (_: Throwable) { null }
    }

    private fun watch(ctx: Context): () -> Unit {
        val msm = ctx.getSystemService(MediaSessionManager::class.java)
        val comp = ComponentName(ctx, NotifListener::class.java)
        val main = Handler(Looper.getMainLooper())
        val labels = HashMap<String, String>()
        val meta = HashMap<MediaController, MediaMetadata?>()
        var artSrc: MediaMetadata? = null
        var art: Bitmap? = null
        var ctrl: MediaController? = null
        var all: List<MediaController> = emptyList()
        val cbs = HashMap<MediaController, MediaController.Callback>()
        fun label(pkg: String) = labels.getOrPut(pkg) {
            try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        }
        fun refresh() {
            val c = ctrl
            val m = c?.let { meta.getOrPut(it) { it.metadata } }
            if (c == null || m == null) { if (state.value != null) state.value = null; return }
            if (m !== artSrc) { artSrc = m; art = shrink(m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)) }
            val title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
            val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            val old = state.value
            if (old != null && old.controller === c && old.title == title && old.artist == artist && old.playing == playing && old.art === art) return
            state.value = NowPlaying(title, artist, label(c.packageName), art, playing, c)
        }
        fun choose() {
            ctrl = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: all.firstOrNull { it.packageName == ctrl?.packageName } ?: all.firstOrNull()
            refresh()
        }
        fun pick(list: List<MediaController>?) {
            val next = list.orEmpty()
            // la stessa lista di sessioni di prima: niente da riregistrare, basta riscegliere
            if (next.size == all.size && next.zip(all).all { (a, b) -> a.sessionToken == b.sessionToken }) { choose(); return }
            cbs.forEach { (c, cb) -> try { c.unregisterCallback(cb) } catch (_: Exception) {} }
            cbs.clear(); meta.clear()
            all = next
            all.forEach { c ->
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) { meta[c] = metadata; choose() }
                    override fun onPlaybackStateChanged(state: PlaybackState?) = choose()
                    override fun onSessionDestroyed() { all = all - c; meta.remove(c); choose() }
                }
                c.registerCallback(cb, main); cbs[c] = cb
            }
            choose()
        }
        val l = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }
        try { msm.addOnActiveSessionsChangedListener(l, comp, main); pick(msm.getActiveSessions(comp)) } catch (_: SecurityException) {}
        // rete di sicurezza: alcune app non avvisano dei cambi, si riallinea ogni 3 secondi
        val poll = object : Runnable { override fun run() { try { pick(msm.getActiveSessions(comp)) } catch (_: Exception) {}; main.postDelayed(this, 3000) } }
        main.postDelayed(poll, 3000)
        return {
            main.removeCallbacks(poll)
            try { msm.removeOnActiveSessionsChangedListener(l) } catch (_: Exception) {}
            cbs.forEach { (c, cb) -> try { c.unregisterCallback(cb) } catch (_: Exception) {} }
            cbs.clear(); meta.clear(); art = null; artSrc = null
        }
    }
}

@Composable
fun rememberNowPlaying(): NowPlaying? {
    val ctx = LocalContext.current
    DisposableEffect(Unit) { NowPlayingHub.acquire(ctx); onDispose { NowPlayingHub.release() } }
    return NowPlayingHub.state.value
}

/** Dove esce l'audio adesso: le cuffie Bluetooth se ci sono, altrimenti l'altoparlante. */
fun outputName(ctx: Context): String {
    val am = ctx.getSystemService(AudioManager::class.java)
    val bt = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }
    return bt?.productName?.toString()?.ifBlank { null } ?: if (bt != null) "Cuffie" else "Altoparlante"
}

/** Batteria delle cuffie collegate (Android la espone solo con un metodo nascosto: se non c'è, null). */
fun headphonesBattery(ctx: Context, address: String): Int? = try {
    val dev = ctx.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(address)
    (dev.javaClass.getMethod("getBatteryLevel").invoke(dev) as Int).takeIf { it in 0..100 }
} catch (_: Exception) { null }

/**
 * Cursore a sola linea (niente pallino): la pista si ispessisce mentre la tocchi o trascini, come su iOS.
 * Mentre trascini segue il dito senza aspettare nessuno (valore locale, nessun ritorno indietro); [onFinish] scatta al rilascio.
 * Fuori dal trascinamento il valore esterno scorre in modo continuo invece di saltare ad ogni aggiornamento.
 */
@Composable
fun DropSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, onFinish: ((Float) -> Unit)? = null) {
    val c = Canone.colors
    var active by remember { mutableStateOf(false) }
    var local by remember { androidx.compose.runtime.mutableFloatStateOf(value) }
    val anim = remember { androidx.compose.animation.core.Animatable(value) }
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    val finish by androidx.compose.runtime.rememberUpdatedState(onFinish)
    androidx.compose.runtime.LaunchedEffect(value) { if (!active) anim.animateTo(value, androidx.compose.animation.core.tween(450, easing = androidx.compose.animation.core.LinearEasing)) }
    androidx.compose.runtime.LaunchedEffect(active) { if (!active) anim.snapTo(local) }
    val thick by androidx.compose.animation.core.animateDpAsState(if (active) 12.dp else 6.dp, androidx.compose.animation.core.spring(0.7f, 420f), label = "pista")
    val track = c.labelPrimary.copy(alpha = 0.12f)
    val fill = if (active) c.labelPrimary else c.labelSecondary
    Box(
        modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                active = true
                local = (down.position.x / size.width).coerceIn(0f, 1f)
                change(local)
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    ch.consume()
                    local = (ch.position.x / size.width).coerceIn(0f, 1f)
                    change(local)
                }
                active = false
                finish?.invoke(local)
            }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        // il riempimento si disegna in fase di disegno: niente ricomposizione ad ogni pixel
        Box(
            Modifier.fillMaxWidth().height(thick).clip(CircleShape).drawBehind {
                drawRect(track)
                val f = (if (active) local else anim.value).coerceIn(0f, 1f)
                drawRect(fill, size = androidx.compose.ui.geometry.Size(size.width * f, size.height))
            },
        )
    }
}

/**
 * Comandi del player come la barra delle schede: una capsula di vetro con le icone dentro e una lente (la bolla) che compare sotto il dito,
 * si gonfia con una molla, ti segue se trascini e rifrange le icone. Al rilascio scatta il comando sotto la bolla.
 */
@Composable
fun GlassTransport(kinds: List<Int>, onClick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Canone.colors
    val dark = isDark()
    val n = kinds.size
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val follow = remember { androidx.compose.animation.core.Animatable(1f) }
    val bubble = remember { androidx.compose.animation.core.Animatable(0f) }
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val dens = LocalDensity.current
    val onC by androidx.compose.runtime.rememberUpdatedState(onClick)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.androidx_widthIn(300.dp).fillMaxWidth().height(64.dp)) {
        val pad = 4.dp
        val itemW = (maxWidth - pad * 2) / n
        val h = maxHeight - pad * 2
        Box(
            Modifier.fillMaxSize().drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }
                .clip(CircleShape).background(c.labelPrimary.copy(alpha = 0.07f)).drop(dark),
        ) {
            Row(
                Modifier.fillMaxSize().padding(pad).pointerInput(n) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val itemPx = size.width / n
                        fun toTab(x: Float) = (x / itemPx - 0.5f).coerceIn(0f, (n - 1).toFloat())
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        scope.launch { follow.snapTo(toTab(down.position.x)); bubble.animateTo(1f, androidx.compose.animation.core.spring(0.62f, 380f)) }
                        var lastX = down.position.x
                        var lastTab = Math.round(toTab(lastX))
                        drag(down.id) { ch ->
                            ch.consume()
                            lastX = ch.position.x
                            val t = Math.round(toTab(lastX))
                            if (t != lastTab) { lastTab = t; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
                            scope.launch { follow.animateTo(toTab(lastX), Goccia.follow) }
                        }
                        val idx = Math.round(toTab(lastX)).coerceIn(0, n - 1)
                        scope.launch { follow.animateTo(idx.toFloat(), Goccia.settle); bubble.animateTo(0f, androidx.compose.animation.core.spring(0.8f, 240f)) }
                        onC(idx)
                    }
                },
            ) {
                kinds.forEach { k -> Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { MediaIcon(k, c.labelPrimary, Modifier.size(24.dp)) } }
            }
        }
        Box(Modifier.fillMaxSize().padding(pad)) {
            Box(
                Modifier.graphicsLayer {
                    translationX = follow.value * itemW.toPx()
                    val b = bubble.value
                    val sc = 0.8f + 0.44f * b.coerceIn(0f, 1.2f)
                    scaleX = sc; scaleY = 0.9f + 0.18f * b.coerceIn(0f, 1.2f)
                    alpha = b.coerceIn(0f, 1f)
                },
            ) {
                Glass(
                    layer, { Offset(with(dens) { pad.toPx() + follow.value * itemW.toPx() }, with(dens) { pad.toPx() }) },
                    itemW, h, edge = 9.dp, amount = 7.dp, aberr = 0.30f, sat = 1.3f, magnify = 0f, blur = 0.dp,
                )
                Box(Modifier.size(itemW, h).drop(dark, tint = Color.Transparent))
            }
        }
    }
}

private fun Modifier.androidx_widthIn(max: androidx.compose.ui.unit.Dp) = this.then(Modifier.widthIn(max = max))

/** Icone dei controlli multimediali, disegnate. kind: 0 indietro, 1 play, 2 pausa, 3 avanti. */
@Composable
fun MediaIcon(kind: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun tri(x0: Float, x1: Float) = Path().apply { moveTo(x0, h * 0.2f); lineTo(x1, h * 0.5f); lineTo(x0, h * 0.8f); close() }
        when (kind) {
            1 -> drawPath(tri(w * 0.3f, w * 0.8f), color)
            2 -> { drawRoundRect(color, Offset(w * 0.25f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.17f, h * 0.6f), androidx.compose.ui.geometry.CornerRadius(3f)); drawRoundRect(color, Offset(w * 0.58f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.17f, h * 0.6f), androidx.compose.ui.geometry.CornerRadius(3f)) }
            3 -> { drawPath(tri(w * 0.15f, w * 0.6f), color); drawRect(color, Offset(w * 0.66f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.6f)) }
            else -> { drawPath(Path().apply { moveTo(w * 0.85f, h * 0.2f); lineTo(w * 0.4f, h * 0.5f); lineTo(w * 0.85f, h * 0.8f); close() }, color); drawRect(color, Offset(w * 0.22f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.12f, h * 0.6f)) }
        }
    }
}


@Composable
fun SpeakerIcon(loud: Boolean, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        drawPath(Path().apply { moveTo(w * .1f, h * .38f); lineTo(w * .32f, h * .38f); lineTo(w * .56f, h * .18f); lineTo(w * .56f, h * .82f); lineTo(w * .32f, h * .62f); lineTo(w * .1f, h * .62f); close() }, color)
        if (loud) drawArc(color, -42f, 84f, false, Offset(w * .42f, h * .24f), androidx.compose.ui.geometry.Size(w * .46f, h * .52f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * .08f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}

private fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/**
 * Player in stile iOS, una sola scheda: copertina grande con sfondo sfocato dalla copertina, titolo e artista, avanzamento, comandi
 * e volume in fondo. [footer] aggiunge una riga (dove esce l'audio, ecc.).
 */
@Composable
fun PlayerCard(np: NowPlaying, modifier: Modifier = Modifier, footer: (@Composable () -> Unit)? = null) {
    val c = Canone.colors
    val ctx = LocalContext.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.xl)
    val am = remember { ctx.getSystemService(android.media.AudioManager::class.java) }
    val maxVol = remember { am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var vol by remember { androidx.compose.runtime.mutableIntStateOf(am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1200); vol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) } }
    val dur = np.controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
    var pos by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var seeking by remember { mutableStateOf(false) }
    val scopeP = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(np.controller, np.title, np.playing) {
        while (true) {
            val st = np.controller.playbackState
            if (!seeking) pos = when {
                st == null -> 0L
                st.state == android.media.session.PlaybackState.STATE_PLAYING -> st.position + ((android.os.SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                else -> st.position
            }.coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
            kotlinx.coroutines.delay(500)
        }
    }
    val tc = np.controller.transportControls
    val cardLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var cardPos by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.fillMaxWidth().onGloballyPositioned { cardPos = it.positionInRoot() }.clip(shape).border(androidx.compose.foundation.BorderStroke(1.dp, c.lineSeparator), shape)) {
      // sfondo registrato: le bolle dei comandi lo rifrangono come la bolla della barra
      Box(Modifier.matchParentSize().drawWithContent { cardLayer.record { this@drawWithContent.drawContent() }; drawLayer(cardLayer) }) {
        Box(Modifier.matchParentSize().background(c.bgSurface))
        np.art?.let {
            androidx.compose.foundation.Image(
                it.asImageBitmap(), null,
                Modifier.matchParentSize().then(if (android.os.Build.VERSION.SDK_INT >= 31) Modifier.blur(46.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle) else Modifier).alpha(0.55f),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            )
            Box(Modifier.matchParentSize().background(c.bgSurface.copy(alpha = 0.45f)))
        }
      }
        Column(Modifier.fillMaxWidth().padding(Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                Box(Modifier.size(84.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(Radius.lg)).background(c.labelPrimary.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
                    np.art?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                        ?: TabGlyph(4, c.labelTertiary, false, Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f)) {
                    androidx.compose.material3.Text(np.title.ifEmpty { "Senza titolo" }, style = CanoneType.callout.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = c.labelPrimary, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    androidx.compose.material3.Text(np.artist, style = CanoneType.body, color = c.labelSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    androidx.compose.material3.Text(np.app, style = CanoneType.footnote, color = c.labelTertiary, maxLines = 1)
                }
            }
            if (dur > 0) Column {
                DropSlider(pos.toFloat() / dur, { f -> seeking = true; pos = (f * dur).toLong() }, onFinish = { f ->
                    pos = (f * dur).toLong(); tc.seekTo(pos)
                    scopeP.launch { kotlinx.coroutines.delay(900); seeking = false }
                })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    androidx.compose.material3.Text(clock(pos), style = CanoneType.footnote, color = c.labelTertiary)
                    androidx.compose.material3.Text("−" + clock(dur - pos), style = CanoneType.footnote, color = c.labelTertiary)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                BubbleButton(cardLayer, { cardPos }, 0, 52.dp) { tc.skipToPrevious() }
                BubbleButton(cardLayer, { cardPos }, if (np.playing) 2 else 1, 68.dp) { if (np.playing) tc.pause() else tc.play() }
                BubbleButton(cardLayer, { cardPos }, 3, 52.dp) { tc.skipToNext() }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                SpeakerIcon(false, c.labelTertiary, Modifier.size(18.dp))
                DropSlider(vol.toFloat() / maxVol, { f ->
                    val v = (f * maxVol).roundToInt().coerceIn(0, maxVol)
                    if (v != vol) { vol = v; am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, v, 0) }
                }, Modifier.weight(1f))
                SpeakerIcon(true, c.labelTertiary, Modifier.size(18.dp))
            }
            footer?.invoke()
        }
    }
}


/**
 * Tasto-bolla: costruito come la bolla della barra sulla pagina corrente. È una lente rotonda che rifrange lo sfondo registrato in [layer]
 * (la scheda), con il bordo di vetro sopra e l'icona; premuta si gonfia con la molla della barra.
 */
@Composable
fun BubbleButton(layer: androidx.compose.ui.graphics.layer.GraphicsLayer, layerPos: () -> Offset, kind: Int, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val c = Canone.colors
    val dark = isDark()
    val t = rememberDropTouch()
    var pos by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.size(size).onGloballyPositioned { pos = it.positionInRoot() }.dropGestures(t, onClick)
            .graphicsLayer { val p = t.press.value; val s = 1f + 0.20f * p; scaleX = s; scaleY = 1f + 0.16f * p },
        contentAlignment = Alignment.Center,
    ) {
        Glass(layer, { pos - layerPos() }, size, size, edge = 10.dp, amount = 8.dp, aberr = 0.30f, sat = 1.3f, magnify = 0f, blur = 0.dp)
        Box(Modifier.size(size).drop(dark, tint = Color.Transparent, press = { t.press.value }, touch = t))
        MediaIcon(kind, c.labelPrimary, Modifier.size(size * 0.36f))
    }
}

/** Musica in un quadrato per la Home: copertina sfocata sullo sfondo, titolo e tre tasti-bolla. Un tocco fuori dai tasti apre Audio. */
@Composable
fun MusicSquare(np: NowPlaying, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val c = Canone.colors
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.xl)
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    var cardPos by remember { mutableStateOf(Offset.Zero) }
    val tc = np.controller.transportControls
    Box(modifier.onGloballyPositioned { cardPos = it.positionInRoot() }.clip(shape).border(androidx.compose.foundation.BorderStroke(1.dp, c.lineSeparator), shape).dropClickable(onOpen)) {
        Box(Modifier.matchParentSize().drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) {
            Box(Modifier.matchParentSize().background(c.bgSurface))
            np.art?.let {
                androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.matchParentSize().alpha(0.85f), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.25f to Color.Transparent, 1f to c.bgSurface.copy(alpha = 0.92f))))
            }
        }
        Column(Modifier.matchParentSize().padding(Space.s3), verticalArrangement = Arrangement.Bottom) {
            androidx.compose.material3.Text(np.title.ifEmpty { "Senza titolo" }, style = CanoneType.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = c.labelPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            androidx.compose.material3.Text(np.artist, style = CanoneType.footnote, color = c.labelSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = Space.s2), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                BubbleButton(layer, { cardPos }, 0, 38.dp) { tc.skipToPrevious() }
                BubbleButton(layer, { cardPos }, if (np.playing) 2 else 1, 48.dp) { if (np.playing) tc.pause() else tc.play() }
                BubbleButton(layer, { cardPos }, 3, 38.dp) { tc.skipToNext() }
            }
        }
    }
}
