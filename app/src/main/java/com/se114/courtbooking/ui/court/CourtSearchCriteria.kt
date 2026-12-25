package com.se114.courtbooking.ui.court

import android.os.Bundle
import androidx.core.os.bundleOf
import java.time.LocalDate

/** Tiêu chí được gửi từ Trang chủ sang màn Tìm sân qua Fragment Result. */
internal data class CourtSearchCriteria(
    val keyword: String,
    val date: LocalDate?,
    val district: String?
) {
    fun toBundle(): Bundle = bundleOf(
        "keyword" to keyword,
        "date" to date?.toString(),
        "district" to district
    )

    companion object {
        const val RESULT_KEY = "court_search_criteria"

        fun fromBundle(bundle: Bundle): CourtSearchCriteria = CourtSearchCriteria(
            keyword = bundle.getString("keyword").orEmpty(),
            date = bundle.getString("date")?.let(LocalDate::parse),
            district = bundle.getString("district")
        )
    }
}
