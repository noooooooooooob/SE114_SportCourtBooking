package com.se114.courtbooking.ui.court

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Base64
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
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.databinding.ActivityFacilityDetailBinding
import com.se114.courtbooking.databinding.ItemFacilityReviewBinding
import com.se114.courtbooking.ui.profile.avatarFile
import com.google.android.material.chip.Chip
import java.util.Locale
import kotlin.math.roundToInt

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
    private val viewModel by lazy { ViewModelProvider(this)[FacilityDetailViewModel::class.java] }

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
        setupReviewCarousel()
        setupListeners()
        observeViewModel()
        viewModel.initFacility(facilityId, ratingAvg, ratingCount)
    }

    private fun setupReviewCarousel() {
        binding.rvReviews.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvReviews.adapter = ReviewCarouselAdapter(::showReviewerComments)
    }

    private fun showReviewerComments(item: FacilityReviewItem) {
        val context = requireContext()
        val entries = item.entries.ifEmpty {
            listOf(FacilityReviewEntry(item.rating, item.comment, item.dateLabel))
        }
        val density = resources.displayMetrics.density
        val dp: (Int) -> Int = { (it * density).toInt() }

        val dialog = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(context, R.color.night_canvas))
            setPadding(dp(20), dp(18), dp(20), dp(24))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val avatarSize = dp(40)
        val avatarContainer = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize)
        }
        val avatarText = TextView(context).apply {
            layoutParams = FrameLayout.LayoutParams(avatarSize, avatarSize)
            setBackgroundResource(R.drawable.bg_review_avatar)
            gravity = android.view.Gravity.CENTER
            text = item.initial
            setTextColor(ContextCompat.getColor(context, R.color.night_mint))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val avatarImage = ImageView(context).apply {
            layoutParams = FrameLayout.LayoutParams(avatarSize, avatarSize)
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        val remoteBytes = item.avatarBase64.takeIf { it.isNotBlank() }?.let {
            runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull()
        }
        val localFile = if (item.isCurrentUser) {
            FirebaseAuth.getInstance().currentUser?.uid
                ?.let { context.avatarFile(it) }
                ?.takeIf { it.isFile }
        } else null
        val avatarSource: Any? = remoteBytes
            ?: item.avatarUrl.takeIf { it.startsWith("https://") }
            ?: localFile
        if (avatarSource != null) {
            avatarText.visibility = View.GONE
            avatarImage.visibility = View.VISIBLE
            Glide.with(avatarImage).load(avatarSource).circleCrop().into(avatarImage)
        }
        avatarContainer.addView(avatarText)
        avatarContainer.addView(avatarImage)
        header.addView(avatarContainer)

        val titleBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        titleBox.addView(TextView(context).apply {
            text = item.reviewerName
            setTextColor(ContextCompat.getColor(context, R.color.court_ink))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        titleBox.addView(TextView(context).apply {
            text = "${entries.size} đánh giá cho sân này"
            setTextColor(ContextCompat.getColor(context, R.color.court_muted))
            textSize = 12f
        })
        header.addView(titleBox)
        root.addView(header)

        val scroll = android.widget.ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(14)
            }
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        entries.forEach { entry ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_night_field)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(10)
                }
            }
            val metaRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            metaRow.addView(TextView(context).apply {
                text = "★".repeat(entry.rating) + "☆".repeat(5 - entry.rating)
                setTextColor(ContextCompat.getColor(context, R.color.court_accent))
                textSize = 13f
                letterSpacing = 0.06f
            })
            if (entry.dateLabel.isNotBlank()) {
                metaRow.addView(TextView(context).apply {
                    text = entry.dateLabel
                    setTextColor(ContextCompat.getColor(context, R.color.court_muted))
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginStart = dp(8)
                    }
                })
            }
            card.addView(metaRow)
            card.addView(TextView(context).apply {
                text = entry.comment
                setTextColor(ContextCompat.getColor(context, R.color.court_ink))
                textSize = 14f
                setLineSpacing(dp(4).toFloat(), 1f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(6)
                }
            })
            list.addView(card)
        }
        scroll.addView(list)
        root.addView(scroll)

        dialog.setContentView(root)
        dialog.show()
    }

    private fun observeViewModel() {
        viewModel.reviewsState.observe(viewLifecycleOwner) { state ->
            val scoreText = if (state.totalCount > 0 || state.averageRating > 0) {
                String.format(Locale.forLanguageTag("vi-VN"), "%.1f", state.averageRating)
            } else {
                "0,0"
            }
            binding.tvSummaryScore.text = scoreText
            val filledStars = state.averageRating.roundToInt().coerceIn(0, 5)
            binding.tvSummaryStars.text = "★".repeat(filledStars) + "☆".repeat(5 - filledStars)

            val countText = "${state.totalCount} đánh giá"
            binding.tvSummaryCount.text = countText
            binding.tvReviewTotalBadge.text = countText

            val bars = listOf(
                binding.progressStar5,
                binding.progressStar4,
                binding.progressStar3,
                binding.progressStar2,
                binding.progressStar1
            )
            val totalForBars = state.starCounts.sum().coerceAtLeast(1)
            bars.forEachIndexed { index, bar ->
                val count = state.starCounts.getOrElse(index) { 0 }
                bar.progress = if (state.starCounts.sum() > 0) (count * 100 / totalForBars) else 0
            }

            binding.rvReviews.visibility = if (state.reviews.isNotEmpty()) View.VISIBLE else View.GONE
            (binding.rvReviews.adapter as? ReviewCarouselAdapter)?.submitList(state.reviews)

            binding.reviewState.text = state.statusText
            binding.reviewState.visibility = if (state.statusText.isNotEmpty()) View.VISIBLE else View.GONE
            binding.reviewState.setOnClickListener(if (state.isError) View.OnClickListener { viewModel.loadReviews() } else null)
        }
        viewModel.isFavorite.observe(viewLifecycleOwner) { fav ->
            isFavorite = fav
            renderFavoriteIcon()
        }
        viewModel.isUpdatingFavorite.observe(viewLifecycleOwner) { updating ->
            binding.btnFavorite.isEnabled = !updating
        }
        viewModel.toastMessage.observe(viewLifecycleOwner) { msg ->
            if (!msg.isNullOrBlank()) {
                Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                viewModel.consumeToast()
            }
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
            setChipBackgroundColorResource(R.color.date_filter_chip_background)
            setTextColor(context.getColorStateList(R.color.date_filter_chip_text))
            setCheckedIconTintResource(R.color.night_on_accent)
            setChipStrokeColorResource(R.color.home_stroke)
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
                    setTextColor(context.getColor(R.color.court_muted))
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
                            setColor(context.getColor(R.color.night_raised))
                            setStroke(dp(1), context.getColor(R.color.court_stroke))
                        }
                        clipToOutline = true
                        setOnClickListener { AmenityPhotoDialog.newInstance(selected, urls, urls.indexOf(url)).show(childFragmentManager, "amenityPhotos") }
                    }
                    val frame = FrameLayout(requireContext()).apply {
                        foreground = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(Color.TRANSPARENT)
                            setStroke(dp(1).coerceAtLeast(1), context.getColor(R.color.court_stroke))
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
            viewModel.toggleFavorite(facilityId, facilityName)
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

    private class ReviewCarouselAdapter(
        private val onClick: (FacilityReviewItem) -> Unit
    ) :
        ListAdapter<FacilityReviewItem, ReviewCarouselAdapter.Holder>(
            object : DiffUtil.ItemCallback<FacilityReviewItem>() {
                override fun areItemsTheSame(oldItem: FacilityReviewItem, newItem: FacilityReviewItem) =
                    oldItem.reviewerKey == newItem.reviewerKey

                override fun areContentsTheSame(oldItem: FacilityReviewItem, newItem: FacilityReviewItem) =
                    oldItem == newItem
            }
        ) {
        class Holder(val binding: ItemFacilityReviewBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemFacilityReviewBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = getItem(position)
            with(holder.binding) {
                val context = root.context
                reviewerAvatar.text = item.initial
                val remoteBytes = item.avatarBase64.takeIf { it.isNotBlank() }?.let {
                    runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull()
                }
                val localFile = if (item.isCurrentUser) {
                    FirebaseAuth.getInstance().currentUser?.uid
                        ?.let { context.avatarFile(it) }
                        ?.takeIf { it.isFile }
                } else null
                val avatarSource: Any? = remoteBytes
                    ?: item.avatarUrl.takeIf { it.startsWith("https://") }
                    ?: localFile

                if (avatarSource != null) {
                    reviewerAvatar.visibility = View.GONE
                    reviewerAvatarImage.visibility = View.VISIBLE
                    Glide.with(reviewerAvatarImage)
                        .load(avatarSource)
                        .circleCrop()
                        .into(reviewerAvatarImage)
                } else {
                    Glide.with(reviewerAvatarImage).clear(reviewerAvatarImage)
                    reviewerAvatarImage.visibility = View.GONE
                    reviewerAvatar.visibility = View.VISIBLE
                }

                reviewer.text = item.reviewerName
                stars.text = "★".repeat(item.rating) + "☆".repeat(5 - item.rating)
                stars.contentDescription =
                    root.context.getString(R.string.booking_review_rating_summary, item.rating)
                reviewDate.text = item.dateLabel
                reviewDate.visibility = if (item.dateLabel.isNotBlank()) View.VISIBLE else View.GONE
                comment.text = item.comment
                val extraCount = item.entries.size - 1
                moreComments.visibility = if (extraCount > 0) View.VISIBLE else View.GONE
                if (extraCount > 0) {
                    moreComments.text = "+$extraCount đánh giá khác · Xem tất cả ›"
                }
                root.setOnClickListener { onClick(item) }
            }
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
