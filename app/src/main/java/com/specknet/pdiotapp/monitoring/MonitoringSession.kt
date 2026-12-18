package com.specknet.pdiotapp.monitoring

import com.google.firebase.auth.FirebaseAuth
import com.specknet.pdiotapp.BuildConfig
import java.util.UUID

/** Release builds require an explicit Firebase login in this process. */
internal object MonitoringSession {
    class User(val uid: String, val email: String) {
        val token = UUID.randomUUID().toString()
    }

    @Volatile
    private var user: User? = null

    fun startDemo(): User {
        check(BuildConfig.DEBUG)
        return User("local-demo", "user@pdiot.com").also { user = it }
    }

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

    fun currentUser(): User? = user?.takeIf {
        (BuildConfig.DEBUG && it.uid == "local-demo") || auth.currentUser?.uid == it.uid
    }
}
