package com.lipsync.cam60

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lipsync.cam60.model.AppScreen
import com.lipsync.cam60.ui.CameraScreen
import com.lipsync.cam60.ui.HalSettingsScreen
import com.lipsync.cam60.ui.HomeScreen
import com.lipsync.cam60.ui.components.PermissionScreen
import com.lipsync.cam60.ui.theme.LipSyncCamTheme
import com.lipsync.cam60.vm.CameraViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            LipSyncCamTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()

                val multiPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val cam = grants[Manifest.permission.CAMERA]
                        ?: hasPermission(Manifest.permission.CAMERA)
                    val mic = grants[Manifest.permission.RECORD_AUDIO]
                        ?: hasPermission(Manifest.permission.RECORD_AUDIO)
                    val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        grants[Manifest.permission.POST_NOTIFICATIONS]
                            ?: hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                    } else true
                    viewModel.onPermissionsUpdated(cameraGranted = cam, audioGranted = mic, notifGranted = notif)
                }

                LaunchedEffect(Unit) {
                    val cam = hasPermission(Manifest.permission.CAMERA)
                    val mic = hasPermission(Manifest.permission.RECORD_AUDIO)
                    val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        hasPermission(Manifest.permission.POST_NOTIFICATIONS)
                    } else true
                    viewModel.onPermissionsUpdated(cameraGranted = cam, audioGranted = mic, notifGranted = notif)
                }

                BackHandler(enabled = state.currentScreen != AppScreen.HOME) {
                    when (state.currentScreen) {
                        AppScreen.HAL_SETTINGS -> viewModel.navigateBackFromHalSettings()
                        AppScreen.CAMERA -> viewModel.navigateHome()
                        AppScreen.HOME -> Unit
                    }
                }

                when (state.currentScreen) {
                    AppScreen.HOME -> {
                        HomeScreen(
                            state = state,
                            viewModel = viewModel,
                            onRequestAudioPermission = {
                                val perms = mutableListOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.RECORD_AUDIO
                                )
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    perms += Manifest.permission.POST_NOTIFICATIONS
                                }
                                multiPermissionLauncher.launch(perms.toTypedArray())
                            }
                        )
                    }
                    AppScreen.HAL_SETTINGS -> {
                        HalSettingsScreen(
                            state = state,
                            viewModel = viewModel
                        )
                    }
                    AppScreen.CAMERA -> {
                        if (state.hasCameraPermission) {
                            CameraScreen(state = state, viewModel = viewModel)
                        } else {
                            PermissionScreen(
                                onRequestPermissions = {
                                    val perms = mutableListOf(
                                        Manifest.permission.CAMERA,
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        perms += Manifest.permission.POST_NOTIFICATIONS
                                    }
                                    multiPermissionLauncher.launch(perms.toTypedArray())
                                },
                                onRequestCameraOnly = {
                                    multiPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }

    override fun onPause() {
        viewModel.onPause()
        super.onPause()
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}
