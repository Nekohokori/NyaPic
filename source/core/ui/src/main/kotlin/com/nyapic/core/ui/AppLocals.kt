package com.nyapic.core.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.staticCompositionLocalOf
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.model.AppSettings

val LocalRepository = staticCompositionLocalOf<NyaPicRepository> {
    error("NyaPicRepository is not provided")
}

val LocalLibraryRoot = staticCompositionLocalOf { "" }

val LocalSettings = staticCompositionLocalOf { AppSettings() }

val LocalSnackbar = staticCompositionLocalOf<SnackbarHostState?> { null }
