package com.se114.courtbooking.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.se114.courtbooking.R
import com.se114.courtbooking.data.model.Facility
import com.se114.courtbooking.databinding.ItemHomeFeaturedCourtBinding
import com.se114.courtbooking.ui.court.oneDecimal
import com.se114.courtbooking.ui.court.priceText

internal class HomeFeaturedCourtAdapter(
    private val onFacilityClicked: (Facility) -> Unit
) : ListAdapter<Facility, HomeFeaturedCourtAdapter.CourtHolder>(Diff) {

    private var adaptiveCardWidthPx = 0
    private val widthListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        (view as RecyclerView).post { resizeCards(view) }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recyclerView.addOnLayoutChangeListener(widthListener)
        recyclerView.post { resizeCards(recyclerView) }
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeOnLayoutChangeListener(widthListener)
        super.onDetachedFromRecyclerView(recyclerView)
    }

    private fun resizeCards(recyclerView: RecyclerView) {
        val availableWidth = recyclerView.width - recyclerView.paddingStart - recyclerView.paddingEnd
        if (availableWidth <= 0) return
        val maxWidth = recyclerView.resources.getDimensionPixelSize(R.dimen.home_dp_344)
        val nextWidth = minOf(maxWidth, availableWidth)
        if (adaptiveCardWidthPx == nextWidth) return

        adaptiveCardWidthPx = nextWidth
        notifyItemRangeChanged(0, itemCount, WIDTH_CHANGED)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CourtHolder {
        val binding = ItemHomeFeaturedCourtBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return CourtHolder(binding)
    }

    override fun onBindViewHolder(holder: CourtHolder, position: Int) {
        holder.setCardWidth(adaptiveCardWidthPx)
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(holder: CourtHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) onBindViewHolder(holder, position)
        else holder.setCardWidth(adaptiveCardWidthPx)
    }

    inner class CourtHolder(private val binding: ItemHomeFeaturedCourtBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun setCardWidth(widthPx: Int) {
            if (widthPx > 0 && binding.root.layoutParams.width != widthPx) {
                binding.root.updateLayoutParams { width = widthPx }
            }
        }

        fun bind(facility: Facility) {
            val context = binding.root.context
            binding.courtName.text = facility.name
            binding.courtAddress.text = facility.address
            binding.courtPrice.text = context.priceText(facility.minPrice)
            if (facility.ratingAvg > 0) {
                val rating = oneDecimal(facility.ratingAvg)
                binding.courtRating.text = rating
                binding.courtRating.contentDescription = context.getString(R.string.home_rating_label, rating)
            } else {
                binding.courtRating.setText(R.string.court_search_no_ratings)
                binding.courtRating.contentDescription = null
            }
            binding.root.setOnClickListener { onFacilityClicked(facility) }

            val imageUrl = facility.images.firstOrNull { it.startsWith("https://", ignoreCase = true) }
            Glide.with(binding.courtPhoto)
                .load(imageUrl)
                .placeholder(R.drawable.court_photo_placeholder)
                .fallback(R.drawable.court_photo_placeholder)
                .error(R.drawable.court_photo_placeholder)
                .into(binding.courtPhoto)
        }
    }

    private companion object Diff : DiffUtil.ItemCallback<Facility>() {
        const val WIDTH_CHANGED = "width"

        override fun areItemsTheSame(oldItem: Facility, newItem: Facility): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Facility, newItem: Facility): Boolean =
            oldItem == newItem
    }
}
