package com.se114.courtbooking.ui.main

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.viewpager2.widget.ViewPager2
import com.se114.courtbooking.databinding.ActivityMainBinding
import com.se114.courtbooking.notifications.BookingNotificationHelper
import com.se114.courtbooking.utils.enableNightEdgeToEdge

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // Bộ lắng nghe kết quả xin quyền gửi thông báo (Android 13 / API 33 trở lên).
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableNightEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        BookingNotificationHelper.ensureChannel(this)
        requestNotificationPermissionIfNeeded()

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        val tabs = listOf(binding.navHome, binding.navSearch, binding.navBookings, binding.navProfile)
        binding.mainViewPager.adapter = MainPagerAdapter(this)
        tabs.forEachIndexed { index, tab ->
            // Bấm thanh điều hướng sẽ chuyển thẳng đến tab; vuốt vẫn dùng hành vi mặc định.
            tab.setOnClickListener { binding.mainViewPager.setCurrentItem(index, false) }
            tab.isSelected = index == binding.mainViewPager.currentItem
        }
        binding.mainViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                tabs.forEachIndexed { index, tab -> tab.isSelected = position == index }
            }
        })
    }

    /** Xin quyền POST_NOTIFICATIONS một lần trên Android 13+; máy cũ hơn mặc định được phép. */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
