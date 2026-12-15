package com.se114.courtbooking.ui.home

import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointForward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.se114.courtbooking.MainActivity
import com.se114.courtbooking.R
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.databinding.FragmentHomeBinding
import com.se114.courtbooking.ui.court.FacilityBookingActivity
import com.se114.courtbooking.ui.court.vietnameseLocale
import com.se114.courtbooking.ui.notifications.bindInbox
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var binding: FragmentHomeBinding? = null
    private val repository by lazy { FacilityRepository() }
    private var profileListener: ListenerRegistration? = null
    private var districtOptions: List<String>? = null
    private var selectedDate = LocalDate.now(VIETNAM_ZONE)
    private var selectedDistrict: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_DATE)?.let { selectedDate = LocalDate.parse(it) }
        selectedDistrict = if (savedInstanceState?.containsKey(STATE_DISTRICT) == true) {
            savedInstanceState.getString(STATE_DISTRICT)
        } else {
            getString(R.string.home_default_district)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val views = FragmentHomeBinding.bind(view)
        binding = views
        updateSearchSelections()

        val featuredAdapter = HomeFeaturedCourtAdapter { facility ->
            startActivity(FacilityBookingActivity.createIntent(requireContext(), facility))
        }
        views.featuredCourts.apply {
            layoutManager = LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)
            itemAnimator = null
            adapter = featuredAdapter
            PagerSnapHelper().attachToRecyclerView(this)
            keepCarouselSwipes()
        }
        views.retryFeatured.setOnClickListener { loadFeaturedCourts(views, featuredAdapter) }
        loadFeaturedCourts(views, featuredAdapter)

        views.btnChooseDate.setOnClickListener { showDatePicker() }
        views.btnChooseDistrict.setOnClickListener { loadDistrictOptions(views) }
        views.btnFindCourts.setOnClickListener { submitSearch(views) }
        views.btnSeeMore.setOnClickListener {
            dismissKeyboard(views)
            (activity as? MainActivity)?.openCourtSearch(sortByRating = true)
        }
        views.notificationButton.bindInbox(viewLifecycleOwner)
        views.etHomeSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            submitSearch(views)
            true
        }
        @Suppress("UNCHECKED_CAST")
        (childFragmentManager.findFragmentByTag(DATE_PICKER_TAG) as? MaterialDatePicker<Long>)
            ?.let(::bindDateSelection)
    }

    private fun loadFeaturedCourts(views: FragmentHomeBinding, adapter: HomeFeaturedCourtAdapter) {
        views.featuredProgress.isVisible = true
        views.featuredStatus.isVisible = false
        views.retryFeatured.isVisible = false
        repository.getFeaturedFacilities().addOnCompleteListener { task ->
            if (binding !== views) return@addOnCompleteListener
            views.featuredProgress.isVisible = false
            if (!task.isSuccessful) {
                views.featuredStatus.setText(R.string.home_featured_error)
                views.featuredStatus.isVisible = true
                views.retryFeatured.isVisible = true
                return@addOnCompleteListener
            }
            val facilities = task.result
            views.featuredStatus.setText(R.string.home_featured_empty)
            views.featuredStatus.isVisible = facilities.isEmpty()
            adapter.submitList(facilities)
        }
    }

    private fun RecyclerView.keepCarouselSwipes() {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var startX = 0f
            private var startY = 0f

            override fun onInterceptTouchEvent(recycler: RecyclerView, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = event.x
                        startY = event.y
                        val canSwipe = recycler.canScrollHorizontally(-1) || recycler.canScrollHorizontally(1)
                        recycler.parent.requestDisallowInterceptTouchEvent(canSwipe)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = abs(event.x - startX)
                        val dy = abs(event.y - startY)
                        if (dy > touchSlop && dy > dx) {
                            recycler.parent.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                }
                return false
            }
        })
    }

    private fun showDatePicker() {
        val todayUtc = LocalDate.now(VIETNAM_ZONE).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val selection = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.home_date_picker_title)
            .setSelection(selection.coerceAtLeast(todayUtc))
            .setCalendarConstraints(
                CalendarConstraints.Builder()
                    .setValidator(DateValidatorPointForward.from(todayUtc))
                    .build()
            )
            .build()
        bindDateSelection(picker)
        picker.show(childFragmentManager, DATE_PICKER_TAG)
    }

    private fun bindDateSelection(picker: MaterialDatePicker<Long>) {
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener { timestamp ->
            selectedDate = Instant.ofEpochMilli(timestamp).atZone(ZoneOffset.UTC).toLocalDate()
            updateSearchSelections()
        }
    }

    private fun loadDistrictOptions(views: FragmentHomeBinding) {
        districtOptions?.let {
            showDistrictPicker(it)
            return
        }
        views.btnChooseDistrict.isEnabled = false
        repository.getActiveFacilities().addOnCompleteListener { task ->
            if (binding !== views) return@addOnCompleteListener
            views.btnChooseDistrict.isEnabled = true
            if (!isResumed) return@addOnCompleteListener
            if (!task.isSuccessful) {
                Toast.makeText(requireContext(), R.string.home_district_error, Toast.LENGTH_SHORT).show()
                showDistrictPicker(emptyList())
                return@addOnCompleteListener
            }
            val districts = task.result.map { it.district }.filter { it.isNotBlank() }.distinct()
            districtOptions = districts
            showDistrictPicker(districts)
        }
    }

    private fun showDistrictPicker(districts: List<String>) {
        val choices = listOf(null) + (districts + listOfNotNull(selectedDistrict)).distinct()
            .sortedWith(Collator.getInstance(vietnameseLocale))
        val labels = choices.map { it ?: getString(R.string.court_search_all_districts) }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.home_district_picker_title)
            .setSingleChoiceItems(labels.toTypedArray(), choices.indexOf(selectedDistrict)) { dialog, index ->
                selectedDistrict = choices[index]
                updateSearchSelections()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.court_search_cancel, null)
            .show()
    }

    private fun updateSearchSelections() {
        val views = binding ?: return
        val today = LocalDate.now(VIETNAM_ZONE)
        selectedDate = selectedDate.coerceAtLeast(today)
        views.tvHomeDate.text = if (selectedDate == today) {
            getString(R.string.home_today)
        } else {
            selectedDate.format(DATE_LABEL)
        }
        views.tvHomeDistrict.text = selectedDistrict ?: getString(R.string.home_all_districts_short)
        views.btnChooseDistrict.contentDescription =
            selectedDistrict ?: getString(R.string.court_search_all_districts)
    }

    private fun submitSearch(views: FragmentHomeBinding) {
        dismissKeyboard(views)
        (activity as? MainActivity)?.openCourtSearch(
            keyword = views.etHomeSearch.text.toString().trim(),
            district = selectedDistrict,
            date = selectedDate
        )
    }

    private fun dismissKeyboard(views: FragmentHomeBinding) {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, views.root).hide(WindowInsetsCompat.Type.ime())
        }
        views.etHomeSearch.clearFocus()
    }

    override fun onResume() {
        super.onResume()
        updateSearchSelections()
        val views = binding ?: return
        val user = FirebaseAuth.getInstance().currentUser ?: return
        showGreeting(views, user.displayName)
        profileListener = FirebaseFirestore.getInstance().collection("users").document(user.uid)
            .addSnapshotListener { profile, _ ->
                if (binding === views) showGreeting(views, profile?.getString("fullName") ?: user.displayName)
            }
    }

    private fun showGreeting(views: FragmentHomeBinding, fullName: String?) {
        val givenName = fullName?.trim()?.substringAfterLast(' ').orEmpty()
        views.tvHomeGreeting.text = if (givenName.isEmpty()) {
            getString(R.string.home_greeting)
        } else {
            getString(R.string.home_greeting_named, givenName)
        }
    }

    override fun onPause() {
        profileListener?.remove()
        profileListener = null
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DATE, selectedDate.toString())
        outState.putString(STATE_DISTRICT, selectedDistrict)
    }

    override fun onDestroyView() {
        binding?.featuredCourts?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private companion object {
        const val DATE_PICKER_TAG = "home_date_picker"
        const val STATE_DATE = "home_date"
        const val STATE_DISTRICT = "home_district"
        val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        val DATE_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", vietnameseLocale)
    }
}
