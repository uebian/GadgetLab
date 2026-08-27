package me.bocheng.gadgetlab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import me.bocheng.gadgetlab.ui.GadgetLabApp
import me.bocheng.gadgetlab.ui.theme.GadgetLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GadgetLabTheme {
                GadgetLabApp(
                    rootSessionManager =
                        (application as GadgetLabApplication).rootSessionManager,
                    onExit = ::finishAndRemoveTask,
                )
            }
        }
    }
}
