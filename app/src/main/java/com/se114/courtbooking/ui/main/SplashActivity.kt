package com.se114.courtbooking.ui.main

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.enums.Role
import com.se114.courtbooking.ui.admin.AdminActivity
import com.se114.courtbooking.ui.auth.AuthViewModel
import com.se114.courtbooking.ui.auth.LoginActivity
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class SplashActivity : AppCompatActivity() {

    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        setContentView(R.layout.activity_splash)

        when (authViewModel.resolveInitialDestination()) {
            null -> navigateTo(LoginActivity::class.java)
            Role.CUSTOMER -> navigateTo(MainActivity::class.java)
            Role.STAFF, Role.ADMIN -> navigateTo(AdminActivity::class.java)
        }
    }

    private fun navigateTo(destination: Class<*>) {
        startActivity(Intent(this, destination))
        finish()
    }
}
