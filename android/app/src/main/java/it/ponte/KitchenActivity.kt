package it.ponte

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import it.ponte.ui.KitchenScreen
import it.ponte.ui.PonteTheme

/** Relay Cucina: solo la parte alimentare, a tutto schermo e con lo schermo sempre acceso, per un tablet in cucina. */
class KitchenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        PonteService.start(this)
        val ready = androidx.compose.runtime.mutableStateOf<Router?>(Ponte.router)
        if (ready.value == null) Thread { val rt = Ponte.ensure(applicationContext); runOnUiThread { ready.value = rt } }.start()
        setContent {
            PonteTheme {
                ready.value?.let { r -> KitchenScreen(r) { startActivity(Intent(this, MainActivity::class.java)) } }
            }
        }
    }
}
