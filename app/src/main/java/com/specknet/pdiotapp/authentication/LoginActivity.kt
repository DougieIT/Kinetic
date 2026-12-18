package com.specknet.pdiotapp.authentication

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.specknet.pdiotapp.BuildConfig
import com.specknet.pdiotapp.R
import com.specknet.pdiotapp.SelectionActivity
import com.specknet.pdiotapp.monitoring.MonitoringSession

class LoginActivity : AppCompatActivity() {
    private lateinit var username: EditText
    private lateinit var password: EditText
    private lateinit var mAuth: FirebaseAuth
    private lateinit var signUpButton: Button
    private lateinit var signInButton: Button
    private var pendingLogin: Task<AuthResult>? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        Log.d("loginpage", "loginpage")
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            openSelection(MonitoringSession.startDemo().email)
            return
        }
        setContentView(R.layout.activity_login)
        Log.d("UI FLOW:", "LOGIN")


        mAuth = FirebaseAuth.getInstance()

        @Suppress("UNCHECKED_CAST")
        pendingLogin = lastCustomNonConfigurationInstance as? Task<AuthResult>


        // Initialize UI elements
        signInButton = findViewById(R.id.loginButton)
        //  val resetText: TextView = findViewById(R.id.textView_reset)
        //  val signUp: TextView = findViewById(R.id.)
        username = findViewById(R.id.emailTxtBox)
        password = findViewById(R.id.passwordTextBox)


        signInButton.setOnClickListener {
            val email = username.text.toString().trim()
            val pwd = password.text.toString().trim()

            if (email.isEmpty() || pwd.isEmpty()) {
                Toast.makeText(this, "Email and password cannot be empty.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (pendingLogin != null) return@setOnClickListener
            pendingLogin = mAuth.signInWithEmailAndPassword(email, pwd)
            observeLogin()
        }

        // Sign up button listener
        signUpButton = findViewById(R.id.signUpButton)
        signUpButton.setOnClickListener {
            val intent = Intent(this, SignUpActivity::class.java)
            startActivity(intent)
        }

    }

    // Firebase removes Activity-bound listeners on stop. Reattach to the same
    // task on return, including after a configuration change.
    override fun onRetainCustomNonConfigurationInstance() = pendingLogin

    override fun onStart() {
        super.onStart()
        observeLogin()
    }

    private fun openSelection(email: String?) {
        startActivity(Intent(this, SelectionActivity::class.java).apply {
            putExtra("user_email", email)
        })
        finish()
    }

    private fun observeLogin() {
        val login = pendingLogin ?: return
        signInButton.isEnabled = false
        signUpButton.isEnabled = false
        login.addOnCompleteListener(this) { task ->
            if (pendingLogin !== task || isFinishing || isDestroyed) return@addOnCompleteListener
            pendingLogin = null
            val user = if (task.isSuccessful) task.result.user else null
            if (user != null) {
                user.email?.let { MonitoringSession.start(user.uid, it) }
                openSelection(user.email)
            } else {
                Log.e("FirebaseAuth", "signInWithEmail:failure", task.exception)
                username.setText("")
                password.setText("")
                signInButton.isEnabled = true
                signUpButton.isEnabled = true
            }
        }
    }
}
