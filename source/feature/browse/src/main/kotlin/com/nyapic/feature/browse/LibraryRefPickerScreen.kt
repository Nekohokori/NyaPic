package com.nyapic.feature.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyapic.core.model.BrowseItem
import com.nyapic.core.model.SortField
import com.nyapic.core.model.SortSpec
import com.nyapic.core.model.ThemeMode
import com.nyapic.core.ui.BrowseGrid
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.chromeSurface

/**
 * 库内引用选择器（二级页面）。
 *
 * 只能选择媒体库内的条目：文件夹可进入，媒体文件点按即选中；
 * 引用条目本身不可选（不允许引用引用）。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LibraryRefPickerScreen(
    root: String,
    onBack: () -> Unit,
    onPicked: (nodeId: Long, name: String) -> Unit,
) {
    val repository = LocalRepository.current
    val settings = LocalSettings.current
    val light = !LocalDarkTheme.current
    var crumbs by remember {
        mutableStateOf(listOf<Pair<Long?, String>>(null to "媒体库"))
    }
    var items by remember { mutableStateOf<List<BrowseItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val currentId = crumbs.last().first
    val sort = remember { SortSpec(SortField.Name, true) }

    LaunchedEffect(currentId, root, sort) {
        loading = true
        items = runCatching { repository.children(root, currentId, sort) }
            .getOrDefault(emptyList())
            // 只能选库内条目，且条目本身不能是引用或未就绪
            .filter { !it.isRef && !it.missing }
        loading = false
    }

    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        Surface(modifier = Modifier.fillMaxSize(), color = chromeSurface()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onBack) { Text("取消") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "库内引用",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(64.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    crumbs.forEachIndexed { index, crumb ->
                        if (index > 0) {
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = crumb.second,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            modifier = Modifier
                                .clickable { crumbs = crumbs.take(index + 1) }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                        )
                    }
                }
                when {
                    loading -> Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    items.isEmpty() -> EmptyState(
                        Icons.Outlined.Folder,
                        "此文件夹为空",
                        modifier = Modifier.weight(1f),
                    )
                    else -> BrowseGrid(
                        items = items,
                        modifier = Modifier.weight(1f),
                        showNames = settings.showMediaNames,
                        contentPadding = PaddingValues(12.dp),
                        onClick = { item ->
                            if (item.kind.isFolder) {
                                crumbs = crumbs + (item.nodeId to item.name)
                            } else {
                                onPicked(item.nodeId, item.name)
                            }
                        },
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = {
                            // 选择当前文件夹本身
                            val id = currentId
                            if (id != null) {
                                onPicked(id, crumbs.last().second)
                            }
                        },
                        enabled = currentId != null,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (light) Color(0xFF1B1B1B) else Color.White,
                            contentColor = if (light) Color.White else Color(0xFF1B1B1B),
                        ),
                    ) {
                        Text(
                            text = "选择当前文件夹",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                    }
                }
            }
        }
    }
}
