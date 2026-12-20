package com.nyapic.feature.albums

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.PickerCapsuleButton
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.launch

/** 相册更换封面：单张选择照片，底部蓝色胶囊确认。 */
@Composable
fun AlbumCoverPickerScreen(
    albumId: Long,
    dataVersion: Int = 0,
    onBack: () -> Unit,
    onPicked: () -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val edgeGap = with(LocalDensity.current) { 2.toDp() }

    val pager = rememberMediaPager("$root|album-cover:$albumId|${settings.sort}") { offset, limit ->
        repository.albumMedia(root, albumId, settings.sort, offset, limit)
    }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }

    BackHandler { onBack() }
    LaunchedEffect(pager, dataVersion) {
        pager.refresh(dataVersion)
    }

    val bottomBarSpace = 74.dp
    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        when {
            !pager.loaded && pager.items.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            pager.items.isEmpty() && pager.loaded -> EmptyState(
                Icons.Outlined.PhotoLibrary,
                "相册中没有可选照片",
                modifier = Modifier.fillMaxSize(),
            )
            else -> MediaGrid(
                items = pager.items,
                modifier = Modifier.fillMaxSize(),
                selectedIds = selectedId?.let { setOf(it) } ?: emptySet(),
                editing = true,
                contentPadding = PaddingValues(
                    start = edgeGap,
                    end = edgeGap,
                    top = topInset + 54.dp + edgeGap,
                    bottom = navBarInset + bottomBarSpace + edgeGap,
                ),
                onClick = { item ->
                    selectedId = if (selectedId == item.nodeId) null else item.nodeId
                },
                onNearEnd = { scope.launch { pager.loadMore() } },
            )
        }

        ScreenTopBar(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            showBack = true,
            onBack = onBack,
            title = "选择项目",
            containerColor = chromeSurface(),
        )

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            color = chromeSurface(),
        ) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                PickerCapsuleButton(
                    text = "选择",
                    enabled = selectedId != null && !saving,
                    onClick = {
                        val id = selectedId ?: return@PickerCapsuleButton
                        saving = true
                        scope.launch {
                            runCatching { repository.setAlbumCover(root, albumId, id) }
                                .onSuccess { onPicked() }
                                .onFailure {
                                    saving = false
                                    snackbar?.showSnackbar(it.message ?: "设置封面失败")
                                }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
                        .height(50.dp),
                )
            }
        }
    }
}
