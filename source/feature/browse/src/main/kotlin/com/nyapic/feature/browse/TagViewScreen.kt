package com.nyapic.feature.browse

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.TagInfo
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.MediaGrid
import com.nyapic.core.ui.NyaMenuDivider
import com.nyapic.core.ui.NyaPopupMenu
import com.nyapic.core.ui.ScreenTopBar
import com.nyapic.core.ui.TagDot
import com.nyapic.core.ui.TopBarIcon
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.ViewerQuery
import com.nyapic.core.ui.ViewerSource
import kotlinx.coroutines.launch

@Composable
fun TagViewScreen(
    scopeId: Long?,
    tagIds: List<Long>,
    matchAll: Boolean,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onOpenViewer: (Long, ViewerQuery) -> Unit,
    dataVersion: Int = 0,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()

    var sort by remember { mutableStateOf(settings.sort) }
    var tags by remember { mutableStateOf<List<TagInfo>>(emptyList()) }
    var showMore by remember { mutableStateOf(false) }

    LaunchedEffect(root, dataVersion) {
        tags = runCatching { repository.tags(root) }.getOrDefault(emptyList())
    }

    val key = "$root|${scopeId ?: "root"}|${tagIds.joinToString(",")}|$matchAll|$sort|$dataVersion"
    val pager = rememberMediaPager(key) { offset, limit ->
        repository.taggedMedia(root, scopeId, tagIds, matchAll, sort, offset, limit)
    }

    LaunchedEffect(pager) { pager.refresh() }

    val activeTags = tags.filter { it.id in tagIds }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenTopBar(
            showBack = true,
            onBack = onBack,
            fillLeft = true,
            left = {
                TopBarIcon(Icons.Filled.Close, "清除筛选", onClick = onBack)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (matchAll) "全部标签" else "任一标签",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    activeTags.forEach { tag ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TagDot(listOf(tag.color), 8.dp)
                            Spacer(Modifier.size(3.dp))
                            Text(
                                text = tag.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                    if (activeTags.isEmpty()) {
                        Text(
                            text = "无匹配标签",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            right = {
                TopBarIcon(Icons.Filled.Search, "搜索", onClick = onSearch)
                Box {
                    TopBarIcon(Icons.Filled.MoreVert, "更多") { showMore = true }
                    NyaPopupMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                        SortField.entries.forEach { field ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        sortLabel(field) + if (field == sort.field) {
                                            if (sort.ascending) " ↑" else " ↓"
                                        } else {
                                            ""
                                        }
                                    )
                                },
                                onClick = {
                                    sort = if (sort.field == field) {
                                        SortSpec(field, !sort.ascending)
                                    } else {
                                        SortSpec(field, true)
                                    }
                                    showMore = false
                                },
                            )
                        }
                        NyaMenuDivider()
                        DropdownMenuItem(
                            text = { Text("清除筛选") },
                            onClick = {
                                showMore = false
                                onBack()
                            },
                        )
                    }
                }
            },
        )

        when {
            pager.items.isEmpty() && pager.loaded -> EmptyState(
                Icons.Outlined.LocalOffer,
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
                        // 与标签视图网格一致：同一份标签/匹配模式 + 本地排序（含页内切换的排序）
                        val query = ViewerQuery(
                            source = ViewerSource.Filter(scopeId, tagIds, matchAll),
                            sort = sort,
                        )
                        onOpenViewer(item.nodeId, query)
                    }
                },
                onNearEnd = { scope.launch { pager.loadMore() } },
            )
        }
    }
}

private fun sortLabel(field: SortField): String = when (field) {
    SortField.Name -> "名称"
    SortField.Time -> "时间"
    SortField.Size -> "大小"
    SortField.Type -> "类型"
}
