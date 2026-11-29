package com.gowayki.nesh

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.gowayki.nesh.app.common.ui.shared.ToastHost
import com.gowayki.nesh.core.session.AuthTokenState
import com.gowayki.nesh.core.session.UserSession
import com.gowayki.nesh.app.features.map.presentation.SelectedRouteHolder
import com.gowayki.nesh.app.router.AppRootHost
import com.gowayki.nesh.core.theme.NeshTheme
import com.gowayki.nesh.core.theme.ThemeManager
import com.gowayki.nesh.core.theme.core.AppColors

@Composable
@Preview
fun App() {
    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(Unit) {
        SelectedRouteHolder.restore()
        // Arranque en frío (p. ej. app matada desde multitarea): si no hay
        // usuario en memoria pero quedaba un token guardado, es un token
        // huérfano. Se limpia para que el login no lo mande en la petición
        // (el backend lo rechazaba con "PIN incorrecto") y para que el socket
        // no intente reconectarse con un JWT viejo.
        if (UserSession.currentUser == null) {
            AuthTokenState.clear()
            com.gowayki.nesh.data.repository.DisplayNameState.value.value = null
            com.gowayki.nesh.data.repository.ProfilePhotoState.path.value = null
        }
    }
    LaunchedEffect(systemDark) {
        ThemeManager.systemDark.value = systemDark
        ThemeManager.sync()
    }
    NeshTheme {
        Box(Modifier.fillMaxSize().background(AppColors.appBackground)) {
            AppRootHost()
            ToastHost(Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
        }
    }
}
