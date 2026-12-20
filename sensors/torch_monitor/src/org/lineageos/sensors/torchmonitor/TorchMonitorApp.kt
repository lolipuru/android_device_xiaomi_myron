/*
 * SPDX-FileCopyrightText: The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sensors.torchmonitor

import android.app.Application
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemProperties
import android.util.Log

class TorchMonitorApp : Application() {

    private lateinit var cameraManager: CameraManager
    private lateinit var handlerThread: HandlerThread

    private val rearFlashCache = HashMap<String, Boolean>()
    private val suppressedIds = HashSet<String>()
    private var lastSuppressed = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (enabled) {
                if (!isRearFlashCamera(cameraId)) return
                suppressedIds.add(cameraId)
            } else {
                suppressedIds.remove(cameraId)
            }
            updateProperty()
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (!isRearFlashCamera(cameraId)) return
            suppressedIds.add(cameraId)
            updateProperty()
        }
    }

    override fun onCreate() {
        super.onCreate()
        cameraManager = getSystemService(CameraManager::class.java)
        SystemProperties.set(TORCH_PROP, "0")

        handlerThread = HandlerThread(TAG).apply { start() }
        cameraManager.registerTorchCallback(torchCallback, Handler(handlerThread.looper))
    }

    private fun isRearFlashCamera(cameraId: String): Boolean {
        rearFlashCache[cameraId]?.let { return it }
        return try {
            val chars = cameraManager.getCameraCharacteristics(cameraId)
            val facing = chars.get(CameraCharacteristics.LENS_FACING)
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val isRearFlash = facing == CameraCharacteristics.LENS_FACING_BACK && hasFlash
            rearFlashCache[cameraId] = isRearFlash
            isRearFlash
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read characteristics for camera $cameraId", e)
            false
        }
    }

    private fun updateProperty() {
        val suppressed = suppressedIds.isNotEmpty()
        if (suppressed == lastSuppressed) return
        lastSuppressed = suppressed
        val value = if (suppressed) "1" else "0"
        if (DEBUG) Log.d(TAG, "$TORCH_PROP -> $value (active=$suppressedIds)")
        SystemProperties.set(TORCH_PROP, value)
    }

    companion object {
        private const val TAG = "SensorsTorchMonitor"
        private const val TORCH_PROP = "system_ext.sensors.torch"
        private val DEBUG = Log.isLoggable(TAG, Log.DEBUG)
    }
}
