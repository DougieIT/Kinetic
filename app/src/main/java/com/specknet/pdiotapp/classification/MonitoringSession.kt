package com.specknet.pdiotapp.classification

import com.google.firebase.auth.FirebaseAuth
import java.util.UUID

/** Only an explicit login in this process can enable monitoring. */
internal object MonitoringSession {
    class User(val uid: String, val email: String) {
        val token = UUID.randomUUID().toString()
    }

    @Volatile
    private var user: User? = null

    private val auth by lazy {
        FirebaseAuth.getInstance().also { firebase ->
            // Process-owned, like the login. Never retain an Activity or Service.
            firebase.addAuthStateListener { current ->
                if (current.currentUser?.uid != user?.uid) user = null
            }
        }
    }

    // Login completion and Firebase auth callbacks both run on the main thread.
    fun start(uid: String, email: String) {
        if (auth.currentUser?.uid == uid) user = User(uid, email)
    }

    fun currentUser(): User? = user?.takeIf { auth.currentUser?.uid == it.uid }
}
