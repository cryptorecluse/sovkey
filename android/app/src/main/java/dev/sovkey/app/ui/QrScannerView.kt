package dev.sovkey.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors

@Composable
fun QrScannerBox(
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPerm = granted }

    LaunchedEffect(Unit) {
        if (!hasPerm) permLauncher.launch(Manifest.permission.CAMERA)
    }

    if (!hasPerm) {
        Box(modifier = modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
            Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                Text("Allow Camera")
            }
        }
        return
    }

    val latestCallback by rememberUpdatedState(onQrDetected)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(14.dp)),
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                    // Request crisp HD resolution (~1280x720) so dense QR codes on laptop screens scan reliably
                    val resSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()

                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    var packedBuf = ByteArray(0)

                    analysis.setAnalyzer(executor) { imageProxy ->
                        try {
                            val plane = imageProxy.planes[0]
                            val buffer = plane.buffer
                            val w = imageProxy.width
                            val h = imageProxy.height
                            val rowStride = plane.rowStride

                            // Safely copy Y-plane row-by-row (fixes Android 15 last-row stride mismatch)
                            val needed = w * h
                            if (packedBuf.size != needed) packedBuf = ByteArray(needed)

                            if (rowStride == w && buffer.remaining() >= needed) {
                                buffer.get(packedBuf, 0, needed)
                            } else {
                                val remaining = buffer.remaining()
                                for (row in 0 until h) {
                                    val srcPos = row * rowStride
                                    if (srcPos >= remaining) break
                                    val len = minOf(w, remaining - srcPos)
                                    buffer.position(srcPos)
                                    buffer.get(packedBuf, row * w, len)
                                }
                            }

                            val source = PlanarYUVLuminanceSource(packedBuf, w, h, 0, 0, w, h, false)
                            val decoded = try {
                                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
                            } catch (_: Exception) {
                                reader.reset()
                                try {
                                    reader.decodeWithState(BinaryBitmap(GlobalHistogramBinarizer(source)))
                                } catch (_: Exception) {
                                    null
                                }
                            }

                            if (decoded != null && !decoded.text.isNullOrBlank()) {
                                previewView.post { latestCallback(decoded.text) }
                            }
                        } catch (_: Exception) {
                            // Ignore transient frame errors
                        } finally {
                            reader.reset()
                            imageProxy.close()
                        }
                    }

                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                } catch (_: Exception) {}
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        }
    )
}
