package com.se114.courtbooking.ui.court

import android.Manifest
import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Bundle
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
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.ActivityCourtSearchBinding
import com.se114.courtbooking.databinding.DialogCourtFiltersBinding
import com.se114.courtbooking.databinding.HeaderCourtSearchBinding
import java.text.Collator
import java.time.LocalDate
import java.time.ZoneId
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

        header.btnDate.setOnClickListener { showDateChoices() }
        header.btnDistrict.setOnClickListener { chooseDistrict() }
        header.btnFilters.setOnClickListener { showFilters() }
        header.btnSort.setOnClickListener { showSort() }
        header.btnSearch.setOnClickListener { applySearch() }
        header.etCourtName.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            if (viewModel.hasFacilities()) applySearch()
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
                    header.btnSearch.isEnabled = false
                    header.btnDistrict.isEnabled = false
                    adapter.submitList(emptyList())
                    showState(R.string.court_search_loading, loading = true)
                }
                CourtSearchUiState.CheckingDate -> {
                    header.btnSearch.isEnabled = true
                    header.btnDistrict.isEnabled = true
                    adapter.submitList(emptyList())
                    showState(R.string.court_search_checking_date, loading = true)
                }
                is CourtSearchUiState.Results -> {
                    header.btnSearch.isEnabled = true
                    header.btnDistrict.isEnabled = true
                    adapter.submitList(state.items)
                    if (state.items.isEmpty()) {
                        showState(R.string.court_search_empty, R.string.court_search_empty_hint)
                    } else {
                        header.statePanel.isVisible = false
                    }
                }
                CourtSearchUiState.Error -> {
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
        header.btnDistrict.text = controls.district ?: getString(R.string.court_search_district)
        header.btnSort.setText(sortLabels[controls.sort.ordinal])
        val count = listOf(controls.maxPrice != null, controls.minRating > 0).count { it }
        header.btnFilters.text = if (count == 0) getString(R.string.court_search_filters)
        else getString(R.string.court_search_filter_count, count)
    }

    private fun showDateChoices() {
        val earliest = LocalDate.now(vietnamZone)
        val initial = viewModel.currentControls().date?.coerceAtLeast(earliest) ?: earliest
        val picker = DatePickerDialog(requireContext(), { _, year, month, day ->
            viewModel.setDate(LocalDate.of(year, month + 1, day))
        }, initial.year, initial.monthValue - 1, initial.dayOfMonth)
        picker.datePicker.minDate = earliest.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        picker.setButton(DialogInterface.BUTTON_POSITIVE, getString(R.string.court_search_apply), picker)
        picker.setButton(DialogInterface.BUTTON_NEGATIVE, getString(R.string.court_search_cancel), picker)
        picker.setButton(DialogInterface.BUTTON_NEUTRAL, getString(R.string.court_search_any_date)) { _, _ ->
            viewModel.setDate(null)
        }
        picker.show()
    }

    private fun chooseDistrict() {
        val districts = viewModel.currentFacilities().map { it.district }.filter { it.isNotBlank() }.distinct()
            .sortedWith(Collator.getInstance(vietnameseLocale))
        val labels = listOf(getString(R.string.court_search_all_districts)) + districts
        val currentDistrict = viewModel.currentControls().district
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.court_search_district)
            .setSingleChoiceItems(labels.toTypedArray(), districts.indexOf(currentDistrict) + 1) { dialog, index ->
                viewModel.setDistrict(districts.getOrNull(index - 1))
                dialog.dismiss()
            }
            .setNegativeButton(R.string.court_search_cancel, null)
            .show()
    }

    private fun showFilters() {
        val current = viewModel.currentControls()
        val filters = DialogCourtFiltersBinding.inflate(layoutInflater)
        filters.maxPrice.setText(current.maxPrice?.toString().orEmpty())
        val labels = ratingChoices.map { value ->
            if (value == 0.0) getString(R.string.court_search_any_rating)
            else getString(R.string.court_search_rating_option, oneDecimal(value))
        }
        filters.minRating.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, labels)
        filters.minRating.setSelection(ratingChoices.indexOf(current.minRating).coerceAtLeast(0))
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.court_search_filters)
            .setView(filters.root)
            .setNegativeButton(R.string.court_search_cancel, null)
            .setNeutralButton(R.string.court_search_reset) { _, _ ->
                viewModel.setFilters(null, 0.0)
            }
            .setPositiveButton(R.string.court_search_apply) { _, _ ->
                val price = filters.maxPrice.text.toString().toLongOrNull()
                val rating = ratingChoices[filters.minRating.selectedItemPosition]
                viewModel.setFilters(price, rating)
            }
            .show()
    }

    private fun showSort() {
        val current = viewModel.currentControls()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.court_search_sort_title)
            .setSingleChoiceItems(sortLabels.map { getString(it) }.toTypedArray(), current.sort.ordinal) { dialog, index ->
                dialog.dismiss()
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
        outState.putString("appliedDistrict", viewModel.appliedDistrict)
        outState.putString("appliedDate", viewModel.appliedDate?.toString())
        outState.putString("keyword", viewModel.keyword)
        c.maxPrice?.let { outState.putLong("maxPrice", it) }
        outState.putDouble("minRating", c.minRating)
        outState.putString("sort", c.sort.name)
        viewModel.location?.let { outState.putDoubleArray("location", doubleArrayOf(it.latitude, it.longitude)) }
    }

    private fun restoreSearch(state: Bundle) {
        viewModel.restoreState(
            district = state.getString("district"),
            date = state.getString("date")?.let(LocalDate::parse),
            appliedDistrict = state.getString("appliedDistrict"),
            appliedDate = state.getString("appliedDate")?.let(LocalDate::parse),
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
        val vietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
        val dateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM", vietnameseLocale)
        val fullDateLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", vietnameseLocale)
        val sortLabels = intArrayOf(
            R.string.court_search_sort_name, R.string.court_search_sort_distance,
            R.string.court_search_sort_price, R.string.court_search_sort_rating
        )
        val ratingChoices = listOf(0.0, 3.0, 4.0, 4.5)
    }
}
