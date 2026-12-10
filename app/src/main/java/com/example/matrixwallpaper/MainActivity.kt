package com.example.matrixwallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// 1. CONFIGURATION & UI ACTIVITY (Jetpack Compose)
// ============================================================================

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF00FF41))) {
                WallpaperSettingsScreen()
            }
        }
    }
}

@Composable
fun WallpaperSettingsScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("matrix_prefs", Context.MODE_PRIVATE) }

    var hue by remember { mutableFloatStateOf(prefs.getFloat("hue", 120f)) }
    var brightness by remember { mutableFloatStateOf(prefs.getFloat("brightness", 1.0f)) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity", 0.85f)) }
    var blendMode by remember { mutableStateOf(prefs.getString("blend_mode", "MULTIPLY") ?: "MULTIPLY") }
    var photoSelected by remember { mutableStateOf(File(context.filesDir, "user_photo.jpg").exists()) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            saveUriToInternalStorage(context, it)
            photoSelected = true
            prefs.edit().putLong("photo_updated", System.currentTimeMillis()).apply()
        }
    }

    val blendOptions = listOf(
        "MULTIPLY" to "Code takes Photo Likeness (Best Silhouette)",
        "SCREEN" to "Soft Glow Overlay",
        "OVERLAY" to "High-Contrast Construct",
        "ADD" to "Neon Cyber Highlight",
        "SRC_ATOP" to "Strict Photo Mask"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0A))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "MATRIX PHOTO WALLPAPER",
            color = Color(0xFF00FF41),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        // Photo Picker Section
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF161616))) {
            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                Text("1. Background Photo", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (photoSelected) "Change Selected Photo" else "Pick Photo from Gallery", color = Color.Black)
                }
            }
        }

        // Blending Mode Section
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF161616))) {
            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                Text("2. Photo & Code Blending Mode", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                blendOptions.forEach { (mode, description) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = (blendMode == mode),
                            onClick = {
                                blendMode = mode
                                prefs.edit().putString("blend_mode", mode).apply()
                            }
                        )
                        Column {
                            Text(text = mode, color = Color(0xFF00FF41), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(text = description, color = Color.Gray, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Hue, Brightness, and Opacity Sliders
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF161616))) {
            Column(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
                Text("3. Visual Adjustments", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(12.dp))

                Text("Code & Glow Hue: ${hue.toInt()}°", color = Color.LightGray)
                Slider(
                    value = hue,
                    onValueChange = {
                        hue = it
                        prefs.edit().putFloat("hue", it).apply()
                    },
                    valueRange = 0f..360f
                )

                Text("Photo & Code Brightness: ${(brightness * 100).toInt()}%", color = Color.LightGray)
                Slider(
                    value = brightness,
                    onValueChange = {
                        brightness = it
                        prefs.edit().putFloat("brightness", it).apply()
                    },
                    valueRange = 0.2f..2.0f
                )

                Text("Photo Blend Opacity: ${(opacity * 100).toInt()}%", color = Color.LightGray)
                Slider(
                    value = opacity,
                    onValueChange = {
                        opacity = it
                        prefs.edit().putFloat("opacity", it).apply()
                    },
                    valueRange = 0.1f..1.0f
                )
            }
        }

        Button(
            onClick = {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                    putExtra(
                        WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        ComponentName(context, MatrixWallpaperService::class.java)
                    )
                }
                context.startActivity(intent)
            },
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text("ACTIVATE LIVE WALLPAPER", color = Color.Black, fontWeight = FontWeight.Bold)
        }
    }
}

private fun saveUriToInternalStorage(context: Context, uri: Uri) {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val outFile = File(context.filesDir, "user_photo.jpg")
        FileOutputStream(outFile).use { output ->
            input.copyTo(output)
        }
    }
}

// ============================================================================
// 2. LIVE WALLPAPER SERVICE & RENDERING ENGINE
// ============================================================================

class MatrixWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = MatrixEngine()

    inner class MatrixEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs: SharedPreferences = getSharedPreferences("matrix_prefs", Context.MODE_PRIVATE)

        private var isVisible = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        private val fontSize = 36f
        private var columns = 0
        private var drops = IntArray(0)
        private var speeds = IntArray(0)
        private val matrixChars = "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        private var hue = 120f
        private var brightness = 1.0f
        private var opacity = 0.85f
        private var blendMode = PorterDuff.Mode.MULTIPLY

        private var rawPhotoBitmap: Bitmap? = null
        private var scaledPhotoBitmap: Bitmap? = null
        private var codeBufferBitmap: Bitmap? = null
        private var codeBufferCanvas: Canvas? = null

        private val trailFadePaint = Paint().apply {
            color = android.graphics.Color.argb(38, 0, 0, 0)
            style = Paint.Style.FILL
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }

        private val headTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }

        private val photoBlendPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val drawRunnable = object : Runnable {
            override fun run() {
                drawFrame()
                if (isVisible) {
                    handler.postDelayed(this, 33L)
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder?) {
            super.onCreate(surfaceHolder)
            prefs.registerOnSharedPreferenceChangeListener(this)
            loadPreferences()
            loadPhotoFromDisk()
        }

        override fun onDestroy() {
            super.onDestroy()
            handler.removeCallbacks(drawRunnable)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            isVisible = visible
            if (visible) {
                handler.post(drawRunnable)
            } else {
                handler.removeCallbacks(drawRunnable)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder?, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceWidth = width
            surfaceHeight = height

            columns = (width / fontSize).toInt().coerceAtLeast(1)
            drops = IntArray(columns) { Random.nextInt(-50, 0) }
            speeds = IntArray(columns) { Random.nextInt(1, 3) }

            codeBufferBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            codeBufferCanvas = Canvas(codeBufferBitmap!!)
            codeBufferCanvas?.drawColor(android.graphics.Color.BLACK)

            rescalePhoto()
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (key == "photo_updated") {
                loadPhotoFromDisk()
                rescalePhoto()
            } else {
                loadPreferences()
            }
        }

        private fun loadPreferences() {
            hue = prefs.getFloat("hue", 120f)
            brightness = prefs.getFloat("brightness", 1.0f)
            opacity = prefs.getFloat("opacity", 0.85f)

            val modeName = prefs.getString("blend_mode", "MULTIPLY") ?: "MULTIPLY"
            blendMode = when (modeName) {
                "SCREEN" -> PorterDuff.Mode.SCREEN
                "OVERLAY" -> PorterDuff.Mode.OVERLAY
                "ADD" -> PorterDuff.Mode.ADD
                "SRC_ATOP" -> PorterDuff.Mode.SRC_ATOP
                else -> PorterDuff.Mode.MULTIPLY
            }

            val primaryColor = android.graphics.Color.HSVToColor(
                floatArrayOf(hue, 1.0f, brightness.coerceIn(0f, 1f))
            )
            val leadHeadColor = android.graphics.Color.HSVToColor(
                floatArrayOf(hue, 0.25f, (brightness * 1.2f).coerceIn(0f, 1f))
            )

            textPaint.color = primaryColor
            textPaint.setShadowLayer(12f, 0f, 0f, primaryColor)

            headTextPaint.color = leadHeadColor
            headTextPaint.setShadowLayer(18f, 0f, 0f, leadHeadColor)

            photoBlendPaint.xfermode = PorterDuffXfermode(blendMode)
            photoBlendPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
            photoBlendPaint.colorFilter = createBrightnessAndHueFilter(brightness, hue)
        }

        private fun loadPhotoFromDisk() {
            val file = File(filesDir, "user_photo.jpg")
            if (file.exists()) {
                rawPhotoBitmap = BitmapFactory.decodeFile(file.absolutePath)
            }
        }

        private fun rescalePhoto() {
            val raw = rawPhotoBitmap ?: return
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return
            scaledPhotoBitmap = ThumbnailUtilsCompat.centerCrop(raw, surfaceWidth, surfaceHeight)
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null && codeBufferCanvas != null && codeBufferBitmap != null) {
                    codeBufferCanvas!!.drawRect(
                        0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), trailFadePaint
                    )

                    for (i in 0 until columns) {
                        val char = matrixChars[Random.nextInt(matrixChars.length)].toString()
                        val x = i * fontSize
                        val y = drops[i] * fontSize

                        codeBufferCanvas!!.drawText(char, x, y, headTextPaint)

                        val trailChar = matrixChars[Random.nextInt(matrixChars.length)].toString()
                        codeBufferCanvas!!.drawText(trailChar, x, y - fontSize, textPaint)

                        if (y > surfaceHeight && Random.nextFloat() > 0.96f) {
                            drops[i] = 0
                        }
                        drops[i] += speeds[i]
                    }

                    canvas.drawColor(android.graphics.Color.BLACK)
                    val layerId = canvas.saveLayer(0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), null)

                    canvas.drawBitmap(codeBufferBitmap!!, 0f, 0f, null)

                    scaledPhotoBitmap?.let { photo ->
                        if (blendMode == PorterDuff.Mode.SCREEN || blendMode == PorterDuff.Mode.ADD) {
                            val basePaint = Paint().apply {
                                alpha = (opacity * 110).toInt()
                                colorFilter = photoBlendPaint.colorFilter
                            }
                            canvas.drawBitmap(photo, 0f, 0f, basePaint)
                        }
                        canvas.drawBitmap(photo, 0f, 0f, photoBlendPaint)
                    }

                    canvas.restoreToCount(layerId)
                }
            } finally {
                if (canvas != null) {
                    holder.unlockCanvasAndPost(canvas)
                }
            }
        }

        private fun createBrightnessAndHueFilter(brightnessScale: Float, hueDegrees: Float): ColorMatrixColorFilter {
            val matrix = ColorMatrix()
            matrix.setScale(brightnessScale, brightnessScale, brightnessScale, 1f)

            val rad = Math.toRadians((hueDegrees - 120f).toDouble() * 0.25)
            val cosVal = cos(rad).toFloat()
            val sinVal = sin(rad).toFloat()
            val lumR = 0.213f
            val lumG = 0.715f
            val lumB = 0.072f

            val hueMatrix = ColorMatrix(
                floatArrayOf(
                    lumR + cosVal * (1 - lumR) + sinVal * (-lumR), lumG + cosVal * (-lumG) + sinVal * (-lumG), lumB + cosVal * (-lumB) + sinVal * (1 - lumB), 0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * 0.143f, lumG + cosVal * (1 - lumG) + sinVal * 0.140f, lumB + cosVal * (-lumB) + sinVal * (-0.283f), 0f, 0f,
                    lumR + cosVal * (-lumR) + sinVal * (-(1 - lumR)), lumG + cosVal * (-lumG) + sinVal * lumG, lumB + cosVal * (1 - lumB) + sinVal * lumB, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            matrix.postConcat(hueMatrix)
            return ColorMatrixColorFilter(matrix)
        }
    }
}

object ThumbnailUtilsCompat {
    fun centerCrop(src: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val srcRatio = src.width.toFloat() / src.height.toFloat()
        val targetRatio = targetW.toFloat() / targetH.toFloat()

        var cropW = src.width
        var cropH = src.height
        if (srcRatio > targetRatio) {
            cropW = (src.height * targetRatio).toInt()
        } else {
            cropH = (src.width / targetRatio).toInt()
        }
        val x = (src.width - cropW) / 2
        val y = (src.height - cropH) / 2
        val cropped = Bitmap.createBitmap(src, x.coerceAtLeast(0), y.coerceAtLeast(0), cropW, cropH)
        return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
    }
}
