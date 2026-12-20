package com.nyapic.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.nyapic.core.ui.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    scopeId: Long?,
    onBack: () -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    val sort = settings.sort

    LaunchedEffect(query) {
        if (query.isBlank()) {
            submitted = ""
            return@LaunchedEffect
        }
        delay(250)
        submitted = query.trim()
    }

    val pager = rememberMediaPager("$root|${scopeId ?: "root"}|$submitted|$sort") { offset, limit ->
        repository.search(root, scopeId, submitted, sort, offset, limit)
    }

    LaunchedEffect(pager) {
        if (submitted.isNotBlank()) pager.refresh()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTopBar(
            showBack = true,
            onBack = onBack,
            fillLeft = true,
            left = {
                SearchField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                )
            },
            right = {
                if (query.isNotEmpty()) {
                    TopBarIcon(Icons.Filled.Close, "清除") {
                        query = ""
                        submitted = ""
                    }
                }
            },
        )

        when {
            submitted.isBlank() -> EmptyState(
                Icons.Outlined.Search,
                "搜索当前路径下的文件名与标签",
                modifier = Modifier.weight(1f),
            )

            pager.items.isEmpty() && pager.loaded -> EmptyState(
                Icons.Outlined.Search,
                "没有匹配的媒体",
                modifier = Modifier.weight(1f),
            )

            else -> MediaGrid(
                items = pager.items,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 3.dp,
                    end = 3.dp,
                    top = 8.dp,
                    bottom = 8.dp,
                ),
                onClick = { item ->
                    if (item.missing && item.isRef) {
                        scope.launch { snackbar?.showSnackbar("此引用未就绪") }
                    } else {
                        // 与搜索结果网格一致：同一份 query + 排序
                        val query = ViewerQuery(ViewerSource.Search(scopeId, submitted), settings.sort)
                        onOpenViewer(item.nodeId, query)
                    }
                },
                onNearEnd = { scope.launch { pager.loadMore() } },
            )
        }
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            "搜索文件名或标签",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
            }
        },
    )
}
