package com.se114.courtbooking.utils

import android.app.Activity
import android.content.Intent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.ui.auth.LoginActivity

internal fun Activity.confirmLogout() {
    MaterialAlertDialogBuilder(this)
        .setTitle(R.string.profile_logout)
        .setMessage(R.string.profile_logout_confirm)
        .setNegativeButton(R.string.court_search_cancel, null)
        .setPositiveButton(R.string.profile_logout) { _, _ ->
            FirebaseAuth.getInstance().signOut()
            SessionManager(this).clearSession()
            startActivity(Intent(this, LoginActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
        }
        .show()
}
