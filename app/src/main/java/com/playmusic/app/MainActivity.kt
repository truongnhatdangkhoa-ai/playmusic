package com.playmusic.app

import com.playmusic.app.data.local.*
import com.playmusic.app.data.repository.*
import com.playmusic.app.karaoke.*
import com.playmusic.app.models.*
import com.playmusic.app.player.*
import com.playmusic.app.ui.components.*
import com.playmusic.app.ui.home.*
import com.playmusic.app.ui.karaoke.*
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import com.playmusic.app.truyen.AmbientMusic
import com.playmusic.app.truyen.Truyen
import com.playmusic.app.ui.truyen.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.rounded.Mic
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
        if (ready) handleIntent(intent)
    }

    private val pipReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context?, i: android.content.Intent?) { vm.toggleVideoPlay() }
    }
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // lỗi liên tiếp lúc mở: chuyển sang chế độ an toàn, không đụng tới phần chính của app
        if (CrashGuard.needSafeMode(this)) {
            startActivity(android.content.Intent(this, SafeActivity::class.java))
            finish()
            return
        }
        CrashGuard.watchStable(this)
        ready = true
        ContextCompat.registerReceiver(this, pipReceiver, android.content.IntentFilter(PIP_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED)
        handleIntent(intent)
        setContent {
            val mode = vm.themeMode   // mở vm trước: lúc đó phong cách đã lưu mới được nạp
            val scene = AppTheme.style.scene
            val dark = if (scene != null) !scene.light else when (mode) {
                1 -> true
                2 -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            // tự bật giao diện TV trên máy không nhận ra là TV: giữ màn hình ngang
            LaunchedEffect(vm.tvPref) {
                requestedOrientation = if (vm.tvPref == 1) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                // đặt lúc cửa sổ chưa hiện thì máy có thể bỏ qua, chữ giờ và pin trắng trên nền sáng: hiện rồi đặt lại
                kotlinx.coroutines.delay(500)
                val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = dark
                androidx.compose.runtime.withFrameNanos {}
                bars.isAppearanceLightStatusBars = !dark
            }
            // Android 12+: tự thu nhỏ khi vuốt về màn hình chính
            LaunchedEffect(vm.videoPlaying, vm.videoItem, vm.pipOn) { updatePipParams() }
            PlayMusicTheme(dark) {
                // màu chữ mặc định cho các màn hình phủ (Đang phát, Lời, Video): không có dòng này chữ sẽ đen trên nền tối
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onBackground
                ) {
                    TvEnvironment(dark) { AppRoot(vm) }
                    if (vm.inPip) PipVideo(vm)
                }
            }
        }
    }

    // ---- Video thu nhỏ ngoài app ----
    private val canPip get() = Build.VERSION.SDK_INT >= 26 && !TvMode.on && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    private fun wantPip() = ready && canPip && vm.pipOn && vm.videoItem != null && vm.videoPlaying

    @androidx.annotation.RequiresApi(26)
    private fun pipParams(): android.app.PictureInPictureParams {
        val size = vm.videoPlayer?.videoSize
        val ratio = if (size != null && size.width > 0 && size.height > 0) size.width.toFloat() / size.height else 16f / 9f
        val b = android.app.PictureInPictureParams.Builder()
            .setAspectRatio(android.util.Rational((ratio.coerceIn(0.45f, 2.3f) * 1000).toInt(), 1000))
            .setActions(listOf(android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(this,
                    if (vm.videoPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                "Phát/Tạm dừng", "Phát/Tạm dừng",
                android.app.PendingIntent.getBroadcast(this, 9, android.content.Intent(PIP_TOGGLE).setPackage(packageName),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))))
        if (Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(wantPip())
        return b.build()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= 26 && canPip) try { setPictureInPictureParams(pipParams()) } catch (_: Exception) {}
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && ready && canPip && vm.videoItem != null) try { enterPictureInPictureMode(pipParams()) } catch (_: Exception) {}
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && wantPip()) enterPip()
    }

    @androidx.annotation.RequiresApi(26)
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (!ready) return
        vm.inPip = isInPictureInPictureMode
        // người dùng bấm X để đóng khung nhỏ: dừng video
        if (!isInPictureInPictureMode && lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED) vm.videoPlayer?.pause()
    }

    override fun onStart() { super.onStart(); BgWork.visible = true }
    override fun onStop() {
        super.onStop()
        BgWork.visible = false
        // TV không có khung thu nhỏ: rời app thì dừng video (nhạc vẫn phát)
        if (ready && TvMode.on && !isChangingConfigurations) vm.videoPlayer?.pause()
        if (ready && vm.recording && !isChangingConfigurations) vm.stopRecording()
    }
    override fun onDestroy() {
        if (ready) unregisterReceiver(pipReceiver)
        super.onDestroy()
    }

    companion object { private const val PIP_TOGGLE = "com.playmusic.app.PIP_TOGGLE" }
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

/** Màn hình phủ kín: giữ mọi cú chạm lại, chạm chỗ trống không rơi xuống danh sách nằm bên dưới */
@Composable
private fun Cover(active: Boolean, content: @Composable () -> Unit) {
    TvFocusArea(active, Modifier.fillMaxSize().pointerInput(Unit) {}) { content() }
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
    // trang đọc có nút Nghe, Trang chủ có dải cuối nằm sát đáy: thông báo hiện ở trên để không che mất chỗ bấm
    val noticeTop = vm.mainTab == TAB_HOME || vm.mainTab == TAB_STORY
    LaunchedEffect(vm.status) {
        vm.status?.let {
            snack.showSnackbar(it)
            vm.status = null
        }
    }
    // lần trước app bị lỗi tự đóng: báo một lần, cho sao chép lỗi
    var crashed by remember { mutableStateOf(CrashGuard.takeUnseen(ctx)) }
    if (crashed) AlertDialog(
        onDismissRequest = { crashed = false },
        title = { Text("Lần trước app bị lỗi") },
        text = { Text("App đã tự ghi lại lỗi. Bấm \"Sao chép lỗi\" rồi dán vào tin nhắn để gửi đi. Xem lại lúc khác trong Cài đặt, mục Nhật ký lỗi.") },
        confirmButton = { TextButton(onClick = { CrashGuard.copy(ctx); vm.status = "Đã sao chép lỗi"; crashed = false }) { Text("Sao chép lỗi") } },
        dismissButton = { TextButton(onClick = { crashed = false }) { Text("Bỏ qua") } }
    )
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
    BackHandler(enabled = vm.mainTab != TAB_HOME && !(vm.mainTab == TAB_LIBRARY && vm.libSub != null)) { vm.goBack() }
    // nhạc nền theo danh sách nhạc mới nhất (vừa thêm bài vào playlist, vừa tải bài)
    LaunchedEffect(vm.library, vm.playlists, vm.favorites) { if (AmbientMusic.on && vm.library.isNotEmpty()) AmbientMusic.refresh(ambientSongs(vm, AmbientMusic.source)) }

    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    // có màn hình phủ kín bên trên: dòng nhắn phải hiện trên màn hình đó, không nằm khuất phía dưới
    val video = vm.videoItem != null && !vm.videoMinimized
    val covered = vm.showSearch || showNow || vm.carMode || vm.showKaraoke || video
    val tv = TvMode.on
    Box(Modifier.fillMaxSize().background(cs.background)) {
        // hình nền vẽ cho màn hình dọc: màn hình ngang và TV chỉ dùng màu và font
        val scene = AppTheme.style.scene
        val conf = androidx.compose.ui.platform.LocalConfiguration.current
        if (scene != null && !tv && conf.screenHeightDp > conf.screenWidthDp)
            SceneBackdrop(scene, if (vm.mainTab == TAB_HOME) Color.Transparent else cs.background.copy(alpha = 0.88f))
        val items = listOf(
            Triple("Trang chủ", Icons.Rounded.Home, TAB_HOME),
            Triple("Thư viện", Icons.Rounded.LibraryMusic, TAB_LIBRARY),
            Triple("Karaoke", Icons.Rounded.Mic, TAB_KARAOKE),
            Triple("YouTube", Icons.Rounded.SmartDisplay, TAB_YOUTUBE),
            Triple("Cài đặt", Icons.Rounded.Settings, TAB_SETTINGS),
        )
        fun openTab(idx: Int) { if (vm.mainTab == idx && idx == TAB_LIBRARY) vm.libSub = null; vm.mainTab = idx }
        val screen: @Composable () -> Unit = {
            when (vm.mainTab) {
                TAB_HOME -> if (tv) HomeScreen(vm, granted) { launcher.launch(perms) } else HubScreen(vm) { showNow = true }
                TAB_MUSIC -> HomeScreen(vm, granted) { launcher.launch(perms) }
                TAB_STORY -> TruyenScreen(vm)
                TAB_LIBRARY -> LibraryScreen(vm, granted) { launcher.launch(perms) }
                TAB_KARAOKE -> KaraokeTab(vm, granted) { launcher.launch(perms) }
                TAB_YOUTUBE -> YouTubeScreen(vm)
                else -> SettingsScreen(vm)
            }
        }
        if (tv) TvFocusArea(!covered, Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
                TvRail(items, vm.mainTab) { openTab(it) }
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    // đang ở phần chỉ có trên điện thoại mà bật giao diện TV: về Trang chủ
                    if (vm.mainTab == TAB_MUSIC || vm.mainTab == TAB_STORY) androidx.compose.runtime.SideEffect { vm.mainTab = TAB_HOME }
                    else Box(Modifier.weight(1f)) { screen() }
                    MiniPlayer(vm) { showNow = true }
                }
            }
        } else Scaffold(
            containerColor = Color.Transparent,
            contentColor = cs.onBackground,
            snackbarHost = { if (!covered && !noticeTop) SnackbarHost(snack) },
            bottomBar = {
                // Trang chủ đã có khu đang phát, trang đọc có thanh nghe riêng
                if (vm.mainTab != TAB_HOME && !(vm.mainTab == TAB_STORY && Truyen.readerOpen))
                    Box(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, cs.background))).navigationBarsPadding()) { MiniPlayer(vm) { showNow = true } }
            }
        ) { pad ->
            // Trang chủ và trang đọc tự tô nền tới sát mép màn hình
            val bottom = if (vm.mainTab == TAB_STORY && Truyen.readerOpen) 0.dp else pad.calculateBottomPadding()
            Box(
                Modifier.padding(bottom = bottom).consumeWindowInsets(androidx.compose.foundation.layout.PaddingValues(bottom = bottom))
                    .then(if (vm.mainTab == TAB_HOME || vm.mainTab == TAB_STORY) Modifier else Modifier.statusBarsPadding())
            ) { screen() }
        }
        if (vm.showSearch) Cover(!showNow && !video && !vm.carMode && !vm.showKaraoke) { GlobalSearchScreen(vm) { vm.showSearch = false } }
        if (showNow) {
            BackHandler { showNow = false }
            Cover(!video && !vm.carMode && !vm.showKaraoke) { NowPlayingScreen(vm) { showNow = false } }
        }
        vm.videoItem?.let { v ->
            if (vm.videoMinimized) {
                MiniVideo(
                    vm, v,
                    Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 12.dp, bottom = if (tv) (if (vm.current != null) 190.dp else 96.dp) else if (vm.current != null || Truyen.active) 96.dp else 16.dp)
                )
            } else {
                Cover(!vm.carMode && !vm.showKaraoke) { VideoScreen(vm, v) }
            }
        }
        if (vm.showAmbient) AmbientSheet(vm) { vm.showAmbient = false }
        if (vm.carMode) Cover(!vm.showKaraoke) { CarModeScreen(vm) { vm.carMode = false } }
        if (vm.showKaraoke) Cover(true) { KaraokeScreen(vm) { vm.exitKaraoke() } }
        if (covered || tv || noticeTop) SnackbarHost(snack, Modifier.align(androidx.compose.ui.Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp))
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
