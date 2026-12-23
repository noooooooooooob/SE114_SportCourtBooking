package com.se114.courtbooking.ui.court

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import com.se114.courtbooking.data.repository.FavoriteFacilities
import com.se114.courtbooking.databinding.ActivityCourtSearchBinding
import com.se114.courtbooking.databinding.DialogCourtFiltersBinding
import com.se114.courtbooking.databinding.HeaderCourtSearchBinding
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class CourtSearchFragment : Fragment() {

    private var _binding: ActivityCourtSearchBinding? = null
    private val binding get() = _binding!!

    private var _header: HeaderCourtSearchBinding? = null
    private val header get() = _header!!

    private val repository by lazy { FacilityRepository() }
    private val adapter = FacilityAdapter(::showFacility)

    private var facilities: List<Facility>? = null
    private var availableIds: Set<String>? = null
    private var resultsReady = false
    private var searchRequest = 0

    private var district: String? = null
    private var date: LocalDate? = null
    private var appliedDistrict: String? = null
    private var appliedDate: LocalDate? = null
    private var keyword = ""
    private var maxPrice: Long? = null
    private var minRating = 0.0
    private var sort = FacilitySort.NAME
    private var location: SearchLocation? = null

    @Suppress("DEPRECATION")
    private var locationRequest: androidx.core.os.CancellationSignal? = null

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate()
        else notifyUser(R.string.court_search_location_denied)
    }

    private val bookingLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK && _header != null) {
            // Chỉ làm mới sau khi đặt thành công để cập nhật tình trạng sân.
            loadFacilities()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = ActivityCourtSearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val results = binding.courtResults
        results.layoutManager = LinearLayoutManager(requireContext())
        _header = HeaderCourtSearchBinding.inflate(layoutInflater, results, false)
        results.adapter = ConcatAdapter(HeaderAdapter(header.root), adapter)

        ViewCompat.setOnApplyWindowInsetsListener(results) { _, insets ->
            // MainActivity already applies the system bars and cutout to the pager.
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomGap = (16 * resources.displayMetrics.density).toInt()
            results.updatePadding(bottom = (keyboard.bottom - bars.bottom).coerceAtLeast(0) + bottomGap)
            insets
        }

        savedInstanceState?.let(::restoreSearch)
        updateControls()

        // Nhận tiêu chí từ Trang chủ kể cả khi tab tìm sân chưa tải xong dữ liệu.
        parentFragmentManager.setFragmentResultListener(CourtSearchCriteria.RESULT_KEY, viewLifecycleOwner) { _, bundle ->
            applyCriteria(CourtSearchCriteria.fromBundle(bundle))
        }

        // Gắn sự kiện các nút lọc & tìm kiếm
        header.btnDate.setOnClickListener { showDateChoices() }
        header.btnDistrict.setOnClickListener { chooseDistrict() }
        header.btnFilters.setOnClickListener { showFilters() }
        header.btnSort.setOnClickListener { showSort() }
        header.btnSearch.setOnClickListener { applySearch() }
        header.etCourtName.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            if (facilities != null) applySearch()
            true
        }
        header.btnRetry.setOnClickListener {
            loadFacilities()
        }

        // Giữ dữ liệu khi chỉ giao diện của tab được tạo lại.
        if (facilities == null) loadFacilities()
        else if (resultsReady) renderResults()
        else checkDate(keepResults = true)
    }

    private fun loadFacilities() {
        val searchHeader = header
        val refreshing = facilities != null
        if (!refreshing) {
            header.btnSearch.isEnabled = false
            header.btnDistrict.isEnabled = false
            adapter.submitList(emptyList())
            showState(R.string.court_search_loading, loading = true)
        }
        repository.getActiveFacilities()
            .addOnSuccessListener { catalog ->
                if (_header === searchHeader) {
                    facilities = catalog
                    header.btnSearch.isEnabled = true
                    header.btnDistrict.isEnabled = true
                    checkDate(keepResults = refreshing)
                }
            }
            .addOnFailureListener { error ->
                if (_header === searchHeader) {
                    Log.w(TAG, "Unable to read facilities", error)
                    if (refreshing) {
                        notifyUser(R.string.court_search_error)
                    } else {
                        header.btnSearch.isEnabled = false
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

    private fun applySearch() {
        requireContext().getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(header.etCourtName.windowToken, 0)
        header.etCourtName.clearFocus()
        keyword = header.etCourtName.text.toString().trim()
        appliedDistrict = district
        appliedDate = date
        checkDate()
    }

    private fun applyCriteria(criteria: CourtSearchCriteria) {
        header.etCourtName.setText(criteria.keyword)
        keyword = criteria.keyword.trim()
        date = criteria.date
        district = criteria.district
        appliedDate = date
        appliedDistrict = district
        updateControls()
        // Khi dữ liệu đang tải, loadFacilities sẽ áp dụng ngày sau khi tải xong.
        if (facilities != null) checkDate() else searchRequest++
    }

    private fun checkDate(keepResults: Boolean = false) {
        val request = ++searchRequest
        val selected = appliedDate
        val previousIds = availableIds
        availableIds = null
        if (selected == null) {
            resultsReady = true
            renderResults()
            return
        }

        resultsReady = false
        if (!keepResults) {
            adapter.submitList(emptyList())
            showState(R.string.court_search_checking_date, loading = true)
        }
        repository.getAvailableFacilityIds(selected.toString())
            .addOnSuccessListener { ids ->
                if (request == searchRequest && _header != null) {
                    availableIds = ids
                    resultsReady = true
                    renderResults()
                }
            }
            .addOnFailureListener { error ->
                if (request == searchRequest && _header != null) {
                    Log.w(TAG, "Unable to check court availability", error)
                    if (keepResults && previousIds != null) {
                        availableIds = previousIds
                        resultsReady = true
                        notifyUser(R.string.court_search_schedule_error)
                        renderResults()
                        return@addOnFailureListener
                    }
                    // Keep the catalog visible if the availability function is unavailable.
                    // The selected date cannot be verified, so show a brief notice and omit
                    // the availability filter instead of presenting an empty search screen.
                    availableIds = null
                    resultsReady = true
                    notifyUser(R.string.court_search_schedule_error)
                    renderResults()
                }
            }
    }

    private fun renderResults() {
        if (!resultsReady || !isAdded) return
        val results = searchFacilities(
            facilities.orEmpty(), keyword, appliedDistrict, maxPrice,
            minRating, sort, location, availableIds
        )
        adapter.submitList(results)
        if (results.isEmpty()) {
            showState(R.string.court_search_empty, R.string.court_search_empty_hint)
        } else {
            header.statePanel.isVisible = false
        }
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

    private fun updateControls() {
        if (!isAdded) return
        header.btnDate.text = date?.format(dateLabel) ?: getString(R.string.court_search_date)
        header.btnDate.contentDescription = date?.let { "${getString(R.string.court_search_optional_date)} ${it.format(fullDateLabel)}" }
            ?: getString(R.string.court_search_date)
        header.btnDistrict.text = district ?: getString(R.string.court_search_district)
        header.btnSort.setText(sortLabels[sort.ordinal])
        val count = listOf(maxPrice != null, minRating > 0).count { it }
        header.btnFilters.text = if (count == 0) getString(R.string.court_search_filters)
        else getString(R.string.court_search_filter_count, count)
    }

    private fun showDateChoices() {
        showCourtDatePicker(requireContext(), date) {
            date = it
            updateControls()
        }
    }

    private fun chooseDistrict() {
        showCourtDistrictPicker(requireContext(), facilities.orEmpty(), district) {
            district = it
            updateControls()
        }
    }

    private fun showFilters() {
        val filters = DialogCourtFiltersBinding.inflate(layoutInflater)
        filters.maxPrice.setText(maxPrice?.toString().orEmpty())
        val labels = ratingChoices.map { value ->
            if (value == 0.0) getString(R.string.court_search_any_rating)
            else getString(R.string.court_search_rating_option, oneDecimal(value))
        }
        filters.minRating.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, labels)
        filters.minRating.setSelection(ratingChoices.indexOf(minRating).coerceAtLeast(0))
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.court_search_filters)
            .setView(filters.root)
            .setNegativeButton(R.string.court_search_cancel, null)
            .setNeutralButton(R.string.court_search_reset) { _, _ ->
                maxPrice = null
                minRating = 0.0
                updateControls()
                renderResults()
            }
            .setPositiveButton(R.string.court_search_apply) { _, _ ->
                maxPrice = filters.maxPrice.text.toString().toLongOrNull()
                minRating = ratingChoices[filters.minRating.selectedItemPosition]
                updateControls()
                renderResults()
            }
            .show()
    }

    private fun showSort() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.court_search_sort_title)
            .setSingleChoiceItems(sortLabels.map { getString(it) }.toTypedArray(), sort.ordinal) { dialog, index ->
                dialog.dismiss()
                locationRequest?.cancel()
                locationRequest = null
                val selection = FacilitySort.entries[index]
                if (selection == FacilitySort.DISTANCE && location == null) {
                    if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_COARSE_LOCATION)
                        == PackageManager.PERMISSION_GRANTED) {
                        locate()
                    } else {
                        locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                } else {
                    sort = selection
                    updateControls()
                    renderResults()
                }
            }
            .show()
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
                    location = SearchLocation(fix.latitude, fix.longitude)
                    sort = FacilitySort.DISTANCE
                    updateControls()
                    renderResults()
                }
            }
        } catch (error: SecurityException) {
            locationRequest = null
            notifyUser(R.string.court_search_location_denied)
        } catch (error: IllegalArgumentException) {
            locationRequest = null
            notifyUser(R.string.court_search_location_missing)
        }
    }

    private fun showFacility(facility: Facility) {
        bookingLauncher.launch(FacilityBookingActivity.createIntent(requireContext(), facility))
    }

    private fun notifyUser(@StringRes message: Int) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _header?.let {
            outState.putString("draftKeyword", it.etCourtName.text.toString())
        }
        outState.putString("district", district)
        outState.putString("date", date?.toString())
        outState.putString("appliedDistrict", appliedDistrict)
        outState.putString("appliedDate", appliedDate?.toString())
        outState.putString("keyword", keyword)
        maxPrice?.let { outState.putLong("maxPrice", it) }
        outState.putDouble("minRating", minRating)
        outState.putString("sort", sort.name)
        location?.let { outState.putDoubleArray("location", doubleArrayOf(it.latitude, it.longitude)) }
    }

    private fun restoreSearch(state: Bundle) {
        district = state.getString("district")
        date = state.getString("date")?.let(LocalDate::parse)
        appliedDistrict = state.getString("appliedDistrict")
        appliedDate = state.getString("appliedDate")?.let(LocalDate::parse)
        keyword = state.getString("keyword").orEmpty()
        maxPrice = state.getLong("maxPrice").takeIf { state.containsKey("maxPrice") }
        minRating = state.getDouble("minRating")
        sort = state.getString("sort")?.let(FacilitySort::valueOf) ?: FacilitySort.NAME
        location = state.getDoubleArray("location")?.let { SearchLocation(it[0], it[1]) }
    }

    override fun onDestroyView() {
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
        const val TAG = "CourtSearch"
        val dateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", vietnameseLocale)
        val fullDateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", vietnameseLocale)
        val sortLabels = intArrayOf(
            R.string.court_search_sort_name, R.string.court_search_sort_distance,
            R.string.court_search_sort_price, R.string.court_search_sort_rating
        )
        val ratingChoices = listOf(0.0, 3.0, 4.0, 4.5)
    }
}
