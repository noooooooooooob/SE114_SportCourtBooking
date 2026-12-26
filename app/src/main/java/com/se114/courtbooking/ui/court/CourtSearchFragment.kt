package com.se114.courtbooking.ui.court

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.ActivityCourtSearchBinding
import com.se114.courtbooking.databinding.HeaderCourtSearchBinding
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class CourtSearchFragment : Fragment() {

    private var _binding: ActivityCourtSearchBinding? = null
    private val binding get() = _binding!!

    private var _header: HeaderCourtSearchBinding? = null
    private val header get() = _header!!

    private val viewModel by lazy { ViewModelProvider(this)[CourtSearchViewModel::class.java] }
    private val adapter = FacilityAdapter(::showFacility)
    private var resumedOnce = false

    @Suppress("DEPRECATION")
    private var locationRequest: androidx.core.os.CancellationSignal? = null

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate()
        else notifyUser(R.string.court_search_location_denied)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivityCourtSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    private var pendingMinRating = 0.0
    private val ratingButtons = mutableListOf<TextView>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val results = binding.courtResults
        results.layoutManager = LinearLayoutManager(requireContext())
        _header = HeaderCourtSearchBinding.inflate(layoutInflater, results, false)
        results.adapter = ConcatAdapter(HeaderAdapter(header.root), adapter)

        ViewCompat.setOnApplyWindowInsetsListener(results) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomGap = (16 * resources.displayMetrics.density).toInt()
            results.updatePadding(bottom = (keyboard.bottom - bars.bottom).coerceAtLeast(0) + bottomGap)
            insets
        }

        savedInstanceState?.let(::restoreSearch)

        // Nhận tiêu chí tìm kiếm từ Trang chủ kể cả khi tab tìm sân chưa tải xong dữ liệu.
        parentFragmentManager.setFragmentResultListener(CourtSearchCriteria.RESULT_KEY, viewLifecycleOwner) { _, bundle ->
            val criteria = CourtSearchCriteria.fromBundle(bundle)
            header.etCourtName.setText(criteria.keyword)
            viewModel.applyCriteria(criteria)
        }

        header.btnDate.setOnClickListener { showDateChoices() }
        header.btnTimeSlot.setOnClickListener { showTimeSlotChoices() }
        header.btnDistrict.setOnClickListener { chooseDistrict() }
        header.btnFilters.setOnClickListener { toggleFilterPanel() }
        header.btnSort.setOnClickListener { showSort() }
        setupFilterPanel()
        header.etCourtName.doAfterTextChanged { text ->
            if (viewModel.hasFacilities()) {
                viewModel.setKeyword(text?.toString().orEmpty())
            }
        }
        header.etCourtName.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            applySearch()
            true
        }
        header.btnRetry.setOnClickListener { viewModel.loadFacilities() }

        observeViewModel()
        viewModel.loadFacilities()
    }

    private fun observeViewModel() {
        viewModel.controls.observe(viewLifecycleOwner) { controls ->
            updateControls(controls)
        }
        viewModel.noticeRes.observe(viewLifecycleOwner) { res ->
            if (res != null) {
                notifyUser(res)
                viewModel.consumeNotice()
            }
        }
        viewModel.uiState.observe(viewLifecycleOwner) { state ->
            when (state) {
                CourtSearchUiState.Loading -> {
                    header.btnDistrict.isEnabled = false
                    adapter.submitList(emptyList())
                    showState(R.string.court_search_loading, loading = true)
                }
                CourtSearchUiState.CheckingDate -> {
                    header.btnDistrict.isEnabled = true
                    adapter.submitList(emptyList())
                    showState(R.string.court_search_checking_date, loading = true)
                }
                is CourtSearchUiState.Results -> {
                    header.btnDistrict.isEnabled = true
                    adapter.submitList(state.items)
                    if (state.items.isEmpty()) {
                        showState(R.string.court_search_empty, R.string.court_search_empty_hint)
                    } else {
                        header.statePanel.isVisible = false
                    }
                }
                CourtSearchUiState.Error -> {
                    header.btnDistrict.isEnabled = false
                    showState(
                        R.string.court_search_error,
                        R.string.court_search_error_hint,
                        retry = true
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (resumedOnce && _header != null) viewModel.loadFacilities()
        resumedOnce = true
    }

    private fun applySearch() {
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(header.etCourtName.windowToken, 0)
        header.etCourtName.clearFocus()
        viewModel.applySearch(header.etCourtName.text.toString())
    }

    private fun showState(@StringRes title: Int, @StringRes hint: Int = 0, loading: Boolean = false, retry: Boolean = false) {
        if (!isAdded) return
        header.stateTitle.setText(title)
        header.stateHint.isVisible = hint != 0
        if (hint != 0) header.stateHint.setText(hint)
        header.loadingSpinner.isVisible = loading
        header.btnRetry.isVisible = retry
        header.statePanel.isVisible = true
    }

    private fun updateControls(controls: CourtSearchControls) {
        if (!isAdded) return
        header.btnDate.text = controls.date?.format(dateLabel) ?: getString(R.string.court_search_date)
        header.btnDate.contentDescription = controls.date?.let {
            "${getString(R.string.court_search_optional_date)} ${it.format(fullDateLabel)}"
        } ?: getString(R.string.court_search_date)
        header.btnTimeSlot.text = if (controls.timeSlots.isEmpty()) {
            getString(R.string.court_search_time_slot)
        } else {
            formatSearchTimeRanges(controls.timeSlots)
        }
        header.btnDistrict.text = controls.district ?: getString(R.string.court_search_district)
        header.btnSort.setText(sortLabels[controls.sort.ordinal])
        val count = listOf(controls.maxPrice != null, controls.minRating > 0).count { it }
        header.btnFilters.text = if (count == 0) getString(R.string.court_search_filters)
        else getString(R.string.court_search_filter_count, count)
    }

    private fun showDateChoices() {
        showCourtDatePicker(header.btnDate, viewModel.currentControls().date) {
            viewModel.setDate(it)
        }
    }

    private fun showTimeSlotChoices() {
        val current = viewModel.currentControls()
        showCourtTimeSlotPicker(
            header.btnTimeSlot,
            current.date,
            current.timeSlots,
            current.matchWholeRange
        ) { slots, matchWholeRange ->
            viewModel.setTimeSlots(slots, matchWholeRange)
        }
    }

    private fun chooseDistrict() {
        showCourtDistrictPicker(header.btnDistrict, viewModel.currentFacilities(), viewModel.currentControls().district) {
            viewModel.setDistrict(it)
        }
    }

    private fun setupFilterPanel() {
        val density = resources.displayMetrics.density
        ratingButtons.clear()
        header.filterRatingRow.removeAllViews()
        ratingChoices.forEachIndexed { index, value ->
            val label = if (value == 0.0) getString(R.string.schedule_all)
            else "${value.toInt()}★+"
            val chip = TextView(requireContext()).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    (36 * density).toInt(),
                    if (value == 0.0) 1.35f else 1f
                ).apply {
                    if (index > 0) marginStart = (6 * density).toInt()
                }
                setOnClickListener {
                    pendingMinRating = value
                    renderRatingChips()
                }
            }
            ratingButtons.add(chip)
            header.filterRatingRow.addView(chip)
        }
        header.btnFilterReset.setOnClickListener {
            header.etFilterMaxPrice.setText("")
            pendingMinRating = 0.0
            renderRatingChips()
            viewModel.setFilters(null, 0.0)
            toggleFilterPanel(forceShow = false)
        }
        header.btnFilterApply.setOnClickListener {
            val price = header.etFilterMaxPrice.text.toString().toLongOrNull()
            viewModel.setFilters(price, pendingMinRating)
            toggleFilterPanel(forceShow = false)
        }
    }

    private fun renderRatingChips() {
        ratingChoices.forEachIndexed { index, value ->
            val chip = ratingButtons.getOrNull(index) ?: return@forEachIndexed
            val selected = value == pendingMinRating
            chip.setBackgroundResource(
                if (selected) R.drawable.bg_mode_toggle_active else R.drawable.bg_night_field
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (selected) R.color.night_on_accent else R.color.court_ink
                )
            )
            chip.setTypeface(null, if (selected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        }
    }

    private fun toggleFilterPanel(forceShow: Boolean? = null) {
        val nextVisible = forceShow ?: !header.filterPanel.isVisible
        if (nextVisible) {
            val current = viewModel.currentControls()
            header.etFilterMaxPrice.setText(current.maxPrice?.toString().orEmpty())
            pendingMinRating = current.minRating
            renderRatingChips()
        } else {
            requireContext().getSystemService(InputMethodManager::class.java)
                ?.hideSoftInputFromWindow(header.etFilterMaxPrice.windowToken, 0)
            header.etFilterMaxPrice.clearFocus()
        }
        TransitionManager.beginDelayedTransition(header.headerRoot, AutoTransition().setDuration(200))
        header.filterPanel.isVisible = nextVisible
    }

    private fun showSort() {
        val current = viewModel.currentControls()
        val labels = sortLabels.map { getString(it) }
        showCourtDropdown(header.btnSort, labels, current.sort.ordinal) { index ->
            locationRequest?.cancel()
            locationRequest = null
            val selection = FacilitySort.entries[index]
            if (selection == FacilitySort.DISTANCE && viewModel.location == null) {
                if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) {
                    locate()
                } else {
                    locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            } else {
                viewModel.setSort(selection)
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun locate() {
        val manager = requireContext().getSystemService(LocationManager::class.java) ?: return
        val providers = manager.getProviders(true)
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers }
        if (provider == null) {
            notifyUser(R.string.court_search_location_missing)
            return
        }

        val request = androidx.core.os.CancellationSignal()
        locationRequest = request
        notifyUser(R.string.court_search_location_loading)
        try {
            LocationManagerCompat.getCurrentLocation(manager, provider, request, ContextCompat.getMainExecutor(requireContext())) { fix ->
                if (locationRequest !== request || !isAdded) return@getCurrentLocation
                locationRequest = null
                if (fix == null) {
                    notifyUser(R.string.court_search_location_missing)
                } else {
                    viewModel.setLocationAndSort(SearchLocation(fix.latitude, fix.longitude))
                }
            }
        } catch (_: SecurityException) {
            locationRequest = null
            notifyUser(R.string.court_search_location_denied)
        } catch (_: IllegalArgumentException) {
            locationRequest = null
            notifyUser(R.string.court_search_location_missing)
        }
    }

    private fun showFacility(facility: Facility) {
        startActivity(FacilityBookingActivity.createIntent(requireContext(), facility))
    }

    private fun notifyUser(@StringRes message: Int) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _header?.let {
            outState.putString("draftKeyword", it.etCourtName.text.toString())
        }
        val c = viewModel.currentControls()
        outState.putString("district", c.district)
        outState.putString("date", c.date?.toString())
        outState.putStringArrayList("timeSlots", ArrayList(c.timeSlots.map { "${it.startTime}|${it.endTime}" }))
        outState.putBoolean("matchWholeRange", c.matchWholeRange)
        outState.putString("appliedDistrict", viewModel.appliedDistrict)
        outState.putString("appliedDate", viewModel.appliedDate?.toString())
        outState.putStringArrayList("appliedTimeSlots", ArrayList(viewModel.appliedTimeSlots.map { "${it.startTime}|${it.endTime}" }))
        outState.putBoolean("appliedMatchWholeRange", viewModel.appliedMatchWholeRange)
        outState.putString("keyword", viewModel.keyword)
        c.maxPrice?.let { outState.putLong("maxPrice", it) }
        outState.putDouble("minRating", c.minRating)
        outState.putString("sort", c.sort.name)
        viewModel.location?.let { outState.putDoubleArray("location", doubleArrayOf(it.latitude, it.longitude)) }
    }

    private fun restoreSearch(state: Bundle) {
        fun parseRanges(list: List<String>?): List<SearchTimeSlot> = list.orEmpty().mapNotNull { raw ->
            val parts = raw.split("|")
            if (parts.size == 2) SearchTimeSlot(parts[0], parts[1]) else null
        }
        viewModel.restoreState(
            district = state.getString("district"),
            date = state.getString("date")?.let(LocalDate::parse),
            timeSlots = parseRanges(state.getStringArrayList("timeSlots")),
            matchWholeRange = state.getBoolean("matchWholeRange", true),
            appliedDistrict = state.getString("appliedDistrict"),
            appliedDate = state.getString("appliedDate")?.let(LocalDate::parse),
            appliedTimeSlots = parseRanges(state.getStringArrayList("appliedTimeSlots")),
            appliedMatchWholeRange = state.getBoolean("appliedMatchWholeRange", true),
            keyword = state.getString("keyword").orEmpty(),
            maxPrice = state.getLong("maxPrice").takeIf { state.containsKey("maxPrice") },
            minRating = state.getDouble("minRating"),
            sort = state.getString("sort")?.let(FacilitySort::valueOf) ?: FacilitySort.NAME,
            location = state.getDoubleArray("location")?.let { SearchLocation(it[0], it[1]) }
        )
    }

    override fun onDestroyView() {
        resumedOnce = false
        locationRequest?.cancel()
        _header = null
        _binding = null
        super.onDestroyView()
    }

    private class HeaderAdapter(private val header: View) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int = 1
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(header) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    private companion object {
        val dateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", vietnameseLocale)
        val fullDateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", vietnameseLocale)
        val sortLabels = intArrayOf(
            R.string.court_search_sort_name, R.string.court_search_sort_distance,
            R.string.court_search_sort_price, R.string.court_search_sort_rating
        )
        val ratingChoices = listOf(0.0, 1.0, 2.0, 3.0, 4.0)
    }
}
