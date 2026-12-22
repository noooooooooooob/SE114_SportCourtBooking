package com.se114.courtbooking.ui.court

import android.app.Dialog
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import androidx.fragment.app.DialogFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.se114.courtbooking.R

class AmenityPhotoDialog : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val name = requireArguments().getString("name").orEmpty()
        val urls = requireArguments().getStringArrayList("urls").orEmpty()
        val initial = savedInstanceState?.getInt("page")
            ?: requireArguments().getInt("page")
        val root = FrameLayout(requireContext()).apply { setBackgroundResource(R.color.night_canvas) }
        val pager = ViewPager2(requireContext())
        root.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pager.adapter = object : RecyclerView.Adapter<PhotoHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PhotoHolder =
                PhotoHolder(ZoomImageView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(-1, -1)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                })

            override fun onBindViewHolder(holder: PhotoHolder, position: Int) {
                holder.image.resetZoom()
                holder.image.contentDescription = "$name, ảnh ${position + 1}"
                holder.image.onZoomChanged = { zoomed -> pager.isUserInputEnabled = !zoomed }
                Glide.with(holder.image).load(urls[position])
                    .placeholder(R.drawable.court_photo_placeholder)
                    .error(R.drawable.court_photo_placeholder).into(holder.image)
            }

            override fun getItemCount() = urls.size
        }
        val header = LinearLayout(requireContext()).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.color.court_photo_scrim)
        }
        val close = TextView(requireContext()).apply {
            text = "✕"
            textSize = 24f
            setTextColor(context.getColor(R.color.night_accent))
            gravity = Gravity.CENTER
            contentDescription = "Đóng ảnh"
            setOnClickListener { dismiss() }
        }
        val title = TextView(requireContext()).apply {
            textSize = 16f
            setTextColor(context.getColor(R.color.home_ink))
        }
        val size = (56 * resources.displayMetrics.density).toInt()
        header.addView(close, LinearLayout.LayoutParams(size, size))
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header, FrameLayout.LayoutParams(-1, size, Gravity.TOP))
        fun update(position: Int) {
            title.text = "$name  ·  ${position + 1} / ${urls.size}"
        }
        pager.setCurrentItem(initial.coerceIn(0, (urls.size - 1).coerceAtLeast(0)), false)
        update(initial)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                pager.isUserInputEnabled = true
                update(position)
            }
        })
        photoPager = pager
        return Dialog(requireContext(), android.R.style.Theme_Material_NoActionBar_Fullscreen).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(root)
        }
    }

    private var photoPager: ViewPager2? = null

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("page", photoPager?.currentItem ?: 0)
    }

    private class PhotoHolder(val image: ZoomImageView) : RecyclerView.ViewHolder(image)

    companion object {
        fun newInstance(name: String, urls: List<String>, page: Int) = AmenityPhotoDialog().apply {
            arguments = Bundle().apply {
                putString("name", name)
                putStringArrayList("urls", ArrayList(urls))
                putInt("page", page)
            }
        }
    }
}

private class ZoomImageView(context: android.content.Context) : AppCompatImageView(context) {
    var onZoomChanged: ((Boolean) -> Unit)? = null
    private val detector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val scale = (scaleX * detector.scaleFactor).coerceIn(1f, 4f)
            scaleX = scale
            scaleY = scale
            if (scale == 1f) {
                translationX = 0f
                translationY = 0f
            }
            onZoomChanged?.invoke(scale > 1f)
            return true
        }
    })
    private var lastX = 0f
    private var lastY = 0f

    fun resetZoom() {
        scaleX = 1f
        scaleY = 1f
        translationX = 0f
        translationY = 0f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        detector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (!detector.isInProgress && scaleX > 1f) {
                val maxX = width * (scaleX - 1) / 2
                val maxY = height * (scaleY - 1) / 2
                translationX = (translationX + event.x - lastX).coerceIn(-maxX, maxX)
                translationY = (translationY + event.y - lastY).coerceIn(-maxY, maxY)
                lastX = event.x
                lastY = event.y
            }
        }
        return true
    }
}
