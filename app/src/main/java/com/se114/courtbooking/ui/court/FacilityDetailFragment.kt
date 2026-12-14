package com.se114.courtbooking.ui.court

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityFacilityDetailBinding
import android.content.res.ColorStateList
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.google.android.material.chip.Chip

class FacilityDetailFragment : Fragment() {

    private var _binding: ActivityFacilityDetailBinding? = null
    private val binding get() = _binding!!

    private var facilityId: String? = null
    private var facilityName: String = "CLB Cầu Lông"
    private var facilityAddress: String = "TP. Hồ Chí Minh"
    private var facilityPrice: Double = 80000.0
    private var isDescriptionExpanded = false

    private var isFavorite = false
    private var isUpdatingFavorite = false
    private var favoriteListener: ListenerRegistration? = null

    private var facilityRatingAvg = 0.0
    private var facilityRatingCount = 0
    private var facilityDescription = ""
    private var facilityOpenTime = ""
    private var facilityCloseTime = ""
    private var facilityImages: List<String> = emptyList()
    private var facilityAmenities: List<String> = emptyList()

    private val courtImages = listOf(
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
            facilityRatingAvg = it.getDouble(ARG_FACILITY_RATING_AVG, 0.0)
            facilityRatingCount = it.getInt(ARG_FACILITY_RATING_COUNT, 0)
            facilityDescription = it.getString(ARG_FACILITY_DESCRIPTION).orEmpty()
            facilityOpenTime = it.getString(ARG_FACILITY_OPEN_TIME).orEmpty()
            facilityCloseTime = it.getString(ARG_FACILITY_CLOSE_TIME).orEmpty()
            facilityImages = it.getStringArrayList(ARG_FACILITY_IMAGES).orEmpty()
            facilityAmenities = it.getStringArrayList(ARG_FACILITY_AMENITIES).orEmpty()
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
        setupListeners()
        observeFavoriteState()
    }

    private fun setupBannerSlider() {
        val placeholderCount = 4
        val totalImages = if (facilityImages.isEmpty()) {
            placeholderCount
        } else {
            facilityImages.size
        }

        binding.tvImageIndicator.text = "1 / $totalImages"

        binding.viewPagerBanner.adapter =
            object : RecyclerView.Adapter<BannerViewHolder>() {

                override fun onCreateViewHolder(
                    parent: ViewGroup,
                    viewType: Int
                ): BannerViewHolder {
                    val imageView = ImageView(parent.context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }
                    return BannerViewHolder(imageView)
                }

                override fun onBindViewHolder(
                    holder: BannerViewHolder,
                    position: Int
                ) {
                    val image = facilityImages.getOrNull(position)
                        ?: R.drawable.court_photo_placeholder

                    Glide.with(this@FacilityDetailFragment)
                        .load(image)
                        .into(holder.imageView)
                }

                override fun getItemCount(): Int = totalImages
            }

        binding.viewPagerBanner.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    super.onPageSelected(position)
                    _binding?.tvImageIndicator?.text =
                        "${position + 1} / $totalImages"
                }
            }
        )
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
        binding.tvDescription.text = facilityDescription

        binding.tvRating.text = if (facilityRatingCount > 0) {
            getString(
                R.string.court_search_rating,
                "%.1f".format(facilityRatingAvg),
                facilityRatingCount.toString()
            )
        } else {
            getString(R.string.court_search_no_ratings)
        }

        binding.tvOperatingHours.text =
            if (facilityOpenTime.isNotBlank() && facilityCloseTime.isNotBlank()) {
                "$facilityOpenTime – $facilityCloseTime"
            } else {
                "Chưa cập nhật giờ hoạt động"
            }

        binding.chipAmenities.removeAllViews()

        facilityAmenities.forEach { amenity ->
            val chip = Chip(requireContext()).apply {
                text = amenity
                isCheckable = false
                isClickable = false
            }
            binding.chipAmenities.addView(chip)
        }

        binding.chipAmenities.visibility =
            if (facilityAmenities.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun setupListeners() {
        binding.tvCourtAddress.setOnClickListener { openDirections() }

        binding.btnFavorite.setOnClickListener {
            val uid = FirebaseAuth.getInstance().currentUser?.uid
            if (uid == null) {
                Toast.makeText(
                    requireContext(),
                    R.string.favorite_login_required,
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            val id = facilityId?.takeIf { it.isNotBlank() }
            if (id == null) {
                Toast.makeText(
                    requireContext(),
                    R.string.favorite_facility_missing,
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            if (isUpdatingFavorite) return@setOnClickListener

            val shouldSave = !isFavorite
            isUpdatingFavorite = true
            binding.btnFavorite.isEnabled = false

            val task = if (shouldSave) {
                FavoriteFacilities.save(uid, id)
            } else {
                FavoriteFacilities.remove(uid, id)
            }

            task.addOnCompleteListener { result ->
                if (_binding == null) return@addOnCompleteListener

                isUpdatingFavorite = false
                binding.btnFavorite.isEnabled = true

                if (result.isSuccessful) {
                    isFavorite = shouldSave
                    renderFavoriteButton()

                    Toast.makeText(
                        requireContext(),
                        if (shouldSave) R.string.profile_favorite_saved
                        else R.string.profile_favorite_removed,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        requireContext(),
                        R.string.favorite_update_error,
                        Toast.LENGTH_SHORT
                    ).show()
                }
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
        favoriteListener?.remove()
        favoriteListener = null

        super.onDestroyView()
        _binding = null
    }

    private fun observeFavoriteState() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val id = facilityId?.takeIf { it.isNotBlank() }

        if (uid == null || id == null) {
            isFavorite = false
            renderFavoriteButton()
            return
        }

        favoriteListener = FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener

                if (error != null || snapshot?.exists() != true) {
                    isFavorite = false
                    renderFavoriteButton()
                    return@addSnapshotListener
                }

                val favoriteIds = (snapshot.get(FavoriteFacilities.FIELD) as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()

                isFavorite = id in favoriteIds
                renderFavoriteButton()
            }
    }

    private fun renderFavoriteButton() {
        val button = _binding?.btnFavorite ?: return
        val context = context ?: return

        button.setImageResource(
            if (isFavorite) R.drawable.ic_profile_heart
            else R.drawable.ic_heart
        )

        val tintColor = ContextCompat.getColor(
            context,
            if (isFavorite) R.color.court_accent else R.color.home_ink
        )
        button.imageTintList = ColorStateList.valueOf(tintColor)

        button.contentDescription = getString(
            if (isFavorite) R.string.favorite_remove_accessibility
            else R.string.favorite_add_accessibility
        )
    }

    companion object {
        private const val ARG_FACILITY_ID = "FACILITY_ID"
        private const val ARG_FACILITY_NAME = "FACILITY_NAME"
        private const val ARG_FACILITY_ADDRESS = "FACILITY_ADDRESS"
        private const val ARG_FACILITY_PRICE = "FACILITY_PRICE"

        private const val ARG_FACILITY_RATING_AVG = "FACILITY_RATING_AVG"
        private const val ARG_FACILITY_RATING_COUNT = "FACILITY_RATING_COUNT"
        private const val ARG_FACILITY_DESCRIPTION = "FACILITY_DESCRIPTION"
        private const val ARG_FACILITY_OPEN_TIME = "FACILITY_OPEN_TIME"
        private const val ARG_FACILITY_CLOSE_TIME = "FACILITY_CLOSE_TIME"
        private const val ARG_FACILITY_IMAGES = "FACILITY_IMAGES"
        private const val ARG_FACILITY_AMENITIES = "FACILITY_AMENITIES"

        fun newInstance(
            facilityId: String?,
            name: String,
            address: String,
            price: Double,
            ratingAvg: Double,
            ratingCount: Int,
            description: String,
            openTime: String,
            closeTime: String,
            images: List<String>,
            amenities: List<String>
        ): FacilityDetailFragment {
            return FacilityDetailFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_FACILITY_ID, facilityId)
                    putString(ARG_FACILITY_NAME, name)
                    putString(ARG_FACILITY_ADDRESS, address)
                    putDouble(ARG_FACILITY_PRICE, price)

                    putDouble(ARG_FACILITY_RATING_AVG, ratingAvg)
                    putInt(ARG_FACILITY_RATING_COUNT, ratingCount)
                    putString(ARG_FACILITY_DESCRIPTION, description)
                    putString(ARG_FACILITY_OPEN_TIME, openTime)
                    putString(ARG_FACILITY_CLOSE_TIME, closeTime)
                    putStringArrayList(ARG_FACILITY_IMAGES, ArrayList(images))
                    putStringArrayList(ARG_FACILITY_AMENITIES, ArrayList(amenities))
                }
            }
        }
    }
}
