package com.nyapic.feature.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import com.nyapic.core.ui.PickerCapsuleButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.ui.unit.sp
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
import com.nyapic.core.ui.BrowseGrid
import com.nyapic.core.ui.EmptyState
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.ReferenceRunner
import com.nyapic.core.ui.TransferProgressSheet
import com.nyapic.core.ui.theme.chromeSurface
import kotlinx.coroutines.delay

/**
 * “复制引用”的目标文件夹选择器。
 * 布局与普通复制的文件夹选择器一致（面包屑 + 文件夹网格 + 底部确认）。
 *
 * 为每个待处理条目在所选文件夹内创建一个引用：
 * - 普通文件/文件夹：新建指向该条目的库内引用；
 * - 引用根：复制引用本身（指向同一目标）。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RefCopyPickerScreen(
    entries: List<Pair<Long, Boolean>>,
    onBack: () -> Unit,
    onFinished: (done: Int, failed: Int) -> Unit,
) {
    val repository = LocalRepository.current
    val root = LocalLibraryRoot.current
    val settings = LocalSettings.current
    val snackbar = LocalSnackbar.current

    var crumbs by remember {
        mutableStateOf(listOf<Pair<Long?, String>>(null to "媒体库"))
    }
    var folders by remember { mutableStateOf<List<BrowseItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var started by remember { mutableStateOf(false) }
    val currentId = crumbs.last().first
    val sort = remember { SortSpec(SortField.Name, true) }

    LaunchedEffect(currentId, root, sort) {
        loading = true
        folders = runCatching { repository.children(root, currentId, sort) }
            .getOrDefault(emptyList())
            .filter { it.kind.isFolder && !it.missing }
        loading = false
    }

    // 引用创建完成后结算：成功则退出，全失败或取消则留在当前页提示
    LaunchedEffect(ReferenceRunner.finished) {
        if (!started || !ReferenceRunner.finished) return@LaunchedEffect
        delay(250)
        val done = ReferenceRunner.done
        val failed = ReferenceRunner.failed
        val cancelled = ReferenceRunner.cancelled
        ReferenceRunner.consumeFinished()
        started = false
        when {
            done > 0 -> onFinished(done, failed)
            cancelled -> snackbar?.showSnackbar("已取消")
            else -> snackbar?.showSnackbar("复制引用失败")
        }
    }

    // 选择器内的所有操作都不显示水波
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
                        text = "复制引用到",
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
                    folders.isEmpty() -> EmptyState(
                        Icons.Outlined.Folder,
                        "没有子文件夹，可直接选择当前目录",
                        modifier = Modifier.weight(1f),
                    )
                    else -> BrowseGrid(
                        items = folders,
                        modifier = Modifier.weight(1f),
                        showNames = settings.showMediaNames,
                        contentPadding = PaddingValues(12.dp),
                        onClick = { crumbs = crumbs + (it.nodeId to it.name) },
                    )
                }
                PickerCapsuleButton(
                    text = if (ReferenceRunner.running) "复制中…" else "复制",
                    enabled = !ReferenceRunner.running,
                    onClick = {
                        started = true
                        ReferenceRunner.start(repository, root, currentId, entries)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                        .height(50.dp),
                )
            }
        }
    }

    if (ReferenceRunner.running) {
        TransferProgressSheet(
            done = ReferenceRunner.done,
            total = ReferenceRunner.total,
            onCancel = { ReferenceRunner.requestCancel() },
            log = ReferenceRunner.log,
        )
    }
}
