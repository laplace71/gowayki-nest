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
        // La sesión NO se limpia al arrancar: AuthTokenState restaura el JWT
        // guardado (validando su vencimiento) y WaykiNav entra directo a Inicio.
        // Solo se borra con logout, 401 o token vencido.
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
