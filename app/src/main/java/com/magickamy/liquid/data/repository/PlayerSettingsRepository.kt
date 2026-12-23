package com.magickamy.liquid.data.repository

import android.content.Context
import com.magickamy.liquid.data.model.VideoPlayerSettings
import com.magickamy.liquid.utils.StorageUtils

/** Keeps the existing JSON file (and old seek-time preference) as the source of truth. */
class PlayerSettingsRepository(context: Context) {
    private val appContext = context.applicationContext

    fun load(): VideoPlayerSettings = StorageUtils.loadVideoPlayerSettings(appContext)
    fun save(settings: VideoPlayerSettings) = StorageUtils.saveVideoPlayerSettings(appContext, settings)
}
