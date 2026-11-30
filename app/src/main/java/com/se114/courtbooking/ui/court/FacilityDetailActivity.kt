package com.se114.courtbooking.ui.court

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityFacilityDetailBinding

class FacilityDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFacilityDetailBinding

    private var facilityId: String? = null
    private var facilityName: String? = null
    private var facilityAddress: String? = null
    private var facilityPrice: Double = 80000.0

    // Danh sách các ảnh mẫu để quẹt xem qua lại
    private val courtImages = listOf(
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFacilityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Lấy dữ liệu truyền từ màn hình tìm kiếm qua
        facilityId = intent.getStringExtra(EXTRA_FACILITY_ID)
        facilityName = intent.getStringExtra(EXTRA_FACILITY_NAME) ?: "CLB Cầu Lông"
        facilityAddress = intent.getStringExtra(EXTRA_FACILITY_ADDRESS) ?: "TP. Hồ Chí Minh"
        facilityPrice = intent.getDoubleExtra(EXTRA_FACILITY_PRICE, 80000.0)

        setupBannerSlider()
        bindData()
        setupListeners()
    }

    private fun setupBannerSlider() {
        val totalImages = courtImages.size
        binding.tvImageIndicator.text = "1 / $totalImages"

        // Adapter cho ViewPager2
        binding.viewPagerBanner.adapter = object : RecyclerView.Adapter<BannerViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BannerViewHolder {
                val iv = ImageView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                return BannerViewHolder(iv)
            }

            override fun onBindViewHolder(holder: BannerViewHolder, position: Int) {
                Glide.with(this@FacilityDetailActivity)
                    .load(courtImages[position])
                    .into(holder.imageView)
            }

            override fun getItemCount(): Int = courtImages.size
        }

        // Bắt sự kiện khi người dùng quẹt ảnh để đổi chữ 1/4, 2/4,...
        binding.viewPagerBanner.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                binding.tvImageIndicator.text = "${position + 1} / $totalImages"
            }
        })
    }

    private class BannerViewHolder(val imageView: ImageView) : RecyclerView.ViewHolder(imageView)

    private fun bindData() {
        binding.tvCourtName.text = facilityName
        binding.tvCourtAddress.text = facilityAddress
        binding.tvPricePerHour.text = "%,.0fđ/giờ".format(facilityPrice)
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.btnFavorite.setOnClickListener {
            // Xử lý lưu yêu thích sau
        }

        binding.btnSingleBooking.setOnClickListener {
            // Chuyển sang màn Đặt Sân Lẻ
        }

        binding.btnRecurringBooking.setOnClickListener {
            // Chuyển sang màn Đặt Lịch Cố Định
        }
    }

    companion object {
        const val EXTRA_FACILITY_ID = "FACILITY_ID"
        const val EXTRA_FACILITY_NAME = "FACILITY_NAME"
        const val EXTRA_FACILITY_ADDRESS = "FACILITY_ADDRESS"
        const val EXTRA_FACILITY_PRICE = "FACILITY_PRICE"
    }
}