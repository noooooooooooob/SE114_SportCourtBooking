package com.se114.courtbooking.ui.court

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.HorizontalScrollView
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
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
    private var amenityImages: Map<String, List<String>> = emptyMap()
    private var selectedAmenity: String? = null

    private var isDescriptionExpanded = false
    private var isFavorite = false
    private var isUpdatingFavorite = false
    private var favoriteListener: ListenerRegistration? = null
    private val reviewCursors = mutableListOf<DocumentSnapshot>()
    private var reviewPageIndex = 0
    private var reviewRequest = 0
    private var lastReviewPage = Int.MAX_VALUE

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
            amenityImages = it.getBundle(ARG_AMENITY_IMAGES)?.let { bundle ->
                bundle.keySet().associateWith { key -> bundle.getStringArrayList(key).orEmpty() }
            }.orEmpty()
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
        binding.previousReviews.setOnClickListener {
            if (reviewPageIndex > 0) {
                reviewPageIndex--
                loadReviews()
            }
        }
        binding.nextReviews.setOnClickListener {
            if (reviewCursors.size > reviewPageIndex) {
                reviewPageIndex++
                loadReviews()
            }
        }
        loadReviews()
    }

    private fun loadReviews() {
        val id = facilityId?.takeIf { it.isNotBlank() } ?: run {
            binding.reviewState.text = "Chưa có thông tin đánh giá."
            binding.previousReviews.visibility = View.GONE
            binding.nextReviews.visibility = View.GONE
            return
        }
        val request = ++reviewRequest
        binding.reviewList.removeAllViews()
        binding.reviewState.text = "Đang tải đánh giá..."
        binding.reviewState.visibility = View.VISIBLE
        binding.previousReviews.isEnabled = false
        binding.nextReviews.isEnabled = false
        binding.reviewPage.text = "Trang ${reviewPageIndex + 1}"
        var query = FirebaseFirestore.getInstance().collection("reviews")
            .whereEqualTo("facilityId", id)
            .orderBy(FieldPath.documentId())
            .limit(REVIEW_PAGE_SIZE.toLong())
        if (reviewPageIndex > 0) query = query.startAfter(reviewCursors[reviewPageIndex - 1])
        query.get().addOnSuccessListener { snapshot ->
            if (_binding == null || request != reviewRequest) return@addOnSuccessListener
            if (snapshot.isEmpty && reviewPageIndex > 0) {
                reviewPageIndex--
                lastReviewPage = reviewPageIndex
                while (reviewCursors.size > reviewPageIndex) reviewCursors.removeAt(reviewCursors.lastIndex)
                loadReviews()
                return@addOnSuccessListener
            }
            snapshot.documents.forEach { document ->
                val rating = (document.get("rating") as? Number)?.toInt()?.coerceIn(1, 5) ?: 0
                val name = document.getString("customerName").orEmpty().ifBlank { "Khách hàng" }
                val comment = document.getString("comment").orEmpty()
                val density = resources.displayMetrics.density
                val padding = (12 * density).toInt()
                val item = LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(padding, padding, padding, padding)
                    setBackgroundColor(0xfff1f5f4.toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = (8 * density).toInt() }
                }
                item.addView(TextView(requireContext()).apply {
                    text = name
                    setTextColor(0xff172338.toInt())
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                })
                item.addView(TextView(requireContext()).apply {
                    text = "★".repeat(rating) + "☆".repeat(5 - rating)
                    setTextColor(0xff008060.toInt())
                })
                item.addView(TextView(requireContext()).apply {
                    text = comment
                    setTextColor(0xff475569.toInt())
                })
                binding.reviewList.addView(item)
            }
            if (reviewCursors.size > reviewPageIndex) {
                while (reviewCursors.size > reviewPageIndex) reviewCursors.removeAt(reviewCursors.lastIndex)
            }
            if (snapshot.size() == REVIEW_PAGE_SIZE) {
                reviewCursors.add(snapshot.documents.last())
            }
            binding.reviewState.text = if (snapshot.isEmpty) "Chưa có đánh giá." else ""
            binding.reviewState.visibility = if (snapshot.isEmpty) View.VISIBLE else View.GONE
            binding.previousReviews.isEnabled = reviewPageIndex > 0
            binding.nextReviews.isEnabled = snapshot.size() == REVIEW_PAGE_SIZE && reviewPageIndex < lastReviewPage
        }.addOnFailureListener {
            if (_binding == null || request != reviewRequest) return@addOnFailureListener
            binding.reviewState.text = "Không tải được đánh giá. Nhấn để thử lại."
            binding.reviewState.setOnClickListener { loadReviews() }
            binding.previousReviews.isEnabled = reviewPageIndex > 0
        }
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
                val url = courtImages[position] as? String
                holder.imageView.setOnClickListener {
                    val urls = courtImages.filterIsInstance<String>()
                    if (url != null && url in urls) {
                        AmenityPhotoDialog.newInstance(facilityName, urls, urls.indexOf(url))
                            .show(childFragmentManager, "facilityPhotos")
                    }
                }
                holder.imageView.isClickable = url != null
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

        renderAmenities()
    }

    private fun renderAmenities(animate: Boolean = false) {
        val root = _binding?.chipAmenities ?: return
        if (animate) TransitionManager.beginDelayedTransition(root, AutoTransition().apply { duration = 250 })
        root.removeAllViews()
        val amenities = facilityAmenities.distinct()
        root.visibility = if (amenities.isEmpty()) View.GONE else View.VISIBLE
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun button(name: String) = Chip(requireContext()).apply {
            text = name
            isCheckable = true
            isChecked = name == selectedAmenity
            setOnClickListener {
                selectedAmenity = if (selectedAmenity == name) null else name
                renderAmenities(animate = true)
            }
        }
        val selected = selectedAmenity?.takeIf { it in amenities }
        if (selected != null) {
            root.addView(button(selected))
            val urls = amenityImages[selected].orEmpty()
            if (urls.isEmpty()) {
                root.addView(TextView(requireContext()).apply {
                    text = "Chưa có ảnh cho tiện ích này."
                    setTextColor(0xff64748b.toInt())
                    setPadding(0, dp(8), 0, dp(8))
                })
            } else {
                val photos = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
                urls.forEach { url ->
                    val photo = ImageView(requireContext()).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        contentDescription = selected
                        background = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(0xffe2e8f0.toInt())
                            setStroke(dp(1), 0xffcbd5e1.toInt())
                        }
                        clipToOutline = true
                        setOnClickListener { AmenityPhotoDialog.newInstance(selected, urls, urls.indexOf(url)).show(childFragmentManager, "amenityPhotos") }
                    }
                    val frame = FrameLayout(requireContext()).apply {
                        foreground = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(Color.TRANSPARENT)
                            setStroke(dp(2).coerceAtLeast(1), 0xff94a3b8.toInt())
                        }
                        addView(photo, FrameLayout.LayoutParams(-1, -1))
                    }
                    photos.addView(frame, LinearLayout.LayoutParams(dp(150), dp(100)).apply { marginEnd = dp(8) })
                    Glide.with(this).load(url).placeholder(R.drawable.court_photo_placeholder)
                        .error(R.drawable.court_photo_placeholder).into(photo)
                }
                root.addView(HorizontalScrollView(requireContext()).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(photos)
                })
            }
        }
        val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
        amenities.filter { it != selected }.forEach { name ->
            row.addView(button(name), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) })
        }
        if (row.childCount > 0) root.addView(HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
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
                isUpdatingFavorite = false
                if (_binding == null) return@addOnCompleteListener
                binding.btnFavorite.isEnabled = true
                if (result.isSuccessful) {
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
        binding.btnFavorite.isEnabled = false
        favoriteListener = FavoriteFacilities.listen(uid) { ids ->
            val button = _binding?.btnFavorite ?: return@listen
            isFavorite = id in ids.orEmpty()
            button.isEnabled = !isUpdatingFavorite
            renderFavoriteIcon()
        }
    }

    companion object {
        private const val REVIEW_PAGE_SIZE = 5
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
        private const val ARG_AMENITY_IMAGES = "FACILITY_AMENITY_IMAGES"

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
            amenities: List<String> = emptyList(),
            amenityImages: Map<String, List<String>> = emptyMap()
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
                    putBundle(ARG_AMENITY_IMAGES, Bundle().apply {
                        amenityImages.forEach { (name, urls) -> putStringArrayList(name, ArrayList(urls)) }
                    })
                }
            }
        }
    }
}
