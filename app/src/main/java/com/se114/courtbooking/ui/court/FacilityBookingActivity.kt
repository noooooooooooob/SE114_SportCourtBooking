package com.se114.courtbooking.ui.court

import android.content.Context
import android.content.Intent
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
import com.se114.courtbooking.data.model.Facility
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
        val openTime = intent.getStringExtra(EXTRA_OPEN_TIME).orEmpty().ifBlank { "06:00" }
        val closeTime = intent.getStringExtra(EXTRA_CLOSE_TIME).orEmpty().ifBlank { "22:00" }
        val description = intent.getStringExtra(EXTRA_DESCRIPTION).orEmpty()
        val ratingAvg = intent.getDoubleExtra(EXTRA_RATING_AVG, 0.0)
        val ratingCount = intent.getIntExtra(EXTRA_RATING_COUNT, 0)
        val images = intent.getStringArrayListExtra(EXTRA_IMAGES).orEmpty()
        val amenities = intent.getStringArrayListExtra(EXTRA_AMENITIES).orEmpty()
        val amenityImages = intent.getBundleExtra(EXTRA_AMENITY_IMAGES)?.let { bundle ->
            bundle.keySet().associateWith { bundle.getStringArrayList(it).orEmpty() }
        }.orEmpty()
        val discounts = intent.getBundleExtra(EXTRA_DISCOUNTS)?.let { bundle ->
            bundle.keySet().mapNotNull { key -> key.toIntOrNull()?.let { it to bundle.getDouble(key) } }.toMap()
        }.orEmpty()

        setupViewPager(
            facilityId, facilityName, facilityAddress, facilityPrice,
            openTime, closeTime, description, ratingAvg, ratingCount, images, amenities, amenityImages, discounts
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
        openTime: String,
        closeTime: String,
        description: String,
        ratingAvg: Double,
        ratingCount: Int,
        images: List<String>,
        amenities: List<String>,
        amenityImages: Map<String, List<String>>,
        discounts: Map<Int, Double>
    ) {
        binding.bookingViewPager.adapter = FacilityBookingPagerAdapter(
            this, facilityId, facilityName, facilityAddress, facilityPrice,
            openTime, closeTime, description, ratingAvg, ratingCount, images, amenities, amenityImages, discounts
        )
        // Tắt vuốt ngang ở ViewPager ngoài để vuốt 4 ảnh banner ở màn Chi tiết không bị đụng
        binding.bookingViewPager.isUserInputEnabled = false

        binding.bookingViewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                updateBottomNavUI(position)
            }
        })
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
        const val EXTRA_OPEN_TIME = "FACILITY_OPEN_TIME"
        const val EXTRA_CLOSE_TIME = "FACILITY_CLOSE_TIME"
        const val EXTRA_DESCRIPTION = "FACILITY_DESCRIPTION"
        const val EXTRA_RATING_AVG = "FACILITY_RATING_AVG"
        const val EXTRA_RATING_COUNT = "FACILITY_RATING_COUNT"
        const val EXTRA_IMAGES = "FACILITY_IMAGES"
        const val EXTRA_AMENITIES = "FACILITY_AMENITIES"
        const val EXTRA_AMENITY_IMAGES = "FACILITY_AMENITY_IMAGES"
        const val EXTRA_DISCOUNTS = "FACILITY_DISCOUNTS"

        fun createIntent(context: Context, facility: Facility): Intent =
            Intent(context, FacilityBookingActivity::class.java).apply {
                putExtra(EXTRA_FACILITY_ID, facility.id)
                putExtra(EXTRA_FACILITY_NAME, facility.name)
                putExtra(EXTRA_FACILITY_ADDRESS, facility.address)
                putExtra(EXTRA_FACILITY_PRICE, facility.minPrice ?: 80000.0)
                putExtra(EXTRA_RATING_AVG, facility.ratingAvg)
                putExtra(EXTRA_RATING_COUNT, facility.ratingCount)
                putExtra(EXTRA_DESCRIPTION, facility.description)
                putExtra(EXTRA_OPEN_TIME, facility.openTime)
                putExtra(EXTRA_CLOSE_TIME, facility.closeTime)
                putStringArrayListExtra(EXTRA_IMAGES, ArrayList(facility.images))
                putStringArrayListExtra(EXTRA_AMENITIES, ArrayList(facility.amenities))
                putExtra(EXTRA_AMENITY_IMAGES, Bundle().apply {
                    facility.amenityImages.forEach { (name, urls) -> putStringArrayList(name, ArrayList(urls)) }
                })
                putExtra(EXTRA_DISCOUNTS, Bundle().apply {
                    facility.discounts.forEach { (count, percent) -> putDouble(count.toString(), percent) }
                })
            }
    }
}
