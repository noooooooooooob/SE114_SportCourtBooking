package com.se114.courtbooking.ui.court

import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.viewpager2.widget.ViewPager2
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityFacilityBookingBinding

class FacilityBookingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFacilityBookingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityFacilityBookingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.bookingRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        val facilityId = intent.getStringExtra(EXTRA_FACILITY_ID)
        val facilityName = intent.getStringExtra(EXTRA_FACILITY_NAME) ?: "CLB Cầu Lông"
        val facilityAddress = intent.getStringExtra(EXTRA_FACILITY_ADDRESS) ?: "TP. Hồ Chí Minh"
        val facilityPrice = intent.getDoubleExtra(EXTRA_FACILITY_PRICE, 80000.0)

        val ratingAvg = intent.getDoubleExtra("FACILITY_RATING_AVG", 0.0)
        val ratingCount = intent.getIntExtra("FACILITY_RATING_COUNT", 0)
        val description = intent.getStringExtra("FACILITY_DESCRIPTION").orEmpty()
        val openTime = intent.getStringExtra("FACILITY_OPEN_TIME").orEmpty()
        val closeTime = intent.getStringExtra("FACILITY_CLOSE_TIME").orEmpty()

        val images = intent.getStringArrayListExtra("FACILITY_IMAGES").orEmpty()
        val amenities = intent.getStringArrayListExtra("FACILITY_AMENITIES").orEmpty()

        setupViewPager(
            facilityId = facilityId,
            facilityName = facilityName,
            facilityAddress = facilityAddress,
            facilityPrice = facilityPrice,
            ratingAvg = ratingAvg,
            ratingCount = ratingCount,
            description = description,
            openTime = openTime,
            closeTime = closeTime,
            images = images,
            amenities = amenities
        )
        setupBottomNavClick()

        binding.btnBack.setOnClickListener {
            finish()
        }
    }

    private fun setupViewPager(
        facilityId: String?,
        facilityName: String,
        facilityAddress: String,
        facilityPrice: Double,
        ratingAvg: Double,
        ratingCount: Int,
        description: String,
        openTime: String,
        closeTime: String,
        images: List<String>,
        amenities: List<String>
    ) {
        binding.bookingViewPager.adapter = FacilityBookingPagerAdapter(
            activity = this,
            facilityId = facilityId,
            facilityName = facilityName,
            facilityAddress = facilityAddress,
            facilityPrice = facilityPrice,
            ratingAvg = ratingAvg,
            ratingCount = ratingCount,
            description = description,
            openTime = openTime,
            closeTime = closeTime,
            images = images,
            amenities = amenities
        )

        binding.bookingViewPager.isUserInputEnabled = false

        binding.bookingViewPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    super.onPageSelected(position)
                    updateBottomNavUI(position)
                }
            }
        )
    }

    private fun setupBottomNavClick() {
        binding.navDetail.setOnClickListener { switchToTab(0) }
        binding.navSingle.setOnClickListener { switchToTab(1) }
        binding.navRecurring.setOnClickListener { switchToTab(2) }
    }

    fun switchToTab(position: Int) {
        binding.bookingViewPager.setCurrentItem(position, true)
    }

    private fun updateBottomNavUI(position: Int) {
        val activeColor = ContextCompat.getColor(this, R.color.smash_primary)
        val inactiveColor = ContextCompat.getColor(this, R.color.home_muted)
        val inkColor = ContextCompat.getColor(this, R.color.home_ink)

        binding.indicatorDetail.visibility = if (position == 0) View.VISIBLE else View.INVISIBLE
        binding.iconDetail.setColorFilter(if (position == 0) activeColor else inkColor)
        binding.labelDetail.setTextColor(if (position == 0) activeColor else inactiveColor)
        binding.labelDetail.setTypeface(null, if (position == 0) Typeface.BOLD else Typeface.NORMAL)

        binding.indicatorSingle.visibility = if (position == 1) View.VISIBLE else View.INVISIBLE
        binding.iconSingle.setColorFilter(if (position == 1) activeColor else inkColor)
        binding.labelSingle.setTextColor(if (position == 1) activeColor else inactiveColor)
        binding.labelSingle.setTypeface(null, if (position == 1) Typeface.BOLD else Typeface.NORMAL)

        binding.indicatorRecurring.visibility = if (position == 2) View.VISIBLE else View.INVISIBLE
        binding.iconRecurring.setColorFilter(if (position == 2) activeColor else inkColor)
        binding.labelRecurring.setTextColor(if (position == 2) activeColor else inactiveColor)
        binding.labelRecurring.setTypeface(null, if (position == 2) Typeface.BOLD else Typeface.NORMAL)
    }

    companion object {
        const val EXTRA_FACILITY_ID = "FACILITY_ID"
        const val EXTRA_FACILITY_NAME = "FACILITY_NAME"
        const val EXTRA_FACILITY_ADDRESS = "FACILITY_ADDRESS"
        const val EXTRA_FACILITY_PRICE = "FACILITY_PRICE"
    }
}
