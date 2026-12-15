package com.se114.courtbooking.ui.court

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.databinding.ActivityFacilityDetailBinding
import com.google.android.material.chip.Chip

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
    private var facilityImages: List<String> = emptyList()
    private var facilityAmenities: List<String> = emptyList()

    private var isDescriptionExpanded = false
    private var isFavorite = false
    private var isUpdatingFavorite = false
    private var favoriteListener: ListenerRegistration? = null

    private var courtImages: List<Any> = List(4) { R.drawable.court_photo_placeholder }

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
            facilityImages = it.getStringArrayList(ARG_IMAGES).orEmpty().filter(String::isNotBlank)
            facilityAmenities = it.getStringArrayList(ARG_AMENITIES).orEmpty().filter(String::isNotBlank)
        }
        val validImages = facilityImages.ifEmpty {
            listOfNotNull(imageUrl?.takeIf { it.startsWith("https://", ignoreCase = true) })
        }
        courtImages = validImages.ifEmpty { List(4) { R.drawable.court_photo_placeholder } }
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

        binding.chipAmenities.removeAllViews()
        facilityAmenities.forEach { amenity ->
            binding.chipAmenities.addView(Chip(requireContext()).apply {
                text = amenity
                isCheckable = false
                isClickable = false
            })
        }
        binding.chipAmenities.visibility = if (facilityAmenities.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun renderFavoriteIcon() {
        val button = _binding?.btnFavorite ?: return
        val context = context ?: return
        button.setImageResource(if (isFavorite) R.drawable.ic_profile_heart else R.drawable.ic_heart)
        button.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(
            context,
            if (isFavorite) R.color.court_accent else R.color.home_ink
        ))
        button.contentDescription = getString(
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
            if (id.isNullOrBlank()) {
                Toast.makeText(requireContext(), R.string.favorite_facility_missing, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (isUpdatingFavorite) return@setOnClickListener
            val shouldSave = !isFavorite
            isUpdatingFavorite = true
            binding.btnFavorite.isEnabled = false
            val task = if (shouldSave) FavoriteFacilities.save(uid, id) else FavoriteFacilities.remove(uid, id)
            task.addOnCompleteListener { result ->
                if (_binding == null) return@addOnCompleteListener
                isUpdatingFavorite = false
                binding.btnFavorite.isEnabled = true
                if (result.isSuccessful) {
                    isFavorite = shouldSave
                    renderFavoriteIcon()
                    Toast.makeText(
                        requireContext(),
                        if (shouldSave) R.string.profile_favorite_saved else R.string.profile_favorite_removed,
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(requireContext(), R.string.favorite_update_error, Toast.LENGTH_SHORT).show()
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
            renderFavoriteIcon()
            return
        }
        favoriteListener = FirebaseFirestore.getInstance()
            .collection("users")
            .document(uid)
            .addSnapshotListener { snapshot, error ->
                if (_binding == null) return@addSnapshotListener
                if (error != null || snapshot?.exists() != true) {
                    isFavorite = false
                    renderFavoriteIcon()
                    return@addSnapshotListener
                }
                val ids = (snapshot.get(FavoriteFacilities.FIELD) as? List<*>)
                    ?.filterIsInstance<String>()
                    .orEmpty()
                isFavorite = id in ids
                renderFavoriteIcon()
            }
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
        private const val ARG_IMAGES = "FACILITY_IMAGES"
        private const val ARG_AMENITIES = "FACILITY_AMENITIES"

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
            images: List<String> = emptyList(),
            amenities: List<String> = emptyList()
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
                    putStringArrayList(ARG_IMAGES, ArrayList(images))
                    putStringArrayList(ARG_AMENITIES, ArrayList(amenities))
                }
            }
        }
    }
}
