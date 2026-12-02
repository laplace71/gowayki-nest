package com.gowayki.nesh.core.session

import platform.Foundation.NSUserDefaults

actual object ChatPreferencesStore {
    private fun key(scope: String) = "wayki_default_route_group|$scope"

    actual fun defaultRouteGroupId(scope: String): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(key(scope))

    actual fun setDefaultRouteGroupId(conversationId: String, scope: String) {
        NSUserDefaults.standardUserDefaults.setObject(conversationId, key(scope))
    }
}
