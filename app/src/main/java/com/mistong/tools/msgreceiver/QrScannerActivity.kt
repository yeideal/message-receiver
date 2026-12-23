/*
 * SPDX-FileCopyrightText: 2026 yeideal
 * SPDX-License-Identifier: Apache-2.0
 */

package com.mistong.tools.msgreceiver

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.EnumMap

class QrScannerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            ReceiverTheme {
                QrScannerScreen(
                    scanningSecret = intent.getBooleanExtra(EXTRA_SECRET, false),
                    onResult = { value ->
                        setResult(
                            Activity.RESULT_OK,
                            Intent().putExtra(EXTRA_QR_RESULT, value),
                        )
                        finish()
                    },
                    onClose = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_SECRET = "scan_secret"
        const val EXTRA_QR_RESULT = "qr_result"
    }
}

@Composable
private fun QrScannerScreen(
    scanningSecret: Boolean,
    onResult: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding(),
    ) {
        if (hasCameraPermission) {
            CameraPreview(onResult = onResult)
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(240.dp)
                    .border(2.dp, Color.White),
            )
            Text(
                text = if (scanningSecret) "将加签密钥二维码放入框内" else "将 Webhook 地址二维码放入框内",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp),
                color = Color.White,
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("需要相机权限才能扫码", color = Color.White)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("授权相机")
                }
            }
        }

        Row(
            Modifier.align(Alignment.TopStart).padding(8.dp).background(Color.Black.copy(alpha = 0.7f),
                androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
            }
            Text(if (scanningSecret) "扫描加签密钥" else "扫描接收地址", color = Color.White,
                style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun CameraPreview(onResult: (String) -> Unit) {
    val context = LocalContext.current
    var scanner by remember { mutableStateOf<CameraQrScanner?>(null) }
    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).also { textureView ->
                scanner = CameraQrScanner(viewContext, textureView, onResult).also { it.start() }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    DisposableEffect(context) {
        onDispose {
            scanner?.stop()
            scanner = null
        }
    }
}

private class CameraQrScanner(
    private val context: Context,
    private val textureView: TextureView,
    private val onResult: (String) -> Unit,
) {
    private val reader = MultiFormatReader().apply {
        setHints(
            EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
                put(DecodeHintType.POSSIBLE_FORMATS, listOf(com.google.zxing.BarcodeFormat.QR_CODE))
            }
        )
    }
    private var cameraDevice: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null
    private var finished = false

    fun start() {
        backgroundThread = HandlerThread("qr-scanner").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
        if (textureView.isAvailable) {
            openCamera()
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                    openCamera()
                }

                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
        }
    }

    fun stop() {
        runCatching { session?.close() }
        runCatching { cameraDevice?.close() }
        runCatching { imageReader?.close() }
        session = null
        cameraDevice = null
        imageReader = null
        backgroundThread?.quitSafely()
        backgroundThread = null
        backgroundHandler = null
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = context.getSystemService(CameraManager::class.java)
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val lensFacing = manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING)
            lensFacing == CameraCharacteristics.LENS_FACING_BACK
        } ?: return
        val previewSize = choosePreviewSize(manager.getCameraCharacteristics(cameraId))
        imageReader = ImageReader.newInstance(
            previewSize.width,
            previewSize.height,
            android.graphics.ImageFormat.YUV_420_888,
            2,
        ).apply {
            setOnImageAvailableListener({ reader ->
                reader.acquireLatestImage()?.use { image -> decode(image) }
            }, backgroundHandler)
        }
        manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                cameraDevice = camera
                createSession(camera, previewSize)
            }

            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
            }

            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
            }
        }, backgroundHandler)
    }

    private fun createSession(camera: CameraDevice, previewSize: Size) {
        val surfaceTexture = textureView.surfaceTexture ?: return
        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(surfaceTexture)
        val decodeSurface = imageReader?.surface ?: return
        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(previewSurface)
            addTarget(decodeSurface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
        }
        // API 24-27 do not have the non-deprecated SessionConfiguration overload.
        @Suppress("DEPRECATION")
        camera.createCaptureSession(
            listOf(previewSurface, decodeSurface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configuredSession: CameraCaptureSession) {
                    session = configuredSession
                    configuredSession.setRepeatingRequest(request.build(), null, backgroundHandler)
                }

                override fun onConfigureFailed(configuredSession: CameraCaptureSession) = Unit
            },
            backgroundHandler,
        )
    }

    private fun decode(image: Image) {
        if (finished) return
        val plane = image.planes.firstOrNull() ?: return
        val width = image.width
        val height = image.height
        val bytes = plane.toTightGrayBytes(width, height)
        val source = PlanarYUVLuminanceSource(
            bytes,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
        try {
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val text = reader.decodeWithState(bitmap).text
            if (!text.isNullOrBlank()) {
                finished = true
                textureView.post { onResult(text.trim()) }
            }
        } catch (_: NotFoundException) {
            reader.reset()
        } catch (_: RuntimeException) {
            reader.reset()
        }
    }

    private fun choosePreviewSize(characteristics: CameraCharacteristics): Size {
        val sizes = characteristics
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(SurfaceTexture::class.java)
            .orEmpty()
        return sizes
            .filter { it.width <= 1280 && it.height <= 720 }
            .maxByOrNull { it.width * it.height }
            ?: sizes.firstOrNull()
            ?: Size(640, 480)
    }
}

private fun Image.Plane.toTightGrayBytes(width: Int, height: Int): ByteArray {
    val buffer = buffer
    val rowStride = rowStride
    val pixelStride = pixelStride
    if (pixelStride == 1 && rowStride == width) {
        val bytes = ByteArray(width * height)
        buffer.rewind()
        buffer.get(bytes)
        return bytes
    }
    val bytes = ByteArray(width * height)
    var outputOffset = 0
    for (row in 0 until height) {
        val rowOffset = row * rowStride
        for (column in 0 until width) {
            bytes[outputOffset++] = buffer.get(rowOffset + column * pixelStride)
        }
    }
    return bytes
}
