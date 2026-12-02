package com.gowayki.nesh.core.session

import android.content.Context
import com.gowayki.nesh.app.features.sos.domain.model.AndroidSosContext

actual object ChatPreferencesStore {
    private const val FILE = "wayki_audio_preferences"
    private fun key(scope: String) = "default_route_group|$scope"

    actual fun defaultRouteGroupId(scope: String): String? = runCatching {
        AndroidSosContext.appContext
            ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            ?.getString(key(scope), null)
    }.getOrNull()

    actual fun setDefaultRouteGroupId(conversationId: String, scope: String) {
        runCatching {
            AndroidSosContext.appContext
                ?.getSharedPreferences(FILE, Context.MODE_PRIVATE)
                ?.edit()?.putString(key(scope), conversationId)?.apply()
        }
    }
}
