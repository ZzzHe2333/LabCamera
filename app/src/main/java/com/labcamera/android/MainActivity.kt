package com.labcamera.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.labcamera.android.camera.CaptureCoordinator
import com.labcamera.android.data.SettingsRepository
import com.labcamera.android.ui.CameraScreen
import com.labcamera.android.ui.LabTheme

class MainActivity : ComponentActivity() {
    private var granted by mutableStateOf(false)
    private var permissionRequested by mutableStateOf(false)
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
    }
    private var shutter: (() -> Boolean)? = null
    private val handledVolumeKeys = mutableSetOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        granted = hasCameraPermission()
        permissionRequested = savedInstanceState?.getBoolean("permissionRequested") ?: false
        val repository = SettingsRepository(this)
        setContent {
            LabTheme {
                CameraScreen(
                    permissionGranted = granted,
                    permissionRequested = permissionRequested,
                    onRequestPermission = {
                        permissionRequested = true
                        askCamera.launch(Manifest.permission.CAMERA)
                    },
                    repository = repository,
                    capture = coordinator(applicationContext),
                    registerShutter = { shutter = it }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        granted = hasCameraPermission()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("permissionRequested", permissionRequested)
        super.onSaveInstanceState(outState)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (volume && shutter != null && granted) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && shutter?.invoke() == true) {
                handledVolumeKeys.add(event.keyCode)
                return true
            }
            if (event.action == KeyEvent.ACTION_DOWN && event.keyCode in handledVolumeKeys) return true
        }
        if (volume && event.action == KeyEvent.ACTION_UP && handledVolumeKeys.remove(event.keyCode)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun hasCameraPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    companion object {
        @Volatile private var instance: CaptureCoordinator? = null
        private fun coordinator(context: Context): CaptureCoordinator =
            instance ?: synchronized(this) { instance ?: CaptureCoordinator(context).also { instance = it } }
    }
}
