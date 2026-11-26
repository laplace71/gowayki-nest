package com.gowayki.nesh.core.session

import android.content.Context
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

actual object ChatPreferencesStore {
    private const val FILE = "wayki_audio_preferences"
    private const val KEY = "default_route_group"

    actual fun defaultRouteGroupId(): String? = runCatching {
        AndroidSosContext.appContext
            ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            ?.getString(KEY, null)
    }.getOrNull()

    actual fun setDefaultRouteGroupId(conversationId: String) {
        runCatching {
            AndroidSosContext.appContext
                ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                ?.edit()?.putString(KEY, conversationId)?.apply()
        }
    }
}
