package com.gowayki.nesh.app.di

import com.gowayki.nesh.app.features.sign_in.presentation.stateflow.AuthViewModel
import com.gowayki.nesh.app.features.sign_in.presentation.stateflow.LoginViewModel
import com.gowayki.nesh.data.repository.KtorAuthRepository
import com.gowayki.nesh.domain.repository.AuthRepository

object AuthDi {
    fun install() {
        AppDi.registerLazy<AuthRepository> { KtorAuthRepository() }
        AppDi.registerLazy { AuthViewModel(AppDi.get<AuthRepository>()) }
        AppDi.registerLazy { LoginViewModel(AppDi.get<AuthRepository>()) }
    }
}
