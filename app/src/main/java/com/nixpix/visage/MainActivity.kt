package com.nixpix.visage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.os.SystemClock
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import com.nixpix.visage.util.PhoneShakeDetector
import com.nixpix.visage.vm.VisageViewModel
import java.io.File

class MainActivity : ComponentActivity() {
    private val shakeDetector = PhoneShakeDetector()
    private var sensorManager: SensorManager? = null
    private var activeViewModel: VisageViewModel? = null

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (shakeDetector.onAcceleration(
                    event.values[0], event.values[1], event.values[2], SystemClock.elapsedRealtime()
                )) {
                activeViewModel?.onPhoneShaken()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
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
                    activeViewModel = vm
                    vm.permissionRequester = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                }
                DisposableEffect(Unit) {
                    onDispose {
                        vm.permissionRequester = null
                        if (activeViewModel === vm) activeViewModel = null
                    }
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

    override fun onResume() {
        super.onResume()
        val manager = sensorManager ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        shakeDetector.reset()
        manager.registerListener(shakeListener, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    override fun onPause() {
        sensorManager?.unregisterListener(shakeListener)
        shakeDetector.reset()
        super.onPause()
    }
}
