package com.davide.postalibera

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.davide.postalibera.core.MailCheckWorker
import com.davide.postalibera.core.Notifications
import com.davide.postalibera.ui.PostaApp
import kotlinx.coroutines.flow.MutableStateFlow

/** Destinazione richiesta da una notifica (tab + account). */
object OpenRequest {
    val flow = MutableStateFlow<Pair<String, String?>?>(null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppState.init(this)
        Notifications.ensureChannel(this)
        MailCheckWorker.schedule(this)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            PostaApp(onExit = { finish() })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val tab = intent?.getStringExtra(Notifications.EXTRA_TAB) ?: return
        OpenRequest.flow.value =
            tab to intent.getStringExtra(Notifications.EXTRA_ACCOUNT_ID)
    }
}
