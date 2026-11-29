package com.studysnap.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.firebase.auth.FirebaseUser
import androidx.core.view.WindowCompat
import com.studysnap.app.data.DemoState
import com.studysnap.app.ui.StudySnapApp
import com.studysnap.app.ui.StudySnapTheme

class MainActivity : ComponentActivity() {
    private var sessionKey = "initial"

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("study_session_key", sessionKey)
        super.onSaveInstanceState(outState)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck()
        enableEdgeToEdge(statusBarStyle=SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle=SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        val provider = ViewModelProvider(this)
        sessionKey = savedInstanceState?.getString("study_session_key") ?: "initial"
        var state by mutableStateOf(provider[sessionKey, DemoState::class.java])
        fun attachSessionHandler(target: DemoState) {
            target.onSessionChanged = { user: FirebaseUser?, name: String? ->
                sessionKey = "session-" + java.util.UUID.randomUUID()
                val next = provider[sessionKey, DemoState::class.java]
                attachSessionHandler(next)
                if (user != null) next.activateSession(user, name) else next.root("welcome")
                state = next
            }
        }
        attachSessionHandler(state)
        setContent { StudySnapTheme { StudySnapApp(state) } }
    }
}
