package com.gowayki.nesh.core.session

import platform.Foundation.NSUserDefaults

actual object ChatPreferencesStore {
    private const val KEY = "wayki_default_route_group"
    actual fun defaultRouteGroupId(): String? = NSUserDefaults.standardUserDefaults.stringForKey(KEY)
    actual fun setDefaultRouteGroupId(conversationId: String) {
        NSUserDefaults.standardUserDefaults.setObject(conversationId, KEY)
    }
}
