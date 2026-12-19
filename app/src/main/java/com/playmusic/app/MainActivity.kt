package com.playmusic.app

import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.library.*
import com.playmusic.app.ui.player.*
import com.playmusic.app.ui.settings.*
import com.playmusic.app.ui.theme.*
import com.playmusic.app.ui.youtube.*
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Home
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val vm: PlayerVM by viewModels()

    private fun handleIntent(i: android.content.Intent?) {
        if (i?.getBooleanExtra("install_update", false) == true) {
            i.removeExtra("install_update")
            vm.installDownloaded()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val dark = when (vm.themeMode) {
                1 -> true
                2 -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            PlayMusicTheme(dark) { AppRoot(vm) }
        }
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

private fun hasAudioPermission(ctx: Context): Boolean {
    val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun AppRoot(vm: PlayerVM) {
    val ctx = LocalContext.current
    var showNow by rememberSaveable { mutableStateOf(false) }
    var granted by remember { mutableStateOf(hasAudioPermission(ctx)) }
    val snack = remember { SnackbarHostState() }
    val perms = remember { requiredPermissions() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAudioPermission(ctx)
        vm.refreshLibrary()
    }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onDeleteResult(it.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(vm.pendingDelete) {
        vm.pendingDelete?.let { deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(it).build()) }
    }

    LaunchedEffect(Unit) {
        if (granted) vm.refreshLibrary() else launcher.launch(perms)
        vm.checkUpdate(silent = true)
    }
    LaunchedEffect(vm.status) {
        vm.status?.let {
            snack.showSnackbar(it)
            vm.status = null
        }
    }
    // phục hồi sao lưu xong: khởi động lại app để nạp dữ liệu mới
    LaunchedEffect(vm.restartNeeded) {
        if (vm.restartNeeded) {
            kotlinx.coroutines.delay(1200)
            val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ctx.startActivity(i)
            Runtime.getRuntime().exit(0)
        }
    }
    // nút Back ở tab khác Trang chủ: quay về Trang chủ
    BackHandler(enabled = vm.mainTab != 0 && vm.libSub == null) { vm.mainTab = 0 }

    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = cs.onBackground,
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = {
                Column(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, cs.background)))) {
                    MiniPlayer(vm) { showNow = true }
                    NavigationBar(containerColor = cs.surface, tonalElevation = 0.dp) {
                        val items = listOf(
                            Triple("Trang chủ", Icons.Rounded.Home, 0),
                            Triple("Thư viện", Icons.Rounded.LibraryMusic, 1),
                            Triple("YouTube", Icons.Rounded.SmartDisplay, 2),
                            Triple("Cài đặt", Icons.Rounded.Settings, 3),
                        )
                        items.forEach { (label, icon, idx) ->
                            NavigationBarItem(
                                selected = vm.mainTab == idx,
                                onClick = { if (vm.mainTab == idx && idx == 1) vm.libSub = null; vm.mainTab = idx },
                                icon = { Icon(icon, label) },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = cs.primary,
                                    selectedTextColor = cs.primary,
                                    indicatorColor = cs.primary.copy(alpha = 0.16f),
                                    unselectedIconColor = cs.onSurfaceVariant,
                                    unselectedTextColor = cs.onSurfaceVariant,
                                )
                            )
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).statusBarsPadding()) {
                when (vm.mainTab) {
                    0 -> HomeScreen(vm, granted) { launcher.launch(perms) }
                    1 -> LibraryScreen(vm, granted) { launcher.launch(perms) }
                    2 -> YouTubeScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
        }
        if (vm.showSearch) GlobalSearchScreen(vm) { vm.showSearch = false }
        if (showNow) {
            BackHandler { showNow = false }
            NowPlayingScreen(vm) { showNow = false }
        }
        vm.videoItem?.let { v ->
            if (vm.videoMinimized) {
                MiniVideo(
                    vm, v,
                    Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 12.dp, bottom = if (vm.current != null) 190.dp else 96.dp)
                )
            } else {
                VideoScreen(vm, v)
            }
        }
        if (vm.carMode) CarModeScreen(vm) { vm.carMode = false }
    }

    vm.update?.let { info ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("Có bản mới ${info.version}") },
            text = {
                Text("Bản cập nhật sẽ tải ngầm: bạn vẫn dùng app hoặc thoát ra bình thường, tiến độ hiện trên thanh thông báo. Tải xong sẽ có thông báo chạm để cài. Nhạc, playlist và bài đã tải được giữ nguyên.")
            },
            confirmButton = { TextButton(onClick = { vm.installUpdate(info) }) { Text("Tải ngầm") } },
            dismissButton = { TextButton(onClick = { vm.dismissUpdate() }) { Text("Để sau") } }
        )
    }
    if (vm.askInstall) {
        vm.bgUpdate?.let { st ->
            AlertDialog(
                onDismissRequest = { vm.askInstall = false },
                title = { Text("Bản ${st.version} đã tải xong") },
                text = { Text("Cài đặt ngay? Bạn có thể cài sau trong Cài đặt hoặc chạm vào thông báo.") },
                confirmButton = { TextButton(onClick = { vm.installDownloaded() }) { Text("Cài ngay") } },
                dismissButton = { TextButton(onClick = { vm.askInstall = false }) { Text("Để sau") } }
            )
        }
    }
}

class MainActivity : ComponentActivity() {
    private val vm: PlayerVM by viewModels()

    private fun handleIntent(i: android.content.Intent?) {
        if (i?.getBooleanExtra("install_update", false) == true) {
            i.removeExtra("install_update")
            vm.installDownloaded()
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val dark = when (vm.themeMode) {
                1 -> true
                2 -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            PlayMusicTheme(dark) { AppRoot(vm) }
        }
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
}

private fun hasAudioPermission(ctx: Context): Boolean {
    val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
}

@Composable
fun AppRoot(vm: PlayerVM) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showNow by rememberSaveable { mutableStateOf(false) }
    var granted by remember { mutableStateOf(hasAudioPermission(ctx)) }
    val snack = remember { SnackbarHostState() }
    val perms = remember { requiredPermissions() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAudioPermission(ctx)
        vm.refreshLibrary()
    }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onDeleteResult(it.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(vm.pendingDelete) {
        vm.pendingDelete?.let { deleteLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(it).build()) }
    }

    LaunchedEffect(Unit) {
        if (granted) vm.refreshLibrary() else launcher.launch(perms)
        vm.checkUpdate(silent = true)
    }
    LaunchedEffect(vm.status) {
        vm.status?.let {
            snack.showSnackbar(it)
            vm.status = null
        }
    }

    Box(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
        Scaffold(
            containerColor = Color.Transparent,
            // nền trong suốt khiến màu chữ mặc định thành đen: đặt rõ màu chữ theo giao diện
            contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
            snackbarHost = { SnackbarHost(snack) },
            bottomBar = {
                Column {
                    MiniPlayer(vm) { showNow = true }
                    NavigationBar(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                        val items = listOf(
                            Triple("Thư viện", Icons.Rounded.LibraryMusic, 0),
                            Triple("YouTube", Icons.Rounded.Search, 1),
                            Triple("Cài đặt", Icons.Rounded.Settings, 2),
                        )
                        items.forEach { (label, icon, idx) ->
                            NavigationBarItem(
                                selected = tab == idx,
                                onClick = { tab = idx },
                                icon = { Icon(icon, label) },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.Black,
                                    selectedTextColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                                    indicatorColor = Orange,
                                )
                            )
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad)) {
                when (tab) {
                    0 -> LibraryScreen(vm, granted) { launcher.launch(perms) }
                    1 -> YouTubeScreen(vm)
                    else -> SettingsScreen(vm)
                }
            }
        }
        if (showNow) {
            BackHandler { showNow = false }
            NowPlayingScreen(vm) { showNow = false }
        }
        vm.videoItem?.let { v ->
            if (vm.videoMinimized) {
                MiniVideo(
                    vm, v,
                    Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 12.dp, bottom = if (vm.current != null) 190.dp else 96.dp)
                )
            } else {
                VideoScreen(vm, v)
            }
        }
    }

    vm.update?.let { info ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("Có bản mới ${info.version}") },
            text = {
                Text("Bản cập nhật sẽ tải ngầm: bạn vẫn dùng app hoặc thoát ra bình thường, tiến độ hiện trên thanh thông báo. Tải xong sẽ có thông báo chạm để cài. Nhạc, playlist và bài đã tải được giữ nguyên.")
            },
            confirmButton = { TextButton(onClick = { vm.installUpdate(info) }) { Text("Tải ngầm") } },
            dismissButton = { TextButton(onClick = { vm.dismissUpdate() }) { Text("Để sau") } }
        )
    }
    if (vm.askInstall) {
        vm.bgUpdate?.let { st ->
            AlertDialog(
                onDismissRequest = { vm.askInstall = false },
                title = { Text("Bản ${st.version} đã tải xong") },
                text = { Text("Cài đặt ngay? Bạn có thể cài sau trong Cài đặt hoặc chạm vào thông báo.") },
                confirmButton = { TextButton(onClick = { vm.installDownloaded() }) { Text("Cài ngay") } },
                dismissButton = { TextButton(onClick = { vm.askInstall = false }) { Text("Để sau") } }
            )
        }
    }
}

