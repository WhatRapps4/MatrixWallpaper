package com.example.matrixwallpaper

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.*
import android.net.Uri
import android.os.BatteryManager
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// 1. MAIN ACTIVITY & LIVE SETTINGS SCREEN WITH REAL-TIME PREVIEW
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

    // User Config State
    var hue by remember { mutableFloatStateOf(prefs.getFloat("hue", 120f)) }
    var brightness by remember { mutableFloatStateOf(prefs.getFloat("brightness", 1.0f)) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity", 0.85f)) }
    var blendMode by remember { mutableStateOf(prefs.getString("blend_mode", "MULTIPLY") ?: "MULTIPLY") }
    var fontSizeVal by remember { mutableFloatStateOf(prefs.getFloat("font_size", 36f)) }
    var densityVal by remember { mutableFloatStateOf(prefs.getFloat("density", 0.70f)) }
    var batteryColorShift by remember { mutableStateOf(prefs.getBoolean("battery_shift", false)) }

    // Live Battery Level
    var currentBatteryPct by remember { mutableFloatStateOf(100f) }
    DisposableEffect(batteryColorShift) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) {
                    currentBatteryPct = (level.toFloat() / scale.toFloat()) * 100f
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        context.registerReceiver(receiver, filter)
        onDispose {
            context.unregisterReceiver(receiver)
        }
    }

    // Effective Hue: Shifts from 120° (Green) down to 0° (Dark Red) if battery mode is enabled
    val effectiveHue = if (batteryColorShift) {
        (currentBatteryPct.coerceIn(1f, 100f) / 100f) * 120f
    } else {
        hue
    }

    var photoSelected by remember { mutableStateOf(File(context.filesDir, "user_photo.jpg").exists()) }
    var photoReloadTrigger by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            saveUriToInternalStorage(context, it)
            photoSelected = true
            photoReloadTrigger = System.currentTimeMillis()
            prefs.edit().putLong("photo_updated", photoReloadTrigger).apply()
        }
    }

    val blendOptions = listOf(
        "MULTIPLY" to "Code takes Photo Likeness (Best Silhouette)",
        "SCREEN" to "Soft Glow Overlay",
        "OVERLAY" to "High-Contrast Construct",
        "ADD" to "Neon Cyber Highlight",
        "SRC_ATOP" to "Strict Photo Mask"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // --- REAL-TIME LIVE PREVIEW BACKGROUND ---
        LiveWallpaperPreviewSurface(
            context = context,
            photoReloadTrigger = photoReloadTrigger,
            hue = effectiveHue,
            brightness = brightness,
            opacity = opacity,
            blendMode = blendMode,
            fontSize = fontSizeVal,
            density = densityVal,
            modifier = Modifier.fillMaxSize()
        )

        // Semi-transparent scrim so controls remain easily readable over the live preview
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
        )

        // --- SETTINGS OVERLAY CONTROLS ---
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .systemBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "MATRIX WALLPAPER ENGINE",
                color = Color(0xFF00FF41),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            // 1. Photo Picker
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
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
                        Text(if (photoSelected) "Change Photo" else "Pick Photo from Gallery", color = Color.Black)
                    }
                }
            }

            // 2. Text Density & Font Size
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("2. Text Size & Rain Density", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text("Character Size: ${fontSizeVal.toInt()} px", color = Color.LightGray, fontSize = 13.sp)
                    Slider(
                        value = fontSizeVal,
                        onValueChange = {
                            fontSizeVal = it
                            prefs.edit().putFloat("font_size", it).apply()
                        },
                        valueRange = 18f..64f
                    )

                    Text("Stream Density: ${(densityVal * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
                    Slider(
                        value = densityVal,
                        onValueChange = {
                            densityVal = it
                            prefs.edit().putFloat("density", it).apply()
                        },
                        valueRange = 0.20f..1.0f
                    )
                }
            }

            // 3. Battery-Level Adaptive Color
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("3. Battery-Adaptive Color Shift", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Green at 100% → Dark Red at 1% (${currentBatteryPct.toInt()}% current)",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = batteryColorShift,
                            onCheckedChange = {
                                batteryColorShift = it
                                prefs.edit().putBoolean("battery_shift", it).apply()
                            }
                        )
                    }
                }
            }

            // 4. Color, Brightness & Opacity
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("4. Color & Photo Blending", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (!batteryColorShift) {
                        Text("Base Glyph Hue: ${hue.toInt()}°", color = Color.LightGray, fontSize = 13.sp)
                        Slider(
                            value = hue,
                            onValueChange = {
                                hue = it
                                prefs.edit().putFloat("hue", it).apply()
                            },
                            valueRange = 0f..360f
                        )
                    }

                    Text("Brightness: ${(brightness * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
                    Slider(
                        value = brightness,
                        onValueChange = {
                            brightness = it
                            prefs.edit().putFloat("brightness", it).apply()
                        },
                        valueRange = 0.2f..2.0f
                    )

                    Text("Photo Blend Opacity: ${(opacity * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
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

            // 5. Blending Modes
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("5. Blending Mode", color = Color.White, fontWeight = FontWeight.SemiBold)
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
                                Text(text = mode, color = Color(0xFF00FF41), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(text = description, color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Activate Button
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
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text("APPLY LIVE WALLPAPER", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ============================================================================
// 2. REAL-TIME PREVIEW COMPOSABLE
// ============================================================================

@Composable
fun LiveWallpaperPreviewSurface(
    context: Context,
    photoReloadTrigger: Long,
    hue: Float,
    brightness: Float,
    opacity: Float,
    blendMode: String,
    fontSize: Float,
    density: Float,
    modifier: Modifier = Modifier
) {
    var rawPhoto by remember(photoReloadTrigger) {
        val file = File(context.filesDir, "user_photo.jpg")
        mutableStateOf(if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null)
    }

    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(33L) // ~30 FPS
            tick++
        }
    }

    val matrixChars = remember {
        "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    }

    var columns by remember { mutableIntStateOf(0) }
    var drops by remember { mutableStateOf(intArrayOf()) }
    var speeds by remember { mutableStateOf(intArrayOf()) }
    var activeColumns by remember { mutableStateOf(booleanArrayOf()) }

    Canvas(modifier = modifier) {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)

        val colCount = (size.width / fontSize).toInt().coerceAtLeast(1)
        if (columns != colCount || drops.size != colCount) {
            columns = colCount
            drops = IntArray(columns) { Random.nextInt(-40, 0) }
            speeds = IntArray(columns) { Random.nextInt(1, 3) }
            activeColumns = BooleanArray(columns) { Random.nextFloat() <= density }
        }

        drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas

            // 1. Black Background
            native.drawColor(android.graphics.Color.BLACK)

            // 2. Draw Falling Text Streams
            val primaryColor = android.graphics.Color.HSVToColor(
                floatArrayOf(hue, 1.0f, brightness.coerceIn(0f, 1f))
            )
            val headColor = android.graphics.Color.HSVToColor(
                floatArrayOf(hue, 0.25f, (brightness * 1.25f).coerceIn(0f, 1f))
            )

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSize
                typeface = Typeface.MONOSPACE
                isFakeBoldText = true
                color = primaryColor
                setShadowLayer(8f, 0f, 0f, primaryColor)
            }

            val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = fontSize
                typeface = Typeface.MONOSPACE
                isFakeBoldText = true
                color = headColor
                setShadowLayer(14f, 0f, 0f, headColor)
            }

            val saveId = native.saveLayer(0f, 0f, size.width, size.height, null)

            for (i in 0 until columns) {
                if (!activeColumns[i]) continue

                val x = i * fontSize
                val y = drops[i] * fontSize

                val char = matrixChars[Random.nextInt(matrixChars.length)].toString()
                native.drawText(char, x, y, headPaint)

                val trailChar = matrixChars[Random.nextInt(matrixChars.length)].toString()
                native.drawText(trailChar, x, y - fontSize, textPaint)

                if (y > size.height && Random.nextFloat() > 0.95f) {
                    drops[i] = 0
                    activeColumns[i] = Random.nextFloat() <= density
                }
                drops[i] += speeds[i]
            }

            // 3. Composite Photo Using Selected Blending Mode
            rawPhoto?.let { photo ->
                val scaledPhoto = ThumbnailUtilsCompat.centerCrop(photo, w, h)
                val pdMode = when (blendMode) {
                    "SCREEN" -> PorterDuff.Mode.SCREEN
                    "OVERLAY" -> PorterDuff.Mode.OVERLAY
                    "ADD" -> PorterDuff.Mode.ADD
                    "SRC_ATOP" -> PorterDuff.Mode.SRC_ATOP
                    else -> PorterDuff.Mode.MULTIPLY
                }

                val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(pdMode)
                    alpha = (opacity * 255).toInt().coerceIn(0, 255)
                    colorFilter = createBrightnessAndHueFilter(brightness, hue)
                }

                if (pdMode == PorterDuff.Mode.SCREEN || pdMode == PorterDuff.Mode.ADD) {
                    val basePaint = Paint().apply {
                        alpha = (opacity * 100).toInt()
                        colorFilter = photoPaint.colorFilter
                    }
                    native.drawBitmap(scaledPhoto, 0f, 0f, basePaint)
                }
                native.drawBitmap(scaledPhoto, 0f, 0f, photoPaint)
            }

            native.restoreToCount(saveId)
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
// 3. LIVE WALLPAPER SERVICE ENGINE
// ============================================================================

class MatrixWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = MatrixEngine()

    inner class MatrixEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs: SharedPreferences = getSharedPreferences("matrix_prefs", Context.MODE_PRIVATE)

        private var isVisible = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        private var fontSize = 36f
        private var density = 0.70f
        private var columns = 0
        private var drops = IntArray(0)
        private var speeds = IntArray(0)
        private var activeCols = BooleanArray(0)

        private val matrixChars = "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

        private var hue = 120f
        private var brightness = 1.0f
        private var opacity = 0.85f
        private var blendMode = PorterDuff.Mode.MULTIPLY
        private var batteryShift = false
        private var currentBatteryPct = 100f

        private var rawPhotoBitmap: Bitmap? = null
        private var scaledPhotoBitmap: Bitmap? = null
        private var codeBufferBitmap: Bitmap? = null
        private var codeBufferCanvas: Canvas? = null

        private val trailFadePaint = Paint().apply {
            color = android.graphics.Color.argb(38, 0, 0, 0)
            style = Paint.Style.FILL
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }

        private val headTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }

        private val photoBlendPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) {
                    currentBatteryPct = (level.toFloat() / scale.toFloat()) * 100f
                    if (batteryShift) {
                        updatePaintColors()
                    }
                }
            }
        }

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
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            loadPreferences()
            loadPhotoFromDisk()
        }

        override fun onDestroy() {
            super.onDestroy()
            handler.removeCallbacks(drawRunnable)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: Exception) {}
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
            rebuildGrid()
            rescalePhoto()
        }

        private fun rebuildGrid() {
            if (surfaceWidth <= 0) return
            columns = (surfaceWidth / fontSize).toInt().coerceAtLeast(1)
            drops = IntArray(columns) { Random.nextInt(-50, 0) }
            speeds = IntArray(columns) { Random.nextInt(1, 3) }
            activeCols = BooleanArray(columns) { Random.nextFloat() <= density }

            codeBufferBitmap = Bitmap.createBitmap(surfaceWidth, surfaceHeight, Bitmap.Config.ARGB_8888)
            codeBufferCanvas = Canvas(codeBufferBitmap!!)
            codeBufferCanvas?.drawColor(android.graphics.Color.BLACK)
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (key == "photo_updated") {
                loadPhotoFromDisk()
                rescalePhoto()
            } else {
                val oldSize = fontSize
                val oldDensity = density
                loadPreferences()
                if (oldSize != fontSize || oldDensity != density) {
                    rebuildGrid()
                }
            }
        }

        private fun loadPreferences() {
            hue = prefs.getFloat("hue", 120f)
            brightness = prefs.getFloat("brightness", 1.0f)
            opacity = prefs.getFloat("opacity", 0.85f)
            fontSize = prefs.getFloat("font_size", 36f)
            density = prefs.getFloat("density", 0.70f)
            batteryShift = prefs.getBoolean("battery_shift", false)

            val modeName = prefs.getString("blend_mode", "MULTIPLY") ?: "MULTIPLY"
            blendMode = when (modeName) {
                "SCREEN" -> PorterDuff.Mode.SCREEN
                "OVERLAY" -> PorterDuff.Mode.OVERLAY
                "ADD" -> PorterDuff.Mode.ADD
                "SRC_ATOP" -> PorterDuff.Mode.SRC_ATOP
                else -> PorterDuff.Mode.MULTIPLY
            }

            textPaint.textSize = fontSize
            headTextPaint.textSize = fontSize
            updatePaintColors()
        }

        private fun updatePaintColors() {
            val activeHue = if (batteryShift) {
                (currentBatteryPct.coerceIn(1f, 100f) / 100f) * 120f
            } else {
                hue
            }

            val primaryColor = android.graphics.Color.HSVToColor(
                floatArrayOf(activeHue, 1.0f, brightness.coerceIn(0f, 1f))
            )
            val leadHeadColor = android.graphics.Color.HSVToColor(
                floatArrayOf(activeHue, 0.25f, (brightness * 1.25f).coerceIn(0f, 1f))
            )

            textPaint.color = primaryColor
            textPaint.setShadowLayer(12f, 0f, 0f, primaryColor)

            headTextPaint.color = leadHeadColor
            headTextPaint.setShadowLayer(18f, 0f, 0f, leadHeadColor)

            photoBlendPaint.xfermode = PorterDuffXfermode(blendMode)
            photoBlendPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
            photoBlendPaint.colorFilter = createBrightnessAndHueFilter(brightness, activeHue)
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
                        if (!activeCols[i]) continue

                        val char = matrixChars[Random.nextInt(matrixChars.length)].toString()
                        val x = i * fontSize
                        val y = drops[i] * fontSize

                        codeBufferCanvas!!.drawText(char, x, y, headTextPaint)

                        val trailChar = matrixChars[Random.nextInt(matrixChars.length)].toString()
                        codeBufferCanvas!!.drawText(trailChar, x, y - fontSize, textPaint)

                        if (y > surfaceHeight && Random.nextFloat() > 0.95f) {
                            drops[i] = 0
                            activeCols[i] = Random.nextFloat() <= density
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
    }
}

// ============================================================================
// 4. COLOR FILTER & BITMAP HELPERS
// ============================================================================

fun createBrightnessAndHueFilter(brightnessScale: Float, hueDegrees: Float): ColorMatrixColorFilter {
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
