package com.se114.courtbooking.ui.profile

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.util.AtomicFile
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.util.tryWrite
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.firebase.auth.FirebaseUser
import com.se114.courtbooking.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun Context.avatarFile(uid: String) = File(noBackupFilesDir, "avatar_${Uri.encode(uid)}.jpg")

internal fun ImageView.showProfileAvatar(user: FirebaseUser) {
    val icon = ContextCompat.getDrawable(context, R.drawable.ic_person)!!.mutate()
    icon.setTint(ContextCompat.getColor(context, R.color.court_accent))
    val placeholder = InsetDrawable(icon, 0.21f)
    val file = context.avatarFile(user.uid)
    val photo = if (file.isFile) file else user.photoUrl?.takeIf { it.scheme == "https" }
    Glide.with(this)
        .load(photo)
        .circleCrop()
        .skipMemoryCache(true)
        .diskCacheStrategy(DiskCacheStrategy.NONE)
        .placeholder(placeholder)
        .error(placeholder)
        .into(this)
}

internal enum class AvatarState { IDLE, SAVING, SAVED, ERROR }

internal class ProfileAvatarModel(application: Application) : AndroidViewModel(application) {
    private val current = MutableLiveData(AvatarState.IDLE)
    val state: LiveData<AvatarState> = current

    fun save(uid: String, uri: Uri) {
        if (current.value == AvatarState.SAVING) return
        current.value = AvatarState.SAVING
        viewModelScope.launch {
            current.value = try {
                withContext(Dispatchers.IO) { getApplication<Application>().saveProfileAvatar(uid, uri) }
                AvatarState.SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                AvatarState.ERROR
            }
        }
    }

    fun acknowledge() {
        current.value = AvatarState.IDLE
    }
}

// Copy the cropped photo while the picker grant is valid. Never keep the original or its metadata.
internal fun Context.saveProfileAvatar(uid: String, uri: Uri) {
    val glide = Glide.with(applicationContext)
    val request = glide.asBitmap()
        .load(uri)
        .centerCrop()
        .disallowHardwareConfig()
        .diskCacheStrategy(DiskCacheStrategy.NONE)
        .skipMemoryCache(true)
        .submit(512, 512)
    try {
        val bitmap = request.get()
        AtomicFile(avatarFile(uid)).tryWrite { output ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
        }
    } finally {
        glide.clear(request)
    }
}
