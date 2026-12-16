package com.example.screen

import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object ScreenShareManager {
    private val _isSharing = MutableStateFlow(false)
    val isSharing: StateFlow<Boolean> = _isSharing

    @Volatile
    var latestJpegBytes: ByteArray? = null
        private set

    @Volatile
    var onFrameCaptured: ((ByteArray) -> Unit)? = null

    fun setSharing(active: Boolean) {
        _isSharing.value = active
        if (!active) {
            latestJpegBytes = null
        }
    }

    fun dispatchCapturedFrame(jpegBytes: ByteArray) {
        latestJpegBytes = jpegBytes
        onFrameCaptured?.invoke(jpegBytes)
    }

    fun startScreenShare(context: Context, resultCode: Int, data: Intent) {
        val serviceIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }
    }

    fun stopScreenShare(context: Context) {
        val stopIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        context.startService(stopIntent)
        setSharing(false)
    }
}
