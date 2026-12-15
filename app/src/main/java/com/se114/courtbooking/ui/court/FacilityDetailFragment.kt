package com.se114.courtbooking.ui.court

import android.graphics.Color
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.databinding.ActivityFacilityDetailBinding

class FacilityDetailFragment : Fragment() {

    private var _binding: ActivityFacilityDetailBinding? = null
    private val binding get() = _binding!!

    private var facilityId: String? = null
    private var facilityName: String = "CLB Cầu Lông"
    private var facilityAddress: String = "TP. Hồ Chí Minh"
    private var facilityPrice: Double = 80000.0
    private var openTime: String = "06:00"
    private var closeTime: String = "22:00"
    private var description: String = ""
    private var ratingAvg: Double = 0.0
    private var ratingCount: Int = 0
    private var imageUrl: String? = null
    private var usingDemo: Boolean = false

    private var isDescriptionExpanded = false
    private var isFavorite = false

    private val courtImages = mutableListOf<Any>(
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder,
        R.drawable.court_photo_placeholder
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            facilityId = it.getString(ARG_FACILITY_ID)
            facilityName = it.getString(ARG_FACILITY_NAME) ?: "CLB Cầu Lông"
            facilityAddress = it.getString(ARG_FACILITY_ADDRESS) ?: "TP. Hồ Chí Minh"
            facilityPrice = it.getDouble(ARG_FACILITY_PRICE, 80000.0)
            openTime = it.getString(ARG_OPEN_TIME).orEmpty().ifBlank { "06:00" }
            closeTime = it.getString(ARG_CLOSE_TIME).orEmpty().ifBlank { "22:00" }
            description = it.getString(ARG_DESCRIPTION).orEmpty()
            ratingAvg = it.getDouble(ARG_RATING_AVG, 0.0)
            ratingCount = it.getInt(ARG_RATING_COUNT, 0)
            imageUrl = it.getString(ARG_IMAGE_URL)
            usingDemo = it.getBoolean(ARG_USING_DEMO, false)
        }
        val remoteUrl = imageUrl?.takeIf { it.startsWith("https://", ignoreCase = true) }
        if (remoteUrl != null) {
            courtImages[0] = remoteUrl
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivityFacilityDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupBannerSlider()
        bindData()
        loadFavoriteState()
        setupListeners()
    }

    private fun setupBannerSlider() {
        val totalImages = courtImages.size
        binding.tvImageIndicator.text = "1 / $totalImages"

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
                Glide.with(this@FacilityDetailFragment)
                    .load(courtImages[position])
                    .placeholder(R.drawable.court_photo_placeholder)
                    .error(R.drawable.court_photo_placeholder)
                    .into(holder.imageView)
            }

            override fun getItemCount(): Int = courtImages.size
        }

        binding.viewPagerBanner.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                _binding?.tvImageIndicator?.text = "${position + 1} / $totalImages"
            }
        })
    }

    private class BannerViewHolder(val imageView: ImageView) : RecyclerView.ViewHolder(imageView)

    private fun bindData() {
        binding.tvCourtName.text = facilityName
        binding.tvCourtAddress.text = facilityAddress
        binding.tvCourtAddress.contentDescription = getString(
            R.string.court_detail_open_directions,
            facilityAddress
        )
        binding.tvPricePerHour.text = "%,.0fđ/giờ".format(facilityPrice)
        binding.tvOperatingHours.text = "Thứ 2 – Chủ Nhật:  $openTime – $closeTime"

        if (ratingCount > 0) {
            binding.tvRating.text = String.format(vietnameseLocale, "%.1f (%d đánh giá)", ratingAvg, ratingCount)
        } else {
            binding.tvRating.text = getString(R.string.court_search_no_ratings)
        }

        if (description.isNotBlank()) {
            binding.tvDescription.text = description
        }
    }

    private fun loadFavoriteState() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val id = facilityId
        if (uid == null || id.isNullOrBlank() || usingDemo) {
            renderFavoriteIcon()
            return
        }
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                if (!isAdded || _binding == null) return@addOnSuccessListener
                val favs = (doc.get(FavoriteFacilities.FIELD) as? List<*>)?.filterIsInstance<String>().orEmpty()
                isFavorite = id in favs
                renderFavoriteIcon()
            }
    }

    private fun renderFavoriteIcon() {
        val color = if (isFavorite) Color.parseColor("#EF4444") else Color.parseColor("#1F2937")
        binding.btnFavorite.setColorFilter(color)
        binding.btnFavorite.contentDescription = getString(
            if (isFavorite) R.string.favorite_remove_accessibility else R.string.favorite_add_accessibility
        )
    }

    private fun setupListeners() {
        binding.tvCourtAddress.setOnClickListener { openDirections() }

        binding.btnFavorite.setOnClickListener {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            val id = facilityId
            if (uid == null) {
                Toast.makeText(requireContext(), R.string.favorite_login_required, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (id.isNullOrBlank() || usingDemo) {
                Toast.makeText(requireContext(), R.string.favorite_facility_missing, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val nextFavorite = !isFavorite
            val task = if (nextFavorite) FavoriteFacilities.save(uid, id) else FavoriteFacilities.remove(uid, id)
            task.addOnSuccessListener {
                if (!isAdded || _binding == null) return@addOnSuccessListener
                isFavorite = nextFavorite
                renderFavoriteIcon()
                Toast.makeText(
                    requireContext(),
                    if (nextFavorite) R.string.profile_favorite_saved else R.string.profile_favorite_removed,
                    Toast.LENGTH_SHORT
                ).show()
            }.addOnFailureListener {
                if (!isAdded) return@addOnFailureListener
                Toast.makeText(requireContext(), R.string.favorite_update_error, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnViewMore.setOnClickListener {
            isDescriptionExpanded = !isDescriptionExpanded
            if (isDescriptionExpanded) {
                binding.tvDescription.maxLines = Int.MAX_VALUE
                binding.btnViewMore.text = "Thu gọn ∧"
            } else {
                binding.tvDescription.maxLines = 2
                binding.btnViewMore.text = "Xem thêm ∨"
            }
        }
    }

    private fun openDirections() {
        if (facilityAddress.isBlank()) return

        // Use a directions preview URL without dir_action=navigate, so Maps waits for
        // the user to choose a travel mode and tap Start.
        val mapsDirectionsUri = Uri.parse("https://www.google.com/maps/dir/")
            .buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("destination", facilityAddress)
            .appendQueryParameter("region", "VN")
            .appendQueryParameter("hl", "vi")
            .build()
        val mapsPreviewIntent = Intent(
            Intent.ACTION_VIEW,
            mapsDirectionsUri
        ).setPackage("com.google.android.apps.maps")

        try {
            startActivity(mapsPreviewIntent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, mapsDirectionsUri))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    requireContext(),
                    R.string.court_detail_maps_unavailable,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupFavoriteButton() {
        val detail = binding
        val button = detail.btnFavorite
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val id = facilityId?.takeIf { it.isNotBlank() }

        if (uid == null || id == null) {
            val message = if (uid == null) R.string.favorite_login_required else R.string.favorite_facility_missing
            button.setOnClickListener {
                Toast.makeText(button.context, message, Toast.LENGTH_SHORT).show()
            }
            return
        }

        var favorite: Boolean? = null
        var updating = false

        fun render() {
            button.isEnabled = !updating
            button.isSelected = favorite == true
            button.setImageResource(if (button.isSelected) R.drawable.ic_profile_heart else R.drawable.ic_heart)
            button.contentDescription = getString(
                when (favorite) {
                    true -> R.string.favorite_remove_accessibility
                    false -> R.string.favorite_add_accessibility
                    null -> R.string.favorite_retry_accessibility
                }
            )
        }

        fun observe() {
            button.isEnabled = false
            favoriteListener?.remove()
            favoriteListener = FavoriteFacilities.observe(uid, id) onFavoriteChanged@{ saved ->
                if (_binding !== detail) return@onFavoriteChanged
                favorite = saved
                render()
            }
        }

        button.setOnClickListener {
            val saved = favorite
            if (saved == null) {
                observe()
                return@setOnClickListener
            }

            updating = true
            render()
            val update = if (saved) FavoriteFacilities.remove(uid, id) else FavoriteFacilities.save(uid, id)
            update.addOnCompleteListener { result ->
                if (_binding !== detail) return@addOnCompleteListener
                updating = false
                render()

                val message = when {
                    !result.isSuccessful -> R.string.favorite_update_error
                    saved -> R.string.profile_favorite_removed
                    else -> R.string.profile_favorite_saved
                }
                Toast.makeText(button.context, message, Toast.LENGTH_SHORT).show()
            }
        }
        observe()
    }

    companion object {
        private const val ARG_FACILITY_ID = "FACILITY_ID"
        private const val ARG_FACILITY_NAME = "FACILITY_NAME"
        private const val ARG_FACILITY_ADDRESS = "FACILITY_ADDRESS"
        private const val ARG_FACILITY_PRICE = "FACILITY_PRICE"
        private const val ARG_OPEN_TIME = "OPEN_TIME"
        private const val ARG_CLOSE_TIME = "CLOSE_TIME"
        private const val ARG_DESCRIPTION = "DESCRIPTION"
        private const val ARG_RATING_AVG = "RATING_AVG"
        private const val ARG_RATING_COUNT = "RATING_COUNT"
        private const val ARG_IMAGE_URL = "IMAGE_URL"
        private const val ARG_USING_DEMO = "USING_DEMO"

        fun newInstance(
            facilityId: String?,
            name: String,
            address: String,
            price: Double,
            openTime: String = "06:00",
            closeTime: String = "22:00",
            description: String = "",
            ratingAvg: Double = 0.0,
            ratingCount: Int = 0,
            imageUrl: String? = null,
            usingDemo: Boolean = false
        ): FacilityDetailFragment {
            return FacilityDetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FACILITY_ID, facilityId)
                    putString(ARG_FACILITY_NAME, name)
                    putString(ARG_FACILITY_ADDRESS, address)
                    putDouble(ARG_FACILITY_PRICE, price)
                    putString(ARG_OPEN_TIME, openTime)
                    putString(ARG_CLOSE_TIME, closeTime)
                    putString(ARG_DESCRIPTION, description)
                    putDouble(ARG_RATING_AVG, ratingAvg)
                    putInt(ARG_RATING_COUNT, ratingCount)
                    putString(ARG_IMAGE_URL, imageUrl)
                    putBoolean(ARG_USING_DEMO, usingDemo)
                }
            }
        }
    }
}
