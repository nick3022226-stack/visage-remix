package com.nixpix.visage

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nixpix.visage.ui.VisageScreen
import com.nixpix.visage.ui.VisageTheme
import com.nixpix.visage.vm.VisageViewModel
import java.io.File

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            VisageTheme {
                val context = LocalContext.current
                val vm: VisageViewModel = viewModel()

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted -> vm.onMicPermissionResult(granted) }

                LaunchedEffect(Unit) {
                    vm.permissionRequester = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                }
                DisposableEffect(Unit) {
                    onDispose { vm.permissionRequester = null }
                }

                val galleryLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.PickVisualMedia()
                ) { uri -> if (uri != null) vm.onImagePicked(uri) }

                val legacyGalleryLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.GetContent()
                ) { uri -> if (uri != null) vm.onImagePicked(uri) }

                var pendingCameraFile by remember { mutableStateOf<File?>(null) }
                val cameraLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.TakePicture()
                ) { success -> vm.onCameraResult(pendingCameraFile, success) }

                val hasCamera = remember {
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
                }

                VisageScreen(
                    vm = vm,
                    onPickGallery = {
                        try {
                            galleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        } catch (_: Throwable) {
                            try {
                                legacyGalleryLauncher.launch("image/*")
                            } catch (_: Throwable) {
                                vm.onImageError("No gallery app is available on this phone.")
                            }
                        }
                    },
                    onTakePhoto = {
                        if (!hasCamera) {
                            vm.onImageError("No camera was found on this phone. Pick a photo from your gallery instead.")
                        } else {
                            try {
                                val file = vm.newCameraFile()
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                pendingCameraFile = file
                                cameraLauncher.launch(uri)
                            } catch (_: Throwable) {
                                vm.onImageError("The camera couldn't start. Pick a photo from your gallery instead.")
                            }
                        }
                    }
                )
            }
        }
    }
}
