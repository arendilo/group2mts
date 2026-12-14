package com.example.group2mts.auth

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.group2mts.home.MainActivity
import com.example.group2mts.onboarding.OnboardingActivity
import com.example.group2mts.R
import com.example.group2mts.data.SupabaseProvider
import com.example.group2mts.common.needsOnboarding
import com.google.android.material.button.MaterialButton
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.launch

class WelcomeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_welcome)

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }

        findViewById<MaterialButton>(R.id.btnLogin).setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        findViewById<MaterialButton>(R.id.btnGetStarted).setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
        lifecycleScope.launch {
            val auth = SupabaseProvider.client.auth
            auth.awaitInitialization()
            if (auth.currentSessionOrNull() != null) {
                val target = if (needsOnboarding()) {
                    OnboardingActivity::class.java
                } else {
                    MainActivity::class.java
                }
                startActivity(Intent(this@WelcomeActivity, target))
                finish()
            }
        }

    }
}