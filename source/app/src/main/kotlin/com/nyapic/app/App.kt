package com.nyapic.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import com.nyapic.core.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nyapic.core.data.DriverPlugins
import com.nyapic.core.data.MEDIA_EXTENSIONS
import com.nyapic.core.data.NyaPicRepository
import com.nyapic.core.data.NyaPicStore
import com.nyapic.core.data.StoragePaths
import com.nyapic.core.data.ThumbnailService
import com.nyapic.core.data.VideoThumbnailService
import com.nyapic.core.data.WebDavClient
import com.nyapic.core.data.WebDavIndexEntry
import com.nyapic.core.data.WebDavUrls
import com.nyapic.core.model.AppSettings
import com.nyapic.core.model.InternetMedia
import com.nyapic.core.model.LibraryEntry
import com.nyapic.core.ui.AddLibraryAction
import com.nyapic.core.ui.AlbumDetailState
import com.nyapic.core.ui.AlbumTargetPickerScreen
import com.nyapic.core.ui.AlbumTargetAction
import com.nyapic.core.ui.AlbumSourcePickerScreen
import com.nyapic.core.ui.BottomBarHeight
import com.nyapic.core.ui.BrowseTabState
import com.nyapic.core.ui.CreateLibraryScreen
import com.nyapic.core.ui.DeleteConfirmDialog
import com.nyapic.core.ui.EditBarState
import com.nyapic.core.ui.EditBottomBar
import com.nyapic.core.ui.GlobalTabState
import com.nyapic.core.ui.InternetViewerScreen
import com.nyapic.core.ui.LocalLibraryRoot
import com.nyapic.core.ui.LocalRepository
import com.nyapic.core.ui.LocalSettings
import com.nyapic.core.ui.LocalSnackbar
import com.nyapic.core.ui.LocalTopBarScrimActive
import com.nyapic.core.ui.LocalViewerImmersive
import com.nyapic.core.ui.MediaGroupBy
import com.nyapic.core.ui.NetworkTabScreen
import com.nyapic.core.ui.NetworkTabState
import com.nyapic.core.ui.NyaPageTransition
import com.nyapic.core.ui.OpenLibraryScreen
import com.nyapic.core.ui.PageSurface
import com.nyapic.core.ui.PageTransitionMillis
import com.nyapic.core.ui.PluginManagerScreen
import com.nyapic.core.ui.RefPick
import com.nyapic.core.ui.TransferOutcome
import com.nyapic.core.ui.ViewerSource
import com.nyapic.core.ui.WebDavCreateScreen
import com.nyapic.core.ui.rememberMediaPager
import com.nyapic.core.ui.theme.LocalDarkTheme
import com.nyapic.core.ui.theme.NyaPicBackground
import com.nyapic.core.ui.theme.NyaPicTheme
import com.nyapic.core.ui.theme.chromeSurface
import java.io.File
import java.security.MessageDigest
import com.nyapic.feature.albums.AlbumCoverPickerScreen
import com.nyapic.feature.albums.AlbumDetailScreen
import com.nyapic.feature.albums.AlbumPickerScreen
import com.nyapic.feature.albums.AlbumSourcesScreen
import com.nyapic.feature.albums.AlbumsListScreen
import com.nyapic.feature.albums.GlobalTabScreen
import com.nyapic.feature.albums.SystemAlbumDetailScreen
import com.nyapic.feature.albums.SystemAlbumsScreen
import com.nyapic.feature.albums.TrashScreen
import com.nyapic.feature.browse.BrowseTabScreen
import com.nyapic.feature.browse.FolderPickerScreen
import com.nyapic.feature.browse.LibraryRefPickerScreen
import com.nyapic.feature.browse.RefCopyPickerScreen
import com.nyapic.feature.browse.SearchScreen
import com.nyapic.feature.browse.TagViewScreen
import com.nyapic.feature.settings.SettingsScreen
import com.nyapic.feature.tags.TagManagerScreen
import com.nyapic.feature.viewer.InternetVideoScreen
import com.nyapic.feature.viewer.ViewerScreen
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private data class TabItem(
    val route: String,
    val label: String,
    @DrawableRes val iconRes: Int,
    /** 单个图标的视觉大小系数，用于微调不同图形自身的留白差异。 */
    val iconScale: Float = 1f,
)

/**
 * 打开媒体显示页所需的参数。显示页是导航宿主之上的覆盖层，不占导航路由。
 * [query] 完整描述发起它的网格当时展示的内容（范围 / 筛选 / 排序 / 分组），
 * 显示页据此重建同一份列表，保证 filmstrip 与网格顺序一致。
 */
private data class ViewerRequest(
    val nodeId: Long,
    val query: com.nyapic.core.ui.ViewerQuery,
)

/** 查看页内打开的二级选择器：复制/剪切到文件夹、添加到相册。 */
private sealed interface ViewerPickerRequest {
    data class Transfer(val cut: Boolean, val nodeId: Long) : ViewerPickerRequest
    data class AddToAlbum(val nodeIds: List<Long>) : ViewerPickerRequest
}

private val tabs = listOf(
    TabItem("global", "全局", R.drawable.ic_tab_global, iconScale = 0.9f),
    TabItem("albums", "相册", R.drawable.ic_tab_albums),
    TabItem("browse", "浏览", R.drawable.ic_tab_browse, iconScale = 1.1f),
    TabItem("network", "网络", R.drawable.ic_tab_network),
)

/** 媒体显示页的进入/退出时长（约为普通二级页面动画的 0.8 倍）。 */
private const val VIEWER_TRANSITION_MILLIS = 320

/** 媒体显示页淡入时长。 */
private const val VIEWER_ENTER_MILLIS = 176

/** 底部导航栏选中图标的强调色。 */
private val SelectedTabColor = Color(0xFF1E88E5)

private fun tabIndex(route: String?): Int? {
    val base = route?.substringBefore("?")
    return tabs.indexOfFirst { it.route == base }.takeIf { it >= 0 }
}

@Composable
private fun RowScope.TabBarItem(tab: TabItem, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) SelectedTabColor else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(22.5.dp * tab.iconScale),
        )
        // 图标与名称间距为 2 物理像素
        Spacer(Modifier.height(with(LocalDensity.current) { 2.toDp() }))
        Text(
            text = tab.label,
            fontSize = 11.3.sp,
            color = tint,
        )
    }
}

/**
 * 一级页面容器：4 个 Tab 的内容在内部切换（只有内容左右平移，底部导航栏固定不动）；
 * 进入二级页面时，整个容器（含导航栏）被压暗并随页面一起平移。
 */
@Composable
private fun TabsPage(
    currentTab: String,
    barOffset: Dp,
    editing: Boolean,
    dimmed: Boolean,
    editBar: EditBarState,
    onSelectTab: (String) -> Unit,
    content: @Composable (String) -> Unit,
) {
    val scrim by animateFloatAsState(
        targetValue = if (dimmed) 1f else 0f,
        animationSpec = tween(PageTransitionMillis),
        label = "tabPageScrim",
    )
    val tabStateHolder = rememberSaveableStateHolder()
    Box(modifier = Modifier.fillMaxSize().background(chromeSurface())) {
        AnimatedContent(
            targetState = currentTab,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val from = tabIndex(initialState) ?: 0
                val to = tabIndex(targetState) ?: 0
                (slideInHorizontally(tween(260)) { width -> if (to > from) width else -width }
                    togetherWith
                    slideOutHorizontally(tween(260)) { width -> if (to > from) -width else width })
            },
            label = "tabContent",
        ) { tab ->
            tabStateHolder.SaveableStateProvider(tab) { content(tab) }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset(y = barOffset),
        ) {
            BottomBarSwitch(
                editing = editing,
                editBar = editBar,
                currentTab = currentTab,
                onSelectTab = onSelectTab,
            )
        }

        // 深色遮罩覆盖内容与导航栏，与页面同层级一起参与切换动画
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NyaPageTransition.dimColor(scrim)),
        )
    }
}

/** 导航栏 / 编辑栏之间的切换动画。 */
@Composable
private fun BottomBarSwitch(
    editing: Boolean,
    editBar: EditBarState,
    currentTab: String,
    onSelectTab: (String) -> Unit,
) {
    AnimatedContent(
        targetState = editing,
        modifier = Modifier.fillMaxWidth(),
        transitionSpec = {
            (fadeIn(tween(200)) + slideInVertically(tween(260)) { height -> height }) togetherWith
                (fadeOut(tween(160)) + slideOutVertically(tween(220)) { height -> height })
        },
        label = "bottomBarKind",
    ) { isEditing ->
        if (isEditing) {
            Box(modifier = Modifier.fillMaxWidth()) { EditBottomBar(editBar) }
        } else {
            NavBottomBar(currentTab = currentTab, onSelectTab = onSelectTab)
        }
    }
}

@Composable
private fun NavBottomBar(currentTab: String, onSelectTab: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(chromeSurface())
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(BottomBarHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabs.forEach { item ->
                TabBarItem(
                    tab = item,
                    selected = item.route == currentTab,
                    onClick = { onSelectTab(item.route) },
                )
            }
        }
    }
}

/** 页面层级：一级 Tab 为 0，二级页面逐层加深，用于判断返回时哪一层需要压暗。 */
private fun routeDepth(route: String?): Int = when {
    route == null -> 0
    route == "tabs" -> 0
    tabIndex(route) != null -> 0
    route == "album/{albumId}/sources/add" -> 3
    route == "album/{albumId}/sources" -> 2
    route == "album/{albumId}/cover" -> 2
    route == "album/{albumId}/transfer" -> 2
    route == "album/{albumId}/ref-copy" -> 2
    route == "system-albums/{nodeId}" -> 2
    route == "system-albums/{nodeId}/transfer" -> 3
    route == "system-albums/{nodeId}/ref-copy" -> 3
    route == "library/create/webdav" -> 2
    route == "internet/viewer/copy" -> 2
    route == "internet/viewer/add-album" -> 2
    else -> 1
}

@Composable
fun NyaPicApp() {
    val context = LocalContext.current
    // 复用 Application 单例，保证与 ContentObserver 共享同一份数据流
    val app = context.applicationContext as NyaPicApplication
    val repository = app.repository
    val store = app.store
    val scope = rememberCoroutineScope()

    val libraryRoots by store.libraryRoots.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedRoot by store.selectedRoot.collectAsStateWithLifecycle(initialValue = null)
    val settings by store.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val expandedFolders by store.expandedFolders.collectAsStateWithLifecycle(initialValue = emptySet())

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()

    var entries by remember { mutableStateOf<List<LibraryEntry>>(emptyList()) }
    var entriesVersion by remember { mutableStateOf(0) }
    var dataVersion by remember { mutableStateOf(0) }

    var hasAllFiles by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var scannedRoots by remember { mutableStateOf<Set<String>>(emptySet()) }
    // DataStore 首次读取完成前，libraryRoots / selectedRoot 都是 initialValue（空列表 / null），
    // 不能据此判定为“没有媒体库”而误弹创建向导。storeReady 置位后才决定是否展示首启向导。
    var storeReady by remember { mutableStateOf(false) }

    // 创建媒体库流程：选定路径后弹名称输入框，确认后再真正创建
    var pendingCreatePath by remember { mutableStateOf<String?>(null) }
    var createLibraryName by remember { mutableStateOf("") }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    fun onLibraryPathChosen(path: String) {
        pendingCreatePath = path
        createLibraryName = ""
    }

    fun createLibraryWithName() {
        val path = pendingCreatePath ?: return
        val name = createLibraryName.trim()
        pendingCreatePath = null
        createLibraryName = ""
        scope.launch {
            try {
                val info = repository.createLibrary(path)
                // WebDAV 缓存目录名是 URL 哈希；未填写名称或改名后都要写入可读名称并回写 lib.xml
                val finalName = if (name.isNotBlank() && name != info.displayName) {
                    runCatching { repository.renameLibrary(path, name) }
                        .getOrNull()?.displayName ?: name
                } else {
                    runCatching { repository.libraryInfo(path) }
                        .getOrNull()?.displayName ?: info.displayName
                }
                store.addLibrary(path)
                entriesVersion += 1
                // 创建完成后回到一级 Tab 页
                navController.popBackStack("tabs", false)
                notify("已创建媒体库「$finalName」")
            } catch (failure: Exception) {
                notify(failure.message ?: "创建媒体库失败")
            }
        }
    }

    /** WebDAV 库的索引与连接配置都放在按地址哈希区分的私有目录里。 */
    fun webDavCacheDir(url: String): File {
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "webdav/$hash").apply { mkdirs() }
    }

    fun writeWebDavConfig(dir: File, url: String, username: String, password: String) {
        val config = buildString {
            append("{\"url\":\"")
            append(url.replace("\\", "\\\\").replace("\"", "\\\""))
            append("\",\"username\":\"")
            append(username.replace("\\", "\\\\").replace("\"", "\\\""))
            append("\",\"password\":\"")
            append(password.replace("\\", "\\\\").replace("\"", "\\\""))
            append("\"}")
        }
        File(dir, "webdav.json").writeText(config)
    }

    /** 打开一个已有媒体库：目录必须同时包含 lib.db 与 lib.xml，不创建、不改名。 */
    fun openLibraryAt(path: String) {
        scope.launch {
            val hasFiles = File(path, "lib.db").isFile && File(path, "lib.xml").isFile
            val info = if (hasFiles) {
                runCatching { repository.libraryInfo(path) }.getOrNull()
            } else {
                null
            }
            if (info == null) {
                notify("此处不是媒体库")
                return@launch
            }
            store.addLibrary(path)
            entriesVersion += 1
            navController.popBackStack("tabs", false)
            notify("已打开媒体库「${info.displayName}」")
        }
    }

    suspend fun onWebDavConnected(url: String, username: String, password: String) {
        // WebDAV 库的索引文件保存在应用私有目录，连接信息写入同目录的 webdav.json
        val dir = webDavCacheDir(url)
        writeWebDavConfig(dir, url, username, password)

        // WebDAV 文件不持久化到本地：仅把远端目录结构写入索引，浏览/查看时按需流式加载。
        val base = url.trim().trimEnd('/')
        val entries = WebDavClient.listFiles(base, username, password)
        val indexEntries = entries.mapNotNull { entry ->
            // 去掉末尾的 '/'，避免目录的 relativePath 为 "Photos/" 而文件父目录为 "Photos" 导致查不到
            val normalized = WebDavUrls.relativeDavPath(entry.href, base)
                ?.trimEnd('/')
                ?: return@mapNotNull null
            if (normalized.isBlank()) return@mapNotNull null
            // 隐藏目录（含回收站 `.bin`）不参与索引
            if (normalized.split('/').any { it.startsWith(".") }) return@mapNotNull null
            // 仅索引媒体文件和文件夹，避免无关文件混入图库
            if (!entry.isDir) {
                val ext = normalized.substringAfterLast('.', "").lowercase()
                if (ext !in MEDIA_EXTENSIONS) return@mapNotNull null
            }
            // href 可能是完整 URL、服务器绝对路径(以 / 开头)或相对路径，分别拼接。
            // real_path 只存相对路径（不含主机/凭证），大幅减小 lib.db 体积；
            // 加载时由 WebDavUrls.withAuth 从 webdav.json 读取 base URL + 凭证后拼接。
            val realRel = normalized
            val name = normalized.substringAfterLast('/')
            WebDavIndexEntry(
                relativePath = normalized,
                name = name,
                realPath = realRel,
                isDir = entry.isDir,
                size = entry.size,
                mtime = entry.mtime,
            )
        }
        // 先创建库（生成 lib.db / lib.xml），再写入远端索引
        repository.createLibrary(dir.absolutePath)
        repository.indexWebDav(dir.absolutePath, indexEntries)

        // 把数据库文件上传到 WebDAV 服务器，确保远端也有 lib.db / lib.xml
        runCatching {
            val dbFile = File(dir, "lib.db")
            val xmlFile = File(dir, "lib.xml")
            val baseTrim = base.trimEnd('/')
            if (dbFile.exists()) WebDavClient.uploadFile("$baseTrim/lib.db", username, password, dbFile)
            if (xmlFile.exists()) WebDavClient.uploadFile("$baseTrim/lib.xml", username, password, xmlFile)
        }

        onLibraryPathChosen(dir.absolutePath)
        // 退回创建媒体库页，名称输入框将叠加显示
        navController.popBackStack("library/create", false)
    }

    /**
     * 连接已有 WebDAV 媒体库：下载服务器上的 lib.db / lib.xml 到私有缓存目录后直接添加，
     * 不创建、不改名，也不上传（避免覆盖服务器上的库）。
     */
    suspend fun onWebDavOpened(url: String, username: String, password: String) {
        val dir = webDavCacheDir(url)
        writeWebDavConfig(dir, url, username, password)
        val base = url.trim().trimEnd('/')
        val dbTmp = File(dir, "lib.db.download")
        val xmlTmp = File(dir, "lib.xml.download")
        try {
            WebDavClient.downloadFile("$base/lib.db", username, password, dbTmp)
            WebDavClient.downloadFile("$base/lib.xml", username, password, xmlTmp)
            // 覆盖前清掉旧库的 WAL/SHM，避免读到与主库不匹配的日志
            File(dir, "lib.db-wal").delete()
            File(dir, "lib.db-shm").delete()
            dbTmp.copyTo(File(dir, "lib.db"), overwrite = true)
            xmlTmp.copyTo(File(dir, "lib.xml"), overwrite = true)
        } finally {
            dbTmp.delete()
            xmlTmp.delete()
        }
        val info = repository.libraryInfo(dir.absolutePath)
        store.addLibrary(dir.absolutePath)
        entriesVersion += 1
        navController.popBackStack("tabs", false)
        notify("已连接媒体库「${info.displayName}」")
    }

    fun removeLibrary(path: String) {
        scope.launch {
            try {
                repository.removeLibrary(path)
                notify("已移除媒体库，媒体文件已保留")
            } catch (failure: Exception) {
                notify(failure.message ?: "移除媒体库失败")
            } finally {
                store.removeLibrary(path)
                entriesVersion += 1
            }
        }
    }

    val libraryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val path = StoragePaths.treeUriToPath(context, uri)
            if (path.isNullOrBlank()) {
                notify("无法访问所选文件夹，请选择内部存储中的文件夹")
            } else {
                onLibraryPathChosen(path)
            }
        }
    }

    val openLibraryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val path = StoragePaths.treeUriToPath(context, uri)
            if (path.isNullOrBlank()) {
                notify("无法访问所选文件夹，请选择内部存储中的文件夹")
            } else {
                openLibraryAt(path)
            }
        }
    }

    val allFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        hasAllFiles = Environment.isExternalStorageManager()
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasAllFiles = Environment.isExternalStorageManager()
    }

    LaunchedEffect(Unit) {
        if (!Environment.isExternalStorageManager()) {
            mediaPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                )
            )
        }
    }

    LaunchedEffect(libraryRoots, entriesVersion) {
        entries = libraryRoots.mapNotNull { path ->
            runCatching { repository.libraryInfo(path) }.getOrNull()?.let { info ->
                LibraryEntry(path, info.displayName)
            }
        }
    }

    LaunchedEffect(Unit) {
        // 等待 DataStore 首个真实值，确认“已有 / 没有媒体库”后再进入路由决策，
        // 避免用 initialValue 误判为无库而在每次启动时弹出创建向导。
        store.libraryRoots.first()
        storeReady = true
    }

    // 已有媒体库但选中项丢失或失效时，自动选中第一个，避免误弹创建向导
    LaunchedEffect(storeReady, libraryRoots, selectedRoot) {
        if (storeReady && libraryRoots.isNotEmpty() && selectedRoot !in libraryRoots) {
            store.selectLibrary(libraryRoots.first())
        }
    }

    LaunchedEffect(selectedRoot) {
        val root = selectedRoot ?: return@LaunchedEffect
        ThumbnailService.setLibrary(root)
        VideoThumbnailService.setLibrary(root)
        // 启动时顺带清理回收站中超过 30 天的条目
        runCatching { repository.trashList(root) }
        if (root in scannedRoots) return@LaunchedEffect
        // WebDAV 库的节点由远端索引写入，本地目录无媒体文件，
        // 不能执行本地扫描，否则会把已索引的远端节点全部当作“已删除”清除。
        if (WebDavUrls.isWebDavLibrary(root)) {
            scannedRoots = scannedRoots + root
            dataVersion += 1
            return@LaunchedEffect
        }
        // 进入软件后静默扫描，不再阻塞 UI 展示扫描页面
        runCatching { repository.scan(root, false) }
        scannedRoots = scannedRoots + root
        dataVersion += 1
    }

    NyaPicTheme(mode = settings.theme) {
        when {
            !hasAllFiles -> PermissionGate(
                onRequest = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                    runCatching { allFilesLauncher.launch(intent) }.onFailure {
                        allFilesLauncher.launch(
                            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        )
                    }
                },
            )

            // DataStore 尚未读取完成：先显示空白背景，避免向导/主页闪烁
            !storeReady -> NyaPicBackground {
                Box(Modifier.fillMaxSize())
            }

            // 没有任何媒体库时才展示首启创建向导；已有库则直接进入主页
            libraryRoots.isEmpty() -> LibrarySetup(
                onChooseFolder = { libraryPicker.launch(null) },
                onUseRoot = { onLibraryPathChosen(StoragePaths.internalRoot()) },
            )

            else -> {
                val root = selectedRoot.orEmpty()
                val currentEntry = entries.firstOrNull { it.rootPath == root }
                val libraryName = currentEntry?.displayName
                    ?: remember(root) { readLibraryNameSync(root) }
                    ?: root.substringAfterLast('/')

                MainScaffold(
                    navController = navController,
                    repository = repository,
                    store = store,
                    root = root,
                    libraryName = libraryName,
                    entries = entries,
                    settings = settings,
                    snackbarHostState = snackbarHostState,
                    dataVersion = dataVersion,
                    libraryRoots = libraryRoots,
                    onAddLibrary = { action ->
                        when (action) {
                            AddLibraryAction.Create -> navController.navigate("library/create")
                            AddLibraryAction.Open -> navController.navigate("library/open")
                            AddLibraryAction.Connect -> navController.navigate("library/connect")
                        }
                    },
                    onPickLocalFolder = { libraryPicker.launch(null) },
                    onUseInternalStorage = { onLibraryPathChosen(StoragePaths.internalRoot()) },
                    onOpenLocalFolder = { openLibraryPicker.launch(null) },
                    onOpenInternalStorage = { openLibraryAt(StoragePaths.internalRoot()) },
                    onWebDavConnected = { url, user, pass -> onWebDavConnected(url, user, pass) },
                    onWebDavOpened = { url, user, pass -> onWebDavOpened(url, user, pass) },
                    onSwitchLibrary = { path -> scope.launch { store.selectLibrary(path) } },
                    onRemoveLibrary = ::removeLibrary,
                    onLibrariesChanged = { entriesVersion += 1 },
                    onDataChanged = { dataVersion += 1 },
                    onThemeChange = { mode -> scope.launch { store.updateTheme(mode) } },
                    onShowMediaNamesChange = { show ->
                        scope.launch { store.updateShowMediaNames(show) }
                    },
                    onSortChange = { sort -> scope.launch { store.updateSort(sort) } },
                    onGroupByChange = { mode -> scope.launch { store.updateGroupBy(mode.name) } },
                    onThumbnailCacheLimitChange = { mb ->
                        scope.launch { store.updateThumbnailCacheLimitMb(mb) }
                    },
                    expandedFolders = expandedFolders,
                    onToggleExpandedFolder = { key ->
                        scope.launch { store.toggleExpandedFolder(key) }
                    },
                )
            }
        }
    }

    pendingCreatePath?.let {
        LibraryNameDialog(
            value = createLibraryName,
            onValueChange = { createLibraryName = it },
            onConfirm = { createLibraryWithName() },
            onDismiss = { pendingCreatePath = null },
        )
    }
}

/**
 * 同步读取库名（lib.xml），用于首帧直接显示正确名称。
 * 库信息是异步加载的，若等异步结果，首帧会短暂显示内部目录名
 * （WebDAV 库的目录名是 URL 的 SHA-1，看起来像一串乱码）。
 */
private fun readLibraryNameSync(root: String): String? {
    if (root.isBlank()) return null
    val file = java.io.File(root, "lib.xml")
    if (!file.isFile) return null
    val text = runCatching { file.readText() }.getOrNull() ?: return null
    val raw = Regex("<displayName>(.*?)</displayName>", RegexOption.DOT_MATCHES_ALL)
        .find(text)?.groupValues?.get(1)
        ?: Regex("displayName=\"([^\"]*)\"").find(text)?.groupValues?.get(1)
        ?: return null
    return raw.trim()
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&amp;", "&")
        .takeIf { it.isNotBlank() }
}

@Composable
private fun MainScaffold(
    navController: androidx.navigation.NavHostController,
    repository: NyaPicRepository,
    store: NyaPicStore,
    root: String,
    libraryName: String,
    entries: List<LibraryEntry>,
    settings: AppSettings,
    snackbarHostState: SnackbarHostState,
    dataVersion: Int,
    libraryRoots: List<String>,
    onAddLibrary: (AddLibraryAction) -> Unit,
    onPickLocalFolder: () -> Unit,
    onUseInternalStorage: () -> Unit,
    onOpenLocalFolder: () -> Unit,
    onOpenInternalStorage: () -> Unit,
    onWebDavConnected: suspend (url: String, username: String, password: String) -> Unit,
    onWebDavOpened: suspend (url: String, username: String, password: String) -> Unit,
    onSwitchLibrary: (String) -> Unit,
    onRemoveLibrary: (String) -> Unit,
    onLibrariesChanged: () -> Unit,
    onDataChanged: () -> Unit,
    onThemeChange: (com.nyapic.core.model.ThemeMode) -> Unit,
    onShowMediaNamesChange: (Boolean) -> Unit,
    onSortChange: (com.nyapic.core.model.SortSpec) -> Unit,
    onGroupByChange: (MediaGroupBy) -> Unit,
    onThumbnailCacheLimitChange: (Int) -> Unit = {},
    expandedFolders: Set<String>,
    onToggleExpandedFolder: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val baseRoute = backStackEntry?.destination?.route?.substringBefore("?")
    val trashPending by repository.trashPendingConfirm
        .collectAsStateWithLifecycle(initialValue = null)
    var currentTab by rememberSaveable { mutableStateOf("global") }
    var browseEditing by remember { mutableStateOf(false) }
    var globalEditing by remember { mutableStateOf(false) }
    var albumsEditing by remember { mutableStateOf(false) }
    var trashEditing by remember { mutableStateOf(false) }
    val editBar = remember { EditBarState() }

    // 会话状态提升到导航宿主之外，进入查看页再返回时不会丢失目录与滚动位置
    val context = LocalContext.current
    val globalState = remember(root) { GlobalTabState(settings.sort) }
    val browseState = remember(root) { BrowseTabState(libraryName, settings.sort) }
    val networkState = remember(root) {
        val savedDriver = DriverPlugins.get(context).selectedDriverId()
        NetworkTabState(savedDriver ?: "baidu")
    }
    var videoBatchMedia by remember { mutableStateOf<List<InternetMedia>>(emptyList()) }
    var pluginVersion by remember { mutableStateOf(0) }
    // 相册详情页的编辑状态按相册保存，进入相册选择器再返回时不丢失选中的条目
    val albumStates = remember(root) { mutableStateMapOf<Long, AlbumDetailState>() }
    // 系统相册详情与普通相册共用同一套编辑/选择器会话状态
    val systemAlbumStates = remember(root) { mutableStateMapOf<Long, AlbumDetailState>() }
    val globalPager = rememberMediaPager(
        key = "$root|${globalState.sort.value.field}|${globalState.sort.value.ascending}",
    ) { offset, limit ->
        repository.allMedia(root, globalState.sort.value, offset, limit)
    }
    LaunchedEffect(settings.sort) {
        globalState.sort.value = settings.sort
        browseState.sort.value = settings.sort
    }
    LaunchedEffect(root, settings.thumbnailCacheLimitMb) {
        ThumbnailService.maxCacheBytes = settings.thumbnailCacheLimitMb * 1024L * 1024L
        if (root.isNotBlank()) {
            runCatching { repository.trimThumbnailCache(root, ThumbnailService.maxCacheBytes) }
        }
    }
    // 分组依据持久化在设置中：启动、切库或外部修改后同步到全局会话状态
    val persistedGroupBy = remember(settings.groupBy) {
        MediaGroupBy.entries.firstOrNull { it.name == settings.groupBy } ?: MediaGroupBy.None
    }
    LaunchedEffect(persistedGroupBy) {
        globalState.groupBy.value = persistedGroupBy
    }

    LaunchedEffect(baseRoute, currentTab) {
        if (baseRoute != "trash" && trashEditing) trashEditing = false
        // 复制/剪切与复制引用的选择器页面覆盖在 Tab 之上，此时需保留编辑栏（随 Tab 页一起左移）
        val keepsEditing = baseRoute == "browse/transfer" ||
            baseRoute == "global/transfer" ||
            baseRoute == "global/ref-copy"
        if (baseRoute != "tabs" && !keepsEditing) {
            browseEditing = false
            globalEditing = false
            albumsEditing = false
        } else {
            if (currentTab != "browse") browseEditing = false
            if (currentTab != "global") globalEditing = false
            if (currentTab != "albums") albumsEditing = false
        }
    }

    // 全局 Tab、相册 Tab 与浏览 Tab 使用沉浸式黑色渐变顶栏，状态栏图标需要随之反色
    val view = LocalView.current
    val onTabs = baseRoute == "tabs"
    val immersiveTop = if (onTabs) {
        currentTab == "global" || currentTab == "albums" || currentTab == "browse"
    } else {
        baseRoute == "album/{albumId}" || baseRoute == "system-albums/{nodeId}"
    }
    val currentDepth = routeDepth(baseRoute)
    val topBarScrimActive = remember { mutableStateOf(false) }
    val viewerImmersive = remember { mutableStateOf(false) }

    // 媒体显示页是导航宿主之上的覆盖层：一级页面（含底部导航栏）始终保持组合在下方
    val overlayScope = rememberCoroutineScope()
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }
    var viewerClosing by remember { mutableStateOf(false) }
    // 查看页内的二级选择器（复制/剪切到、添加到），打开时查看页同步左移并压暗
    var viewerPicker by remember { mutableStateOf<ViewerPickerRequest?>(null) }
    // 退出动画期间仍需用最后一次请求渲染选择器内容
    var lastViewerPicker by remember { mutableStateOf<ViewerPickerRequest?>(null) }
    val pickerShift by animateFloatAsState(
        targetValue = if (viewerPicker != null) 1f else 0f,
        animationSpec = tween(durationMillis = PageTransitionMillis),
        label = "viewerPickerShift",
    )
    val isViewer = viewer != null && !viewerClosing
    val viewerAlpha = remember { Animatable(0f) }
    fun openViewerPicker(request: ViewerPickerRequest) {
        lastViewerPicker = request
        viewerPicker = request
    }
    fun openViewer(request: ViewerRequest) {
        viewerClosing = false
        if (viewer == request) {
            // 关闭动画尚未结束时就重新打开了同一个媒体：状态值没有变化，需要显式把淡入重放一次
            overlayScope.launch { viewerAlpha.animateTo(1f, tween(VIEWER_ENTER_MILLIS)) }
        } else {
            // 切换媒体时先把覆盖层 alpha 立刻归零，避免上一个媒体在淡入过程中残留
            viewer = request
            overlayScope.launch(start = CoroutineStart.UNDISPATCHED) { viewerAlpha.snapTo(0f) }
        }
    }
    fun closeViewer() {
        if (viewer == null || viewerClosing) return
        viewerPicker = null
        viewerClosing = true
        overlayScope.launch {
            viewerAlpha.animateTo(0f, tween(VIEWER_TRANSITION_MILLIS))
            // 退出动画结束后立即销毁覆盖层内容，避免继续吞掉下层页面的点击
            if (viewerClosing) {
                viewer = null
                viewerClosing = false
            }
        }
    }
    LaunchedEffect(viewer) {
        if (viewer != null && !viewerClosing) {
            viewerAlpha.snapTo(0f)
            viewerAlpha.animateTo(1f, tween(VIEWER_ENTER_MILLIS))
        }
    }

    // 底部栏高度包含系统导航区；内容区始终预留该高度，页面高度不会因底栏出现/消失而变化
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barHeight = BottomBarHeight + navBarInset
    val barOffset by animateDpAsState(
        targetValue = if (isViewer) barHeight else 0.dp,
        animationSpec = tween(durationMillis = VIEWER_TRANSITION_MILLIS, easing = FastOutSlowInEasing),
        label = "bottomBarOffset",
    )
    val viewerScrim by animateFloatAsState(
        targetValue = if (isViewer) 1f else 0f,
        animationSpec = tween(durationMillis = VIEWER_TRANSITION_MILLIS),
        label = "viewerScrim",
    )

    // Tab 切换只改变内部状态，底部导航栏保持不动
    val selectTab: (String) -> Unit = { route ->
        if (route != currentTab) currentTab = route
    }

    // 查看页顶栏为浅色/深色纯色，实际亮色主题用深色状态栏图标；沉浸黑背景时用浅色
    val darkTheme = LocalDarkTheme.current
    val lightStatusBar = if (baseRoute == "internet/viewer") {
        // Internet 媒体查看页顶部始终是白色安全区，状态栏图标始终用深色
        true
    } else if (baseRoute == "internet/video") {
        // Internet 视频播放页顶部始终是白色顶栏，状态栏图标始终用深色
        true
    } else if (isViewer) {
        !darkTheme && !viewerImmersive.value
    } else {
        !darkTheme && (!immersiveTop || !topBarScrimActive.value)
    }
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightStatusBar
    }


    CompositionLocalProvider(
        LocalRepository provides repository,
        LocalLibraryRoot provides root,
        LocalSettings provides settings,
        LocalSnackbar provides snackbarHostState,
        LocalTopBarScrimActive provides topBarScrimActive,
        LocalViewerImmersive provides viewerImmersive,
        // 去掉列表/网格滑到边缘时的条目伸缩（平台默认 overscroll stretch）
        LocalOverscrollFactory provides null,
    ) {
        NyaPicBackground {
            Scaffold(
                containerColor = chromeSurface(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = {
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(bottom = BottomBarHeight),
                    ) { data ->
                        Snackbar(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            containerColor = MaterialTheme.colorScheme.inverseSurface,
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        ) {
                            Text(
                                text = data.visuals.message,
                                color = MaterialTheme.colorScheme.inverseOnSurface,
                            )
                        }
                    }
                },
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = "tabs",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding),
                        enterTransition = { NyaPageTransition.enter() },
                        exitTransition = { NyaPageTransition.exit() },
                        popEnterTransition = { NyaPageTransition.popEnter() },
                        popExitTransition = { NyaPageTransition.popExit() },
                    ) {
                        composable("tabs") {
                            TabsPage(
                                currentTab = currentTab,
                                barOffset = barOffset,
                                editing = when (currentTab) {
                                    "global" -> globalEditing
                                    "albums" -> albumsEditing
                                    "browse" -> browseEditing
                                    else -> false
                                },
                                dimmed = currentDepth > 0,
                                editBar = editBar,
                                onSelectTab = selectTab,
                            ) { tab ->
                                when (tab) {
                                    "global" -> GlobalTabScreen(
                                        libraryName = libraryName,
                                        libraries = entries,
                                        bottomPadding = barHeight,
                                        state = globalState,
                                        pager = globalPager,
                                        onSwitchLibrary = onSwitchLibrary,
                                        onAddLibrary = onAddLibrary,
                                        onOpenSettings = { navController.navigate("settings") },
                                        onOpenTagManager = { navController.navigate("tags") },
                                        onSearch = { scopeId ->
                                            navController.navigate("search?scopeId=${scopeId ?: -1}")
                                        },
                                        onTagFilter = { tagIds, matchAll ->
                                            navController.navigate(
                                                "tagview?scopeId=-1&tags=${tagIds.joinToString(",")}&matchAll=$matchAll"
                                            )
                                        },
                                        onOpenViewer = { nodeId, query ->
                                            openViewer(ViewerRequest(nodeId, query))
                                        },
                                        onSortChange = onSortChange,
                                        onGroupByChange = onGroupByChange,
                                        onOpenTransferPicker = {
                                            navController.navigate("global/transfer")
                                        },
                                        onOpenRefCopy = {
                                            navController.navigate("global/ref-copy")
                                        },
                                        onEditModeChange = { globalEditing = it },
                                        editBar = editBar,
                                        onDataChanged = onDataChanged,
                                        dataVersion = dataVersion,
                                    )

                                    "albums" -> AlbumsListScreen(
                                        libraryName = libraryName,
                                        libraries = entries,
                                        bottomPadding = barHeight,
                                        dataVersion = dataVersion,
                                        onSwitchLibrary = onSwitchLibrary,
                                        onAddLibrary = onAddLibrary,
                                        onOpenAlbum = { albumId ->
                                            navController.navigate("album/$albumId")
                                        },
                                        onOpenSystemAlbums = {
                                            navController.navigate("system-albums")
                                        },
                                        onOpenTrash = {
                                            navController.navigate("trash")
                                        },
                                        onOpenViewer = { nodeId, query ->
                                            openViewer(ViewerRequest(nodeId, query))
                                        },
                                        onOpenSettings = { navController.navigate("settings") },
                                        onOpenTagManager = { navController.navigate("tags") },
                                        onDataChanged = onDataChanged,
                                        editBar = editBar,
                                        onEditModeChange = { albumsEditing = it },
                                    )

                                    "browse" -> BrowseTabScreen(
                                        libraryName = libraryName,
                                        libraries = entries,
                                        bottomPadding = barHeight,
                                        state = browseState,
                                        onSwitchLibrary = onSwitchLibrary,
                                        onAddLibrary = onAddLibrary,
                                        onOpenSettings = { navController.navigate("settings") },
                                        onOpenTagManager = { navController.navigate("tags") },
                                        onSearch = { scopeId ->
                                            navController.navigate("search?scopeId=${scopeId ?: -1}")
                                        },
                                        onTagFilter = { scopeId, tagIds, matchAll ->
                                            navController.navigate(
                                                "tagview?scopeId=${scopeId ?: -1}&tags=${tagIds.joinToString(",")}&matchAll=$matchAll"
                                            )
                                        },
                                        onOpenViewer = { nodeId, query ->
                                            openViewer(ViewerRequest(nodeId, query))
                                        },
                                        onSortChange = onSortChange,
                                        onEditModeChange = { browseEditing = it },
                                        editBar = editBar,
                                        dataVersion = dataVersion,
                                        onOpenTransferPicker = {
                                            navController.navigate("browse/transfer")
                                        },
                                        onOpenRefPicker = {
                                            navController.navigate("browse/ref-pick")
                                        },
                                        onOpenAddToAlbum = {
                                            navController.navigate("browse/add-album-source")
                                        },
                                        onOpenRefCopy = {
                                            navController.navigate("browse/ref-copy")
                                        },
                                        expandedFolders = expandedFolders,
                                        onToggleExpandedFolder = onToggleExpandedFolder,
                                    )

                                    else -> NetworkTabScreen(
                                        bottomPadding = barHeight,
                                        state = networkState,
                                        pluginVersion = pluginVersion,
                                        onOpenViewer = { media ->
                                            networkState.selected.value = media
                                            if (media.isVideo) {
                                                navController.navigate("internet/video")
                                            } else {
                                                navController.navigate("internet/viewer")
                                            }
                                        },
                                        onOpenPlugins = { navController.navigate("internet/plugins") },
                                    )
                                }
                            }
                        }

                        composable(
                            route = "album/{albumId}",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            val albumState = albumStates.getOrPut(albumId) { AlbumDetailState() }
                            // 每个相册的分组方式独立持久化
                            val albumGroupByRaw by store.albumGroupBy(albumId)
                                .collectAsStateWithLifecycle(initialValue = "None")
                            val albumGroupBy = remember(albumGroupByRaw) {
                                MediaGroupBy.entries.firstOrNull {
                                    it.name == albumGroupByRaw
                                } ?: MediaGroupBy.None
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                AlbumDetailScreen(
                                    albumId = albumId,
                                    dataVersion = dataVersion,
                                    state = albumState,
                                    onOpenTransferPicker = {
                                        navController.navigate("album/$albumId/transfer")
                                    },
                                    onOpenRefCopy = {
                                        navController.navigate("album/$albumId/ref-copy")
                                    },
                                    onBack = { navController.popBackStack() },
                                    onOpenSources = {
                                        navController.navigate("album/$albumId/sources")
                                    },
                                    onOpenCoverPicker = {
                                        navController.navigate("album/$albumId/cover")
                                    },
                                    onOpenViewer = { nodeId, query ->
                                        openViewer(ViewerRequest(nodeId, query))
                                    },
                                    onDataChanged = onDataChanged,
                                    onSortChange = onSortChange,
                                    initialGroupBy = albumGroupBy,
                                    onGroupByChange = { mode ->
                                        scope.launch {
                                            store.updateAlbumGroupBy(albumId, mode.name)
                                        }
                                    },
                                )
                            }
                        }

                        composable(route = "system-albums") {
                            PageSurface(dimmed = currentDepth > 1) {
                                SystemAlbumsScreen(
                                    dataVersion = dataVersion,
                                    onBack = { navController.popBackStack() },
                                    onOpenAlbum = { nodeId, name ->
                                        navController.navigate(
                                            "system-albums/$nodeId?name=${Uri.encode(name)}"
                                        )
                                    },
                                    onOpenSettings = { navController.navigate("settings") },
                                    onDataChanged = onDataChanged,
                                )
                            }
                        }

                        composable(route = "trash") {
                            PageSurface(dimmed = currentDepth > 1) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    TrashScreen(
                                        dataVersion = dataVersion,
                                        editBar = editBar,
                                        onEditModeChange = { trashEditing = it },
                                        onBack = { navController.popBackStack() },
                                        onDataChanged = onDataChanged,
                                        onOpenSettings = { navController.navigate("settings") },
                                        onOpenViewer = { id, query ->
                                            openViewer(ViewerRequest(id, query))
                                        },
                                    )
                                    if (trashEditing) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth(),
                                        ) {
                                            EditBottomBar(editBar)
                                        }
                                    }
                                }
                            }
                        }

                        composable(
                            route = "system-albums/{nodeId}?name={name}",
                            arguments = listOf(
                                navArgument("nodeId") { type = NavType.LongType },
                                navArgument("name") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                            ),
                        ) { entry ->
                            val nodeId = entry.arguments?.getLong("nodeId") ?: 0L
                            val name = entry.arguments?.getString("name").orEmpty()
                            val systemState = systemAlbumStates.getOrPut(nodeId) {
                                AlbumDetailState()
                            }
                            // 每个系统相册的排序与分组独立持久化，互不影响
                            val systemSort by store.systemAlbumSort(nodeId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val systemGroupRaw by store.systemAlbumGroupBy(nodeId)
                                .collectAsStateWithLifecycle(initialValue = null)
                            val systemGroupBy = remember(systemGroupRaw) {
                                MediaGroupBy.entries.firstOrNull {
                                    it.name == systemGroupRaw
                                } ?: MediaGroupBy.None
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                SystemAlbumDetailScreen(
                                    scopeId = nodeId,
                                    albumName = name,
                                    dataVersion = dataVersion,
                                    state = systemState,
                                    onOpenTransferPicker = {
                                        navController.navigate("system-albums/$nodeId/transfer")
                                    },
                                    onOpenRefCopy = {
                                        navController.navigate("system-albums/$nodeId/ref-copy")
                                    },
                                    onBack = { navController.popBackStack() },
                                    onOpenViewer = { id, query ->
                                        openViewer(ViewerRequest(id, query))
                                    },
                                    onDataChanged = onDataChanged,
                                    initialSort = systemSort,
                                    onSortChange = { sort ->
                                        scope.launch {
                                            store.updateSystemAlbumSort(nodeId, sort)
                                        }
                                    },
                                    initialGroupBy = systemGroupBy,
                                    onGroupByChange = { mode ->
                                        scope.launch {
                                            store.updateSystemAlbumGroupBy(nodeId, mode.name)
                                        }
                                    },
                                )
                            }
                        }

                        composable(
                            route = "system-albums/{nodeId}/transfer",
                            arguments = listOf(navArgument("nodeId") { type = NavType.LongType }),
                        ) { entry ->
                            val nodeId = entry.arguments?.getLong("nodeId") ?: 0L
                            val request = remember {
                                systemAlbumStates[nodeId]?.transferRequest?.value
                            }
                            LaunchedEffect(Unit) {
                                if (systemAlbumStates[nodeId]?.transferRequest?.value == null) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 3) {
                                if (request != null) {
                                    AlbumTargetPickerScreen(
                                        nodeIds = request.nodeIds,
                                        action = AlbumTargetAction.Transfer(request.cut),
                                        onBack = { navController.popBackStack() },
                                        onFinished = { outcome ->
                                            systemAlbumStates[nodeId]?.let {
                                                it.transferOutcome.value = outcome
                                            }
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable(
                            route = "system-albums/{nodeId}/ref-copy",
                            arguments = listOf(navArgument("nodeId") { type = NavType.LongType }),
                        ) { entry ->
                            val nodeId = entry.arguments?.getLong("nodeId") ?: 0L
                            val entries = remember {
                                systemAlbumStates[nodeId]?.refCopyEntries?.value.orEmpty()
                            }
                            LaunchedEffect(Unit) {
                                if (systemAlbumStates[nodeId]?.refCopyEntries?.value.isNullOrEmpty()) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 3) {
                                if (entries.isNotEmpty()) {
                                    AlbumTargetPickerScreen(
                                        nodeIds = emptyList(),
                                        action = AlbumTargetAction.CopyReference,
                                        refEntries = entries,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { outcome ->
                                            systemAlbumStates[nodeId]?.let {
                                                it.refCopyOutcome.value = outcome
                                                it.refCopyEntries.value = emptyList()
                                            }
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable(
                            route = "album/{albumId}/transfer",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            // 进入时快照请求：完成/取消后请求可能被清空，但退出动画期间仍需渲染
                            val request = remember {
                                albumStates[albumId]?.transferRequest?.value
                            }
                            LaunchedEffect(Unit) {
                                if (albumStates[albumId]?.transferRequest?.value == null) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                if (request != null) {
                                    AlbumTargetPickerScreen(
                                        nodeIds = request.nodeIds,
                                        action = AlbumTargetAction.Transfer(request.cut),
                                        onBack = { navController.popBackStack() },
                                        onFinished = { outcome ->
                                            albumStates[albumId]?.let {
                                                it.transferOutcome.value = outcome
                                            }
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable(
                            route = "album/{albumId}/ref-copy",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            // 进入时快照请求：完成/取消后请求会被清空，但退出动画期间仍需渲染
                            val entries = remember {
                                albumStates[albumId]?.refCopyEntries?.value.orEmpty()
                            }
                            LaunchedEffect(Unit) {
                                if (albumStates[albumId]?.refCopyEntries?.value.isNullOrEmpty()) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                if (entries.isNotEmpty()) {
                                    AlbumTargetPickerScreen(
                                        nodeIds = emptyList(),
                                        action = AlbumTargetAction.CopyReference,
                                        refEntries = entries,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { outcome ->
                                            albumStates[albumId]?.let {
                                                it.refCopyOutcome.value = outcome
                                                it.refCopyEntries.value = emptyList()
                                            }
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable("global/transfer") {
                            // 进入时快照请求：完成/取消后请求会被清空，但退出动画期间仍需渲染
                            val request = remember { globalState.transferRequest.value }
                            LaunchedEffect(Unit) {
                                if (globalState.transferRequest.value == null) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                if (request != null) {
                                    FolderPickerScreen(
                                        root = root,
                                        cut = request.cut,
                                        nodeIds = request.nodeIds,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { done, total, cancelled, failed ->
                                            globalState.transferOutcome.value = TransferOutcome(
                                                done = done,
                                                total = total,
                                                cancelled = cancelled,
                                                failed = failed,
                                                cut = request.cut,
                                            )
                                            globalState.transferRequest.value = null
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable("global/ref-copy") {
                            val entries = remember { globalState.refCopyEntries.value }
                            LaunchedEffect(Unit) {
                                if (globalState.refCopyEntries.value.isEmpty()) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                if (entries.isNotEmpty()) {
                                    RefCopyPickerScreen(
                                        entries = entries,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { done, failed ->
                                            globalState.refCopyOutcome.value = TransferOutcome(
                                                done = done,
                                                total = entries.size,
                                                cancelled = false,
                                                failed = failed,
                                                cut = false,
                                            )
                                            globalState.refCopyEntries.value = emptyList()
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable("browse/transfer") {
                            // 进入时快照请求：完成/取消后请求会被清空，但退出动画期间仍需继续渲染选择器
                            val request = remember { browseState.transferRequest.value }
                            // 仅在进入该页时就没有请求（如进程恢复）才自动返回；
                            // 取消/完成时请求或目标会被清空，此时不能再出栈，否则会把 tabs 一起弹掉
                            LaunchedEffect(Unit) {
                                if (browseState.transferRequest.value == null) {
                                    navController.popBackStack()
                                }
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                if (request != null) {
                                    FolderPickerScreen(
                                        root = root,
                                        cut = request.cut,
                                        nodeIds = request.nodeIds,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { done, total, cancelled, failed ->
                                            browseState.transferOutcome.value = TransferOutcome(
                                                done = done,
                                                total = total,
                                                cancelled = cancelled,
                                                failed = failed,
                                                cut = request.cut,
                                            )
                                            browseState.transferRequest.value = null
                                            navController.popBackStack()
                                        },
                                    )
                                }
                            }
                        }

                        composable("browse/add-album-source") {
                            val nodeIds = remember { browseState.addToAlbumNodeIds.value }
                            LaunchedEffect(Unit) {
                                if (nodeIds.isEmpty()) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                AlbumSourcePickerScreen(
                                    nodeIds = nodeIds,
                                    onBack = { navController.popBackStack() },
                                    onFinished = {
                                        browseState.addToAlbumNodeIds.value = emptyList()
                                        browseState.editMode.value = false
                                        browseState.selected.value = emptyMap()
                                        onDataChanged()
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }

                        composable("browse/ref-copy") {
                            val entries = remember { browseState.refCopyEntries.value }
                            LaunchedEffect(Unit) {
                                if (entries.isEmpty()) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                RefCopyPickerScreen(
                                    entries = entries,
                                    onBack = { navController.popBackStack() },
                                    onFinished = { _, _ ->
                                        browseState.refCopyEntries.value = emptyList()
                                        browseState.editMode.value = false
                                        browseState.selected.value = emptyMap()
                                        browseState.refreshKey.value += 1
                                        onDataChanged()
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }

                        composable("browse/ref-pick") {
                            PageSurface(dimmed = currentDepth > 1) {
                                LibraryRefPickerScreen(
                                    root = root,
                                    onBack = { navController.popBackStack() },
                                    onPicked = { nodeId, name ->
                                        browseState.refPickResult.value = RefPick(nodeId, name)
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }

                        composable(
                            route = "album/{albumId}/cover",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            PageSurface(dimmed = currentDepth > 2) {
                                AlbumCoverPickerScreen(
                                    albumId = albumId,
                                    dataVersion = dataVersion,
                                    onBack = { navController.popBackStack() },
                                    onPicked = {
                                        onDataChanged()
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }

                        composable(
                            route = "album/{albumId}/sources",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            PageSurface(dimmed = currentDepth > 2) {
                                AlbumSourcesScreen(
                                    albumId = albumId,
                                    dataVersion = dataVersion,
                                    onBack = { navController.popBackStack() },
                                    onAddSources = {
                                        navController.navigate("album/$albumId/sources/add")
                                    },
                                    onChanged = onDataChanged,
                                )
                            }
                        }

                        composable(
                            route = "album/{albumId}/sources/add",
                            arguments = listOf(navArgument("albumId") { type = NavType.LongType }),
                        ) { entry ->
                            val albumId = entry.arguments?.getLong("albumId") ?: 0L
                            PageSurface(dimmed = currentDepth > 3) {
                                AlbumPickerScreen(
                                    albumId = albumId,
                                    libraryName = libraryName,
                                    onBack = { navController.popBackStack() },
                                    onDone = {
                                        onDataChanged()
                                        navController.popBackStack()
                                    },
                                )
                            }
                        }

                        composable(
                            route = "search?scopeId={scopeId}",
                            arguments = listOf(
                                navArgument("scopeId") {
                                    type = NavType.LongType
                                    defaultValue = -1L
                                },
                            ),
                        ) { entry ->
                            val scopeId = entry.arguments?.getLong("scopeId")?.takeIf { it >= 0 }
                            PageSurface(dimmed = currentDepth > 1) {
                                SearchScreen(
                                    scopeId = scopeId,
                                    onBack = { navController.popBackStack() },
                                    onOpenViewer = { nodeId, query ->
                                        openViewer(ViewerRequest(nodeId, query))
                                    },
                                )
                            }
                        }

                        composable(
                            route = "tagview?scopeId={scopeId}&tags={tags}&matchAll={matchAll}",
                            arguments = listOf(
                                navArgument("scopeId") {
                                    type = NavType.LongType
                                    defaultValue = -1L
                                },
                                navArgument("tags") {
                                    type = NavType.StringType
                                    defaultValue = ""
                                },
                                navArgument("matchAll") {
                                    type = NavType.BoolType
                                    defaultValue = false
                                },
                            ),
                        ) { entry ->
                            val scopeId = entry.arguments?.getLong("scopeId")?.takeIf { it >= 0 }
                            val tagIds = entry.arguments?.getString("tags").orEmpty()
                                .split(",")
                                .mapNotNull { it.toLongOrNull() }
                            val matchAll = entry.arguments?.getBoolean("matchAll") ?: false
                            PageSurface(dimmed = currentDepth > 1) {
                                TagViewScreen(
                                    scopeId = scopeId,
                                    tagIds = tagIds,
                                    matchAll = matchAll,
                                    onBack = { navController.popBackStack() },
                                    onSearch = {
                                        navController.navigate("search?scopeId=${scopeId ?: -1}")
                                    },
                                    onOpenViewer = { nodeId, query ->
                                        openViewer(ViewerRequest(nodeId, query))
                                    },
                                    dataVersion = dataVersion,
                                )
                            }
                        }

                        composable("tags") {
                            PageSurface(dimmed = currentDepth > 1) {
                                TagManagerScreen(
                                    onBack = { navController.popBackStack() },
                                    onChanged = onDataChanged,
                                )
                            }
                        }

                        composable("settings") {
                            PageSurface(dimmed = currentDepth > 1) {
                                SettingsScreen(
                                    libraries = entries,
                                    currentRoot = root,
                                    theme = settings.theme,
                                    showMediaNames = settings.showMediaNames,
                                    sort = settings.sort,
                                    thumbnailCacheLimitMb = settings.thumbnailCacheLimitMb,
                                    onBack = { navController.popBackStack() },
                                    onAddLibrary = { onAddLibrary(AddLibraryAction.Create) },
                                    onSwitchLibrary = onSwitchLibrary,
                                    onThemeChange = onThemeChange,
                                    onShowMediaNamesChange = onShowMediaNamesChange,
                                    onSortChange = onSortChange,
                                    onThumbnailCacheLimitChange = { mb ->
                                        ThumbnailService.maxCacheBytes = mb * 1024L * 1024L
                                        onThumbnailCacheLimitChange(mb)
                                        scope.launch {
                                            runCatching {
                                                repository.trimThumbnailCache(root, ThumbnailService.maxCacheBytes)
                                            }
                                        }
                                    },
                                    onRemoveLibrary = onRemoveLibrary,
                                    onLibrariesChanged = onLibrariesChanged,
                                    onDataChanged = onDataChanged,
                                )
                            }
                        }

                        composable("library/create") {
                            val internalRoot = StoragePaths.internalRoot()
                            val internalStorageUsed = libraryRoots.contains(internalRoot)
                            PageSurface(dimmed = currentDepth > 1) {
                                CreateLibraryScreen(
                                    internalStorageUsed = internalStorageUsed,
                                    onBack = { navController.popBackStack() },
                                    onPickLocalFolder = onPickLocalFolder,
                                    onUseInternalStorage = onUseInternalStorage,
                                    onOpenWebDav = { navController.navigate("library/create/webdav") },
                                )
                            }
                        }

                        composable("library/create/webdav") {
                            PageSurface(dimmed = currentDepth > 2) {
                                WebDavCreateScreen(
                                    onBack = { navController.popBackStack() },
                                    onConnected = onWebDavConnected,
                                )
                            }
                        }

                        composable("library/open") {
                            val internalRoot = StoragePaths.internalRoot()
                            val internalStorageUsed = libraryRoots.contains(internalRoot)
                            PageSurface(dimmed = currentDepth > 1) {
                                OpenLibraryScreen(
                                    internalStorageUsed = internalStorageUsed,
                                    onBack = { navController.popBackStack() },
                                    onPickLocalFolder = onOpenLocalFolder,
                                    onUseInternalStorage = onOpenInternalStorage,
                                )
                            }
                        }

                        composable("library/connect") {
                            PageSurface(dimmed = currentDepth > 1) {
                                WebDavCreateScreen(
                                    title = "连接媒体库",
                                    openExisting = true,
                                    onBack = { navController.popBackStack() },
                                    onConnected = { url, user, pass -> onWebDavOpened(url, user, pass) },
                                )
                            }
                        }

                        composable("internet/plugins") {
                            PageSurface(dimmed = currentDepth > 1) {
                                PluginManagerScreen(
                                    onBack = { navController.popBackStack() },
                                    onPluginsChanged = { pluginVersion += 1 },
                                )
                            }
                        }

                        // Internet 媒体查看页：从网络 Tab 搜索结果进入，使用统一二级页面过渡
                        composable("internet/viewer") {
                            val media = remember { networkState.selected.value }
                            val searchQuery = remember { networkState.submittedQuery.value }
                            LaunchedEffect(Unit) {
                                if (media == null) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                if (media != null) {
                                    InternetViewerScreen(
                                        media = media,
                                        searchQuery = searchQuery,
                                        onGalleryLoaded = { gallery ->
                                            if (gallery.isNotEmpty()) {
                                                networkState.selected.value = media.copy(
                                                    imageUrl = gallery.first(),
                                                    imageUrls = gallery,
                                                )
                                            }
                                        },
                                        onCurrentImageChanged = { url ->
                                            val current = networkState.selected.value
                                            if (current != null && current.imageUrl != url) {
                                                networkState.selected.value = current.copy(
                                                    imageUrl = url,
                                                    downloadUrl = null,
                                                )
                                            }
                                        },
                                        onBack = { navController.popBackStack() },
                                        onCopy = { navController.navigate("internet/viewer/copy") },
                                        onAddTo = { navController.navigate("internet/viewer/add-album") },
                                        onDownloadAll = { navController.navigate("internet/viewer/all-album") },
                                    )
                                }
                            }
                        }

                        // Internet 视频播放页：点击视频搜索结果进入并在线播放
                        composable("internet/video") {
                            val media = remember { networkState.selected.value }
                            val searchQuery = remember { networkState.submittedQuery.value }
                            LaunchedEffect(Unit) {
                                if (media == null) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 1) {
                                if (media != null) {
                                    InternetVideoScreen(
                                        media = media,
                                        searchQuery = searchQuery,
                                        onBack = { navController.popBackStack() },
                                        onCopy = { navController.navigate("internet/viewer/copy") },
                                        onAddTo = { navController.navigate("internet/viewer/add-album") },
                                        onCurrentMediaChanged = { current ->
                                            if (networkState.selected.value != current) {
                                                networkState.selected.value = current
                                            }
                                        },
                                        onDownloadSelected = { list ->
                                            videoBatchMedia = list
                                            navController.navigate("internet/video/batch-album")
                                        },
                                    )
                                }
                            }
                        }

                        composable("internet/video/batch-album") {
                            val list = videoBatchMedia
                            LaunchedEffect(list) {
                                if (list.isEmpty()) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                val first = list.firstOrNull()
                                if (first != null) {
                                    AlbumSourcePickerScreen(
                                        nodeIds = emptyList(),
                                        internetMedia = first,
                                        batchMediaList = list,
                                        onBack = { navController.popBackStack() },
                                        onFinished = {
                                            onDataChanged()
                                            navController.popBackStack()
                                            scope.launch {
                                                snackbarHostState.showSnackbar("已全部复制到目标相册")
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        composable("internet/viewer/copy") {
                            val media = remember { networkState.selected.value }
                            LaunchedEffect(Unit) {
                                if (media == null) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                if (media != null) {
                                    FolderPickerScreen(
                                        root = root,
                                        cut = false,
                                        nodeIds = emptyList(),
                                        internetMedia = media,
                                        onBack = { navController.popBackStack() },
                                        onFinished = { _, _, cancelled, failed ->
                                            onDataChanged()
                                            navController.popBackStack()
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    when {
                                                        cancelled -> "操作已取消"
                                                        failed > 0 -> "复制失败"
                                                        else -> "已复制到目标文件夹"
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        composable("internet/viewer/add-album") {
                            val media = remember { networkState.selected.value }
                            LaunchedEffect(Unit) {
                                if (media == null) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                if (media != null) {
                                    AlbumSourcePickerScreen(
                                        nodeIds = emptyList(),
                                        internetMedia = media,
                                        onBack = { navController.popBackStack() },
                                        onFinished = {
                                            onDataChanged()
                                            navController.popBackStack()
                                            scope.launch {
                                                snackbarHostState.showSnackbar("已复制到目标相册")
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        composable("internet/viewer/all-album") {
                            val media = remember { networkState.selected.value }
                            LaunchedEffect(Unit) {
                                if (media == null) navController.popBackStack()
                            }
                            PageSurface(dimmed = currentDepth > 2) {
                                if (media != null) {
                                    AlbumSourcePickerScreen(
                                        nodeIds = emptyList(),
                                        internetMedia = media,
                                        importAll = true,
                                        onBack = { navController.popBackStack() },
                                        onFinished = {
                                            onDataChanged()
                                            navController.popBackStack()
                                            scope.launch {
                                                snackbarHostState.showSnackbar("已全部复制到目标相册")
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 查看页打开时，其下方的页面整体压暗
                    if (viewer != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.28f * viewerScrim)),
                        )
                    }
                    // 查看页覆盖在导航宿主之上：进入淡入；返回时媒体向上滑出、底栏下移、顶部一级页面导航栏上移
                    // 动画结束后覆盖层内容会被立即移除，下层页面随即可以点击
                    viewer?.let { request ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    alpha = viewerAlpha.value
                                    // 与浏览页二级页面一致：被选择器覆盖时整体左移 30%
                                    translationX = -size.width * 0.3f * pickerShift
                                },
                        ) {
                            // 以请求为 key：快速连续打开不同媒体时重置显示页状态，
                            // 避免复用上一份媒体列表而短暂显示上一个媒体（视频尤为明显）
                            key(request) {
                                ViewerScreen(
                                    nodeId = request.nodeId,
                                    query = request.query,
                                    closing = viewerClosing,
                                    onBack = { closeViewer() },
                                    onTagsChanged = onDataChanged,
                                    onOpenTransferPicker = { cut, nodeId ->
                                        val source = request.query.source
                                        val system = source is ViewerSource.SystemFolderDirect ||
                                            (source is ViewerSource.Filter && source.systemScope)
                                        if (system) {
                                            scope.launch {
                                                val internal = StoragePaths.internalRoot()
                                                val info = repository.systemMediaDetail(root, nodeId)
                                                val relative = info.item.physicalPath
                                                    .removePrefix("$internal/")
                                                val localId = repository.nodeByPath(root, relative)?.id
                                                if (localId != null) {
                                                    openViewerPicker(
                                                        ViewerPickerRequest.Transfer(cut, localId),
                                                    )
                                                }
                                            }
                                        } else {
                                            openViewerPicker(ViewerPickerRequest.Transfer(cut, nodeId))
                                        }
                                    },
                                    onOpenAddToAlbum = { nodeIds ->
                                        val addSource = request.query.source
                                        val system = addSource is ViewerSource.SystemFolderDirect ||
                                            (addSource is ViewerSource.Filter && addSource.systemScope)
                                        if (system) {
                                            scope.launch {
                                                val internal = StoragePaths.internalRoot()
                                                val localIds = nodeIds.mapNotNull { id ->
                                                    runCatching {
                                                        val info = repository.systemMediaDetail(root, id)
                                                        val relative = info.item.physicalPath
                                                            .removePrefix("$internal/")
                                                        repository.nodeByPath(root, relative)?.id
                                                    }.getOrNull()
                                                }
                                                if (localIds.isNotEmpty()) {
                                                    openViewerPicker(
                                                        ViewerPickerRequest.AddToAlbum(localIds),
                                                    )
                                                }
                                            }
                                        } else {
                                            openViewerPicker(ViewerPickerRequest.AddToAlbum(nodeIds))
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // 查看页选择器打开时，查看页叠加与二级页面过渡同步的压暗遮罩
                    if (viewer != null && pickerShift > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(NyaPageTransition.dimColor(pickerShift)),
                        )
                    }

                    // 查看页内的复制/剪切、添加到选择器：复用浏览页的选择器与二级页面滑入/返回动画。
                    // 直接渲染在覆盖层之上（而不是 Dialog），背景可完整延伸到系统状态栏。
                    // 用 AnimatedVisibility 而非 AnimatedContent：后者的尺寸动画会在目标内容为空时
                    // 把退出中的选择器整体缩小，而这里只需要和浏览页一致的整页滑出。
                    AnimatedVisibility(
                        visible = viewerPicker != null,
                        modifier = Modifier.fillMaxSize(),
                        enter = NyaPageTransition.enter(),
                        exit = NyaPageTransition.popExit(),
                    ) {
                        val picker = lastViewerPicker ?: return@AnimatedVisibility
                        PageSurface {
                            Box(Modifier.fillMaxSize()) {
                                // 兜底：选择器空白区域不把点击透传给下方的查看页
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                        ),
                                )
                                when (picker) {
                                    is ViewerPickerRequest.Transfer -> FolderPickerScreen(
                                        root = root,
                                        cut = picker.cut,
                                        nodeIds = listOf(picker.nodeId),
                                        onBack = { viewerPicker = null },
                                        onFinished = { _, _, cancelled, failed ->
                                            viewerPicker = null
                                            onDataChanged()
                                            overlayScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    when {
                                                        cancelled -> "操作已取消"
                                                        failed > 0 -> "操作失败"
                                                        picker.cut -> "已剪切 1 项"
                                                        else -> "已复制 1 项"
                                                    },
                                                )
                                            }
                                        },
                                    )

                                    is ViewerPickerRequest.AddToAlbum -> AlbumSourcePickerScreen(
                                        nodeIds = picker.nodeIds,
                                        onBack = { viewerPicker = null },
                                        onFinished = {
                                            viewerPicker = null
                                            onDataChanged()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // 查看页打开时系统返回键优先关闭覆盖层。
                    // 这里用 OnBackPressedCallback 在打开时追加注册，保证优先级高于页面内的 BackHandler
                    // （例如浏览页的目录回退），否则返回键会被下层页面抢走。
                    val backDispatcherOwner = LocalOnBackPressedDispatcherOwner.current
                    DisposableEffect(backDispatcherOwner, viewer != null) {
                        val callback = if (viewer != null) {
                            object : OnBackPressedCallback(true) {
                                override fun handleOnBackPressed() {
                                    // 选择器打开时先关闭选择器，再关闭查看页
                                    if (viewerPicker != null) {
                                        viewerPicker = null
                                    } else {
                                        closeViewer()
                                    }
                                }
                            }
                        } else {
                            null
                        }
                        callback?.let {
                            backDispatcherOwner?.onBackPressedDispatcher?.addCallback(it)
                        }
                        onDispose { callback?.remove() }
                    }
                }
            }
        }
    }

    // WebDAV 库删除时无法把文件移动到回收站：提示并允许用户确认永久删除
    trashPending?.let { pending ->
        DeleteConfirmDialog(
            spec = com.nyapic.core.ui.DeleteDialogSpec(
                message = "以下项目无法移入回收站：${pending.failedNames.joinToString("、")}。" +
                    "确定永久删除吗？此操作不可恢复。",
                permanent = true,
                dangerText = true,
            ),
            confirmLabel = "永久删除",
            onDismiss = { repository.trashPendingConfirm.value = null },
            onConfirm = {
                val ids = pending.failedNodeIds
                repository.trashPendingConfirm.value = null
                scope.launch {
                    runCatching { repository.confirmTrashPermanentDelete(root, ids) }
                    onDataChanged()
                }
            },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun PermissionGate(onRequest: () -> Unit) {
    NyaPicBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(20.dp))
            Text("需要文件访问权限", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            Text(
                "NyaPic 需要「所有文件访问权限」才能扫描媒体库并读取其中的图片与视频。",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = onRequest) { Text("授予权限") }
        }
    }
}

@Composable
private fun LibrarySetup(onChooseFolder: () -> Unit, onUseRoot: () -> Unit) {
    NyaPicBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("NyaPic", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "选择一个文件夹作为媒体库根目录，索引会保存在该文件夹的 lib.db 中。",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(28.dp))
            Button(onClick = onChooseFolder) { Text("选择文件夹") }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onUseRoot) { Text("使用本机存储根目录") }
        }
    }
}

/** 媒体库名称输入弹窗：样式与新建文件夹弹窗一致。 */
@Composable
private fun LibraryNameDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = "媒体库名称",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        decorationBox = { inner ->
                            Box {
                                if (value.isEmpty()) {
                                    Text(
                                        text = "请输入媒体库名称",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(
                        enabled = value.isNotBlank(),
                        onClick = onConfirm,
                    ) { Text("创建") }
                }
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, icon: ImageVector) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text("$title 开发中", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
