package com.rk.terminal.ui.screens.terminal

import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.util.DisplayMetrics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import android.net.Uri
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.media.MediaPlayer
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.rk.components.compose.preferences.base.PreferenceGroup
import com.rk.libcommons.child
import com.rk.resources.strings
import com.rk.terminal.ui.activities.terminal.MainActivity
import com.rk.terminal.ui.activities.terminal.MainViewModel
import com.rk.terminal.ui.components.SetStatusBarTextColor
import com.rk.terminal.ui.screens.downloader.DistroSetupScreen
import com.rk.terminal.ui.screens.settings.SettingsCard
import com.rk.terminal.core.WorkingMode
import com.rk.terminal.rootfs.Distro
import com.rk.terminal.rootfs.Rootfs
import com.rk.terminal.ui.screens.terminal.virtualkeys.VirtualKeysListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(
    mainActivity: MainActivity,
    navController: NavController,
    mainViewModel: MainViewModel = viewModel(mainActivity),
    terminalViewModel: TerminalViewModel = viewModel(mainActivity)
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDarkActive = if (mainViewModel.followSystemTheme) systemDark else mainViewModel.isDarkMode
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val configuration = LocalConfiguration.current
    val drawerWidth = (configuration.screenWidthDp * 0.84).dp
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDistro by remember { mutableStateOf<Distro?>(null) }

    val sessionBinder = mainViewModel.sessionBinder

    val pending = pendingDistro
    if (pending != null && sessionBinder != null) {
        DistroSetupScreen(
            distro = pending,
            onCancel = { pendingDistro = null },
            onComplete = {
                pendingDistro = null
                val terminal = terminalViewModel.terminalView ?: return@DistroSetupScreen
                val client = TerminalBackEnd(terminal, mainActivity)
                val sessionId = generateUniqueSessionId(sessionBinder.getService().sessionList.keys.toList())
                sessionBinder.createSession(sessionId, client, pending.workingMode)
                terminalViewModel.changeSession(context, sessionBinder, sessionId)
            }
        )
        return
    }

    LaunchedEffect(isDarkActive) {
        withContext(Dispatchers.IO) {
            if (context.filesDir.child("background.mp4").exists()) {
                terminalViewModel.videoBackground = true
                TerminalUtils.hasCustomBackground.value = true
            } else if (context.filesDir.child("background").exists().not()) {
                terminalViewModel.videoBackground = false
                TerminalUtils.darkText.value = !isDarkActive
                TerminalUtils.hasCustomBackground.value = false
            } else {
                TerminalUtils.hasCustomBackground.value = true
                if (terminalViewModel.bitmap == null) {
                    decodeBackground(context.filesDir.child("background"), context.resources.displayMetrics)?.asImageBitmap()?.let {
                        terminalViewModel.bitmap = it
                    }
                }
            }
        }
    }
    terminalViewModel.virtualKeysView?.apply {
        virtualKeysViewClient = terminalViewModel.terminalView?.mTermSession?.let { VirtualKeysListener(it) }
        buttonTextColor = TerminalUtils.getViewColor()
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    val isDarkIcons = if (drawerState.isClosed) TerminalUtils.darkText.value else !isDarkActive
    SetStatusBarTextColor(isDarkIcons = isDarkIcons)

    if (showAddDialog && sessionBinder != null) {
        AddSessionDialog(
            onDismiss = { showAddDialog = false },
            onCreateSession = { mode ->
                val distro = Distro.fromWorkingMode(mode)
                if (distro != null && !Rootfs.isDistroInstalled(context, distro)) {
                    showAddDialog = false
                    pendingDistro = distro
                    return@AddSessionDialog
                }
                val sessionId = generateUniqueSessionId(sessionBinder.getService().sessionList.keys.toList())
                val terminal = terminalViewModel.terminalView ?: return@AddSessionDialog
                val client = TerminalBackEnd(terminal, mainActivity)
                sessionBinder.createSession(sessionId, client, mode)
                terminalViewModel.changeSession(context, sessionBinder, sessionId)
                showAddDialog = false
            },
            onCreateCustomSession = { custom ->
                val terminal = terminalViewModel.terminalView ?: return@AddSessionDialog
                val client = TerminalBackEnd(terminal, mainActivity)
                val pendingCommand = MkSession.buildCustomPendingCommand(context, custom)
                sessionBinder.createSession(custom.name, client, WorkingMode.ALPINE, pendingCommand)
                terminalViewModel.changeSession(context, sessionBinder, custom.name)
                showAddDialog = false
            }
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen || !terminalViewModel.showToolbar,
        drawerContent = {
            TerminalDrawer(
                drawerWidth = drawerWidth,
                sessionBinder = sessionBinder,
                navController = navController,
                onAddSession = { showAddDialog = true },
                onSessionSelected = { id ->
                    sessionBinder?.let { terminalViewModel.changeSession(context, it, id) }
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BackgroundImage(terminalViewModel)

            Column(modifier = Modifier.fillMaxSize()) {
                if (terminalViewModel.showToolbar) {
                    TerminalTopBar(
                        sessionBinder = sessionBinder,
                        onMenuClick = { scope.launch { drawerState.open() } },
                        onAddClick = { showAddDialog = true },
                        color = TerminalUtils.getComposeColor()
                    )
                }

                val density = LocalDensity.current
                val topPadding = if (terminalViewModel.showToolbar) 0.dp else {
                    with(density) { TopAppBarDefaults.windowInsets.getTop(this).toDp() }
                }

                if (sessionBinder != null) {
                    TerminalViewLayout(
                        viewModel = terminalViewModel,
                        mainActivity = mainActivity,
                        sessionBinder = sessionBinder,
                        modifier = Modifier
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(top = topPadding)
                            .weight(1f)
                    )
                }
            }
        }
    }
}

private fun decodeBackground(file: java.io.File, metrics: DisplayMetrics): android.graphics.Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val targetWidth = max(1, metrics.widthPixels)
    val targetHeight = max(1, metrics.heightPixels)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth &&
        bounds.outHeight / (sample * 2) >= targetHeight
    ) sample *= 2
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = max(1, sample) }
    )
}

@Composable
private fun BackgroundImage(viewModel: TerminalViewModel) {
    val context = LocalContext.current
    if (viewModel.videoBackground) {
        val videoFile = context.filesDir.child("background.mp4")
        AndroidView(
            modifier = Modifier.fillMaxSize().alpha(viewModel.wallAlpha),
            factory = { ctx ->
                FitCenterVideoTextureView(ctx).apply {
                    setVideoFile(videoFile)
                }
            },
            update = { video -> video.resumePlayback() },
            onRelease = { video -> video.releasePlayback() }
        )
    } else {
        viewModel.bitmap?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(viewModel.wallAlpha)
                    .let {
                        if (viewModel.backgroundBlur > 0f) it.blur(viewModel.backgroundBlur.dp) else it
                    }
                    .zIndex(-1f)
            )
        }
    }
}

/**
 * TextureView-backed video surface that always fits the complete source frame inside its measured bounds.
 * Unlike VideoView, this does not allow the source aspect ratio to shrink the background view.
 */
private class CenterCropVideoTextureView(context: android.content.Context) : TextureView(context),
    TextureView.SurfaceTextureListener {

    private var mediaPlayer: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private var videoWidth = 0
    private var videoHeight = 0
    private var prepared = false
    private var sourceFile: java.io.File? = null

    init {
        surfaceTextureListener = this
        isOpaque = false
    }

    fun setVideoFile(file: java.io.File) {
        sourceFile = file
        if (isAvailable) surfaceTexture?.let(::startPlayer)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        sourceFile?.let { startPlayer(surface) }
    }

    private fun startPlayer(texture: SurfaceTexture) {
        if (mediaPlayer != null) return
        val file = sourceFile ?: return
        if (!file.isFile || file.length() == 0L) return

        val output = Surface(texture)
        videoSurface = output
        val player = MediaPlayer()
        mediaPlayer = player
        try {
            player.setSurface(output)
            player.setDataSource(file.absolutePath)
            player.isLooping = true
            player.setVolume(0f, 0f)
            player.setOnVideoSizeChangedListener { _, width, height ->
                videoWidth = width
                videoHeight = height
                updateFitCenter()
            }
            player.setOnPreparedListener {
                prepared = true
                updateFitCenter()
                if (isAttachedToWindow) player.start()
            }
            player.setOnErrorListener { _, _, _ ->
                prepared = false
                true
            }
            player.prepareAsync()
        } catch (_: Exception) {
            releasePlayback()
        }
    }

    private fun updateFitCenter() {
        if (videoWidth <= 0 || videoHeight <= 0 || width <= 0 || height <= 0) return
        // Preserve the complete source frame and its aspect ratio; never stretch or crop.
        val scale = min(width.toFloat() / videoWidth, height.toFloat() / videoHeight)
        val scaledWidth = videoWidth * scale
        val scaledHeight = videoHeight * scale
        val transform = Matrix().apply {
            setScale(scale, scale)
            postTranslate((width - scaledWidth) / 2f, (height - scaledHeight) / 2f)
        }
        setTransform(transform)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateCenterCrop()
    }

    fun resumePlayback() {
        if (prepared && isAttachedToWindow) {
            val player = mediaPlayer ?: return
            if (!player.isPlaying) runCatching { player.start() }
        }
    }

    fun releasePlayback() {
        prepared = false
        mediaPlayer?.let { player ->
            runCatching {
                player.setOnPreparedListener(null)
                player.setOnVideoSizeChangedListener(null)
                player.setOnErrorListener(null)
                if (player.isPlaying) player.stop()
            }
            player.release()
        }
        mediaPlayer = null
        videoSurface?.release()
        videoSurface = null
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        updateCenterCrop()
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        releasePlayback()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSessionDialog(
    onDismiss: () -> Unit,
    onCreateSession: (Int) -> Unit,
    onCreateCustomSession: (CustomSession) -> Unit
) {
    val customSessions = remember { CustomSessions.getAll() }
    BasicAlertDialog(onDismissRequest = onDismiss) {
        PreferenceGroup {
            SettingsCard(
                title = { Text("Alpine") },
                description = { Text(stringResource(strings.alpine_desc)) },
                onClick = { onCreateSession(WorkingMode.ALPINE) }
            )
            SettingsCard(
                title = { Text("Wolfi") },
                description = { Text(stringResource(strings.wolfi_desc)) },
                onClick = { onCreateSession(WorkingMode.WOLFI) }
            )
            SettingsCard(
                title = { Text("Debian") },
                description = { Text(stringResource(strings.debian_desc)) },
                onClick = { onCreateSession(WorkingMode.DEBIAN) }
            )
            SettingsCard(
                title = { Text("Void") },
                description = { Text(stringResource(strings.void_desc)) },
                onClick = { onCreateSession(WorkingMode.VOID) }
            )
            SettingsCard(
                title = { Text("Arch Linux ARM") },
                description = { Text("Official AArch64 rootfs · pacman") },
                onClick = { onCreateSession(WorkingMode.ARCH) }
            )
            SettingsCard(
                title = { Text("Android") },
                description = { Text(stringResource(strings.android_desc)) },
                onClick = { onCreateSession(WorkingMode.ANDROID) }
            )
            customSessions.forEach { session ->
                SettingsCard(
                    title = { Text(session.name) },
                    description = { Text(session.shellPath) },
                    onClick = { onCreateCustomSession(session) }
                )
            }
        }
    }
}

private fun generateUniqueSessionId(existingIds: List<String>): String {
    var index = 1
    var newId: String
    do {
        newId = "main$index"
        index++
    } while (newId in existingIds)
    return newId
}
