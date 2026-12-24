package com.se114.courtbooking.ui.court

import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.data.repository.FacilityRepository
import java.time.LocalDate

internal sealed class CourtSearchUiState {
    data object Loading : CourtSearchUiState()
    data object CheckingDate : CourtSearchUiState()
    data class Results(val items: List<FacilityResult>) : CourtSearchUiState()
    data object Error : CourtSearchUiState()
}

internal data class CourtSearchControls(
    val district: String? = null,
    val date: LocalDate? = null,
    val maxPrice: Long? = null,
    val minRating: Double = 0.0,
    val sort: FacilitySort = FacilitySort.NAME
)

internal class CourtSearchViewModel : ViewModel() {
    private val repository = FacilityRepository()

    private var facilities: List<Facility>? = null
    private var availableIds: Set<String>? = null
    private var resultsReady = false
    private var searchRequest = 0

    var appliedDistrict: String? = null
        private set
    var appliedDate: LocalDate? = null
        private set
    var keyword: String = ""
        private set
    var location: SearchLocation? = null
        private set

    private val _controls = MutableLiveData(CourtSearchControls())
    val controls: LiveData<CourtSearchControls> = _controls

    private val _uiState = MutableLiveData<CourtSearchUiState>(CourtSearchUiState.Loading)
    val uiState: LiveData<CourtSearchUiState> = _uiState

    private val _noticeRes = MutableLiveData<Int?>(null)
    val noticeRes: LiveData<Int?> = _noticeRes

    fun hasFacilities(): Boolean = facilities != null

    fun currentFacilities(): List<Facility> = facilities.orEmpty()

    fun currentControls(): CourtSearchControls = _controls.value ?: CourtSearchControls()

    fun loadFacilities() {
        val refreshing = facilities != null
        if (!refreshing) {
            _uiState.value = CourtSearchUiState.Loading
        }
        repository.getActiveFacilities()
            .addOnSuccessListener { catalog ->
                facilities = catalog
                checkDate(keepResults = refreshing)
            }
            .addOnFailureListener { error ->
                Log.w("CourtSearchViewModel", "Unable to read facilities", error)
                if (refreshing) {
                    _noticeRes.value = R.string.court_search_error
                } else {
                    facilities = null
                    _uiState.value = CourtSearchUiState.Error
                }
            }
    }

    fun setDate(date: LocalDate?) {
        _controls.value = currentControls().copy(date = date)
    }

    fun setDistrict(district: String?) {
        _controls.value = currentControls().copy(district = district)
    }

    fun setFilters(maxPrice: Long?, minRating: Double) {
        _controls.value = currentControls().copy(maxPrice = maxPrice, minRating = minRating)
        renderResults()
    }

    fun setSort(sort: FacilitySort) {
        _controls.value = currentControls().copy(sort = sort)
        renderResults()
    }

    fun setLocationAndSort(newLocation: SearchLocation) {
        location = newLocation
        _controls.value = currentControls().copy(sort = FacilitySort.DISTANCE)
        renderResults()
    }

    fun restoreState(
        district: String?,
        date: LocalDate?,
        appliedDistrict: String?,
        appliedDate: LocalDate?,
        keyword: String,
        maxPrice: Long?,
        minRating: Double,
        sort: FacilitySort,
        location: SearchLocation?
    ) {
        this.appliedDistrict = appliedDistrict
        this.appliedDate = appliedDate
        this.keyword = keyword
        this.location = location
        _controls.value = CourtSearchControls(
            district = district,
            date = date,
            maxPrice = maxPrice,
            minRating = minRating,
            sort = sort
        )
    }

    fun applySearch(newKeyword: String) {
        val c = currentControls()
        keyword = newKeyword.trim()
        appliedDistrict = c.district
        appliedDate = c.date
        checkDate()
    }

    fun applyCriteria(criteria: CourtSearchCriteria) {
        keyword = criteria.keyword.trim()
        appliedDistrict = criteria.district
        appliedDate = criteria.date
        _controls.value = currentControls().copy(
            district = criteria.district,
            date = criteria.date
        )
        if (facilities != null) {
            checkDate()
        } else {
            searchRequest++
        }
    }

    private fun checkDate(keepResults: Boolean = false) {
        val request = ++searchRequest
        val selected = appliedDate
        availableIds = null
        if (selected == null) {
            resultsReady = true
            renderResults()
            return
        }

        resultsReady = false
        if (!keepResults) {
            _uiState.value = CourtSearchUiState.CheckingDate
        }
        repository.getAvailableFacilityIds(selected.toString())
            .addOnSuccessListener { ids ->
                if (request == searchRequest) {
                    availableIds = ids
                    resultsReady = true
                    renderResults()
                }
            }
            .addOnFailureListener { error ->
                if (request == searchRequest) {
                    Log.w("CourtSearchViewModel", "Unable to check court availability", error)
                    availableIds = null
                    resultsReady = true
                    _noticeRes.value = R.string.court_search_schedule_error
                    renderResults()
                }
            }
    }

    private fun renderResults() {
        if (!resultsReady) return
        val c = currentControls()
        val results = searchFacilities(
            facilities.orEmpty(), keyword, appliedDistrict, c.maxPrice,
            c.minRating, c.sort, location, availableIds
        )
        _uiState.value = CourtSearchUiState.Results(results)
    }

    fun consumeNotice() {
        _noticeRes.value = null
    }
}
