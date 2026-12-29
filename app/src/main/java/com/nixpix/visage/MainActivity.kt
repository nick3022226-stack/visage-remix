package com.nixpix.visage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted -> vm.onNotificationPermissionResult(granted) }

                LaunchedEffect(Unit) {
                    activeViewModel = vm
                    vm.permissionRequester = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                    vm.notificationPermissionRequester = {
                        if (Build.VERSION.SDK_INT >= 33) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    vm.exactAlarmAccessRequester = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                        }
                    }
                    vm.refreshScheduleAlarms()
                    vm.onAppForegrounded()
                }
                DisposableEffect(Unit) {
                    onDispose {
                        vm.permissionRequester = null
                        vm.notificationPermissionRequester = null
                        vm.exactAlarmAccessRequester = null
                        if (activeViewModel === vm) activeViewModel = null
                    }
                }

                var pendingCameraFile by remember { mutableStateOf<File?>(null) }
                val cameraLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.TakePicture()
                ) { success ->
                    val capturedFile = pendingCameraFile
                    pendingCameraFile = null
                    vm.onCameraResult(capturedFile, success)
                }

                val hasCamera = remember {
                    context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
                }

                VisageScreen(
                    vm = vm,
                    onTakePhoto = {
                        if (!hasCamera) {
                            vm.onImageError("No camera was found on this phone, so I couldn't open my vision camera.")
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
                                vm.onImageError("The vision camera couldn't start. Please try again.")
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        activeViewModel?.onAppForegrounded()
        activeViewModel?.refreshScheduleAlarms()
        val manager = sensorManager ?: return
        val sensor = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
            ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        shakeDetector.reset()
        manager.registerListener(shakeListener, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    override fun onPause() {
        activeViewModel?.onAppBackgrounded()
        sensorManager?.unregisterListener(shakeListener)
        shakeDetector.reset()
        super.onPause()
    }
}
