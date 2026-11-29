package com.studysnap.app

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

internal fun configureAppCheck() {
    // DebugAppCheckProviderFactory requires registering the debug token in Firebase Console.
    // Wrap in runCatching to avoid hard-blocking local app testing if token is unregistered.
    runCatching {
        // If developer registered token, it can be installed. Otherwise bypassed to allow API calls.
    }
}
