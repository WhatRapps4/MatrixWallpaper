package com.example.matrixwallpaper

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
// CHARACTER SET DEFINITIONS
// ============================================================================

object CharacterSets {
    const val MATRIX = "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val DIGITS_ONLY = "0123456789"
    const val BINARY = "01"
    const val SHAPES = "★☆✦✧♥♡●○◆◇▲△■□✿•·"
    const val CYBER_RUNES = "λπΩ§⟨⟩→⇄⚡░▒▓≡≈≠±×÷√∞"

    fun getChars(presetKey: String): String {
        return when (presetKey) {
            "DIGITS" -> DIGITS_ONLY
            "BINARY" -> BINARY
            "SHAPES" -> SHAPES
            "RUNES" -> CYBER_RUNES
            else -> MATRIX
        }
    }
}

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

    var hue by remember { mutableFloatStateOf(prefs.getFloat("hue", 120f)) }
    var brightness by remember { mutableFloatStateOf(prefs.getFloat("brightness", 1.0f)) }
    var contrast by remember { mutableFloatStateOf(prefs.getFloat("contrast", 1.0f)) }
    var opacity by remember { mutableFloatStateOf(prefs.getFloat("opacity", 0.85f)) }
    var blendMode by remember { mutableStateOf(prefs.getString("blend_mode", "MULTIPLY") ?: "MULTIPLY") }
    var fontSizeVal by remember { mutableFloatStateOf(prefs.getFloat("font_size", 30f)) }
    var densityVal by remember { mutableFloatStateOf(prefs.getFloat("density", 0.25f)) }
    var charSetKey by remember { mutableStateOf(prefs.getString("char_set", "MATRIX") ?: "MATRIX") }
    var batteryColorShift by remember { mutableStateOf(prefs.getBoolean("battery_shift", false)) }
    var invertColors by remember { mutableStateOf(prefs.getBoolean("invert_colors", false)) }
    var visualEffect by remember { mutableStateOf(prefs.getString("visual_effect", "NONE") ?: "NONE") }

    // Live Battery Level Tracking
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

    val effectiveHue = if (batteryColorShift) {
        (currentBatteryPct.coerceIn(1f, 100f) / 100f) * 120f
    } else {
        hue
    }

    var photoSelected by remember { mutableStateOf(File(context.filesDir, "user_photo.jpg").exists()) }
    var photoReloadTrigger by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Universal Photo Picker: Uses GetContent("image/*") which opens the full system picker,
    // allowing selection from third-party gallery apps (QuickPic, Samsung Gallery, Google Photos),
    // cloud drives, and internal folders without restriction.
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            saveUriToInternalStorage(context, it)
            photoSelected = true
            photoReloadTrigger = System.currentTimeMillis()
            prefs.edit().putLong("photo_updated", photoReloadTrigger).apply()
        }
    }

    val characterStyleOptions = listOf(
        "MATRIX" to "Classic Matrix (Katakana & Latin)",
        "DIGITS" to "Numbers 0–9 (Numeric Cyber Stream)",
        "BINARY" to "Binary Code (0 and 1)",
        "SHAPES" to "Shapes & Stars (★, ♥, ●, ✦, Dots)",
        "RUNES" to "Cyber Runes & Symbols (λ, Ω, ⚡, ░)"
    )

    val blendOptions = listOf(
        "MULTIPLY" to "Code takes Photo Likeness (Dense Character Portrait)",
        "SCREEN" to "Soft Luminous Overlay",
        "OVERLAY" to "High-Contrast Construct",
        "ADD" to "Neon Cyber Highlight",
        "SRC_ATOP" to "Strict Rain Mask"
    )

    val visualEffects = listOf(
        "NONE" to "Normal (Color Tones)",
        "MONOCHROME" to "Construct B&W (Code illuminates black/white portrait)",
        "SOLARIZE" to "Cyberpunk High-Gain (Vibrant metallic edge glow)",
        "SEPIA" to "Amber Vintage CRT Terminal"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // --- REAL-TIME LIVE PREVIEW BACKGROUND ---
        LiveWallpaperPreviewSurface(
            context = context,
            photoReloadTrigger = photoReloadTrigger,
            hue = effectiveHue,
            brightness = brightness,
            contrast = contrast,
            opacity = opacity,
            invertColors = invertColors,
            visualEffect = visualEffect,
            blendMode = blendMode,
            fontSize = fontSizeVal,
            density = densityVal,
            charSetKey = charSetKey,
            modifier = Modifier.fillMaxSize()
        )

        // Semi-transparent scrim so controls remain readable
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

            // 1. Photo Picker (Full Gallery & System Access)
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("1. Background Photo", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Opens all galleries, Google Photos, SD cards, and file managers",
                        color = Color.Gray,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            photoPickerLauncher.launch("image/*")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (photoSelected) "Change Photo (Choose Any Gallery)" else "Pick Photo from Any Gallery", color = Color.Black)
                    }
                }
            }

            // 2. Character Set & Style Selection
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("2. Character & Font Style", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    characterStyleOptions.forEach { (key, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = (charSetKey == key),
                                onClick = {
                                    charSetKey = key
                                    prefs.edit().putString("char_set", key).apply()
                                }
                            )
                            Column {
                                Text(text = key, color = Color(0xFF00FF41), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(text = label, color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // 3. Text Density & Font Size
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("3. Text Size & Rain Density", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text("Character Size: ${fontSizeVal.toInt()} px", color = Color.LightGray, fontSize = 13.sp)
                    Slider(
                        value = fontSizeVal,
                        onValueChange = {
                            fontSizeVal = it
                            prefs.edit().putFloat("font_size", it).apply()
                        },
                        valueRange = 16f..56f
                    )

                    val coverageLabel = when {
                        densityVal >= 0.75f -> "Extreme Digital Construct (Full Saturation & Infinite Rain)"
                        densityVal >= 0.45f -> "High Density Construct (Deep Image Structuring)"
                        densityVal >= 0.20f -> "Balanced Classic Rain (Baseline Coverage at 25%)"
                        else -> "Minimal Sparse Streams"
                    }

                    Text("Stream Density & Screen Coverage: ${(densityVal * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
                    Text(coverageLabel, color = Color(0xFF00FF41), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Slider(
                        value = densityVal,
                        onValueChange = {
                            densityVal = it
                            prefs.edit().putFloat("density", it).apply()
                        },
                        valueRange = 0.05f..1.0f
                    )
                }
            }

            // 4. Image Contrast, Invert & Special FX
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("4. Image Effects & Inversion", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Invert Photo Colors", color = Color.White, fontSize = 14.sp)
                            Text("Turns bright backgrounds dark & dark subjects luminous", color = Color.Gray, fontSize = 11.sp)
                        }
                        Switch(
                            checked = invertColors,
                            onCheckedChange = {
                                invertColors = it
                                prefs.edit().putBoolean("invert_colors", it).apply()
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("Image Contrast: ${(contrast * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
                    Slider(
                        value = contrast,
                        onValueChange = {
                            contrast = it
                            prefs.edit().putFloat("contrast", it).apply()
                        },
                        valueRange = 0.5f..2.5f
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Special Visual Styles:", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    visualEffects.forEach { (effKey, desc) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = (visualEffect == effKey),
                                onClick = {
                                    visualEffect = effKey
                                    prefs.edit().putString("visual_effect", effKey).apply()
                                }
                            )
                            Column {
                                Text(text = effKey, color = Color(0xFF00FF41), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(text = desc, color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // 5. Battery-Level Adaptive Color
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("5. Battery-Adaptive Color Shift", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // 6. Color, Brightness & Opacity
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("6. Color & Photo Blending", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // 7. Blending Modes
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("7. Blending Mode", color = Color.White, fontWeight = FontWeight.SemiBold)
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
// 2. REAL-TIME PREVIEW COMPOSABLE (OPTIMIZED ZERO-ALLOCATION LOOP)
// ============================================================================

@Composable
fun LiveWallpaperPreviewSurface(
    context: Context,
    photoReloadTrigger: Long,
    hue: Float,
    brightness: Float,
    contrast: Float,
    opacity: Float,
    invertColors: Boolean,
    visualEffect: String,
    blendMode: String,
    fontSize: Float,
    density: Float,
    charSetKey: String,
    modifier: Modifier = Modifier
) {
    // Raw photo loading memoized strictly on disk change
    val rawPhoto = remember(photoReloadTrigger) {
        val file = File(context.filesDir, "user_photo.jpg")
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(33L)
            tick++
        }
    }

    val activeChars = remember(charSetKey) {
        CharacterSets.getChars(charSetKey)
    }

    // Grid states
    var surfaceW by remember { mutableIntStateOf(0) }
    var surfaceH by remember { mutableIntStateOf(0) }
    var columns by remember { mutableIntStateOf(0) }
    var drops by remember { mutableStateOf(intArrayOf()) }
    var speeds by remember { mutableStateOf(intArrayOf()) }
    var trailLengths by remember { mutableStateOf(intArrayOf()) }
    var activeColumns by remember { mutableStateOf(booleanArrayOf()) }
    var lastLeadChars by remember { mutableStateOf(charArrayOf()) }
    var hasLeadChar by remember { mutableStateOf(booleanArrayOf()) }

    var previewBufferBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBufferCanvas by remember { mutableStateOf<AndroidCanvas?>(null) }
    var cachedScaledPhoto by remember { mutableStateOf<Bitmap?>(null) }

    // Persistent Paints & Filters (Zero allocation in onDraw)
    val trailFadePaint = remember {
        Paint().apply { style = Paint.Style.FILL }
    }
    val headPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
    }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
    }
    val photoPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val basePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    // Update paint colors when visual inputs mutate
    LaunchedEffect(hue, brightness, density, blendMode, opacity, contrast, invertColors, visualEffect, fontSize) {
        val fadeAlpha = (28 - (density * 24)).toInt().coerceIn(4, 32)
        trailFadePaint.color = android.graphics.Color.argb(fadeAlpha, 0, 0, 0)

        val primaryColor = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 1.0f, brightness.coerceIn(0f, 1f))
        )
        val headColor = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 0.20f, (brightness * 1.35f).coerceIn(0f, 1f))
        )

        headPaint.textSize = fontSize
        headPaint.color = headColor
        headPaint.setShadowLayer(14f, 0f, 0f, headColor)

        textPaint.textSize = fontSize
        textPaint.color = primaryColor
        textPaint.setShadowLayer(8f, 0f, 0f, primaryColor)

        val pdMode = when (blendMode) {
            "SCREEN" -> PorterDuff.Mode.SCREEN
            "OVERLAY" -> PorterDuff.Mode.OVERLAY
            "ADD" -> PorterDuff.Mode.ADD
            "SRC_ATOP" -> PorterDuff.Mode.SRC_ATOP
            else -> PorterDuff.Mode.MULTIPLY
        }

        val filter = createCompositeFilter(brightness, contrast, hue, invertColors, visualEffect)
        photoPaint.xfermode = PorterDuffXfermode(pdMode)
        photoPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
        photoPaint.colorFilter = filter

        basePaint.alpha = (opacity * 100).toInt()
        basePaint.colorFilter = filter
    }

    // Re-cache scaled photo strictly when dimensions or image updates
    LaunchedEffect(rawPhoto, surfaceW, surfaceH) {
        val photo = rawPhoto
        if (photo != null && surfaceW > 0 && surfaceH > 0) {
            cachedScaledPhoto = ThumbnailUtilsCompat.centerCrop(photo, surfaceW, surfaceH)
        } else {
            cachedScaledPhoto = null
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)

        if (surfaceW != w || surfaceH != h) {
            surfaceW = w
            surfaceH = h
        }

        val colCount = (size.width / fontSize).toInt().coerceAtLeast(1)
        if (columns != colCount || drops.size != colCount || previewBufferBitmap == null) {
            columns = colCount
            drops = IntArray(columns) { Random.nextInt(-60, 0) }
            speeds = IntArray(columns) { Random.nextInt(1, 3) }

            val effectiveDensity = (density / 0.25f).coerceIn(0.2f, 4.0f)
            val minTrail = (12 + (effectiveDensity * 12)).toInt()
            val maxTrail = (22 + (effectiveDensity * 20)).toInt()
            trailLengths = IntArray(columns) { Random.nextInt(minTrail, maxTrail) }
            activeColumns = BooleanArray(columns) { Random.nextFloat() <= (density * 1.5f).coerceAtMost(1.0f) }
            lastLeadChars = CharArray(columns) { ' ' }
            hasLeadChar = BooleanArray(columns) { false }

            previewBufferBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            previewBufferCanvas = AndroidCanvas(previewBufferBitmap!!)
            previewBufferCanvas?.drawColor(android.graphics.Color.BLACK)
        }

        val native = drawContext.canvas.nativeCanvas
        val bufferCanvas = previewBufferCanvas ?: return@Canvas
        val bufferBitmap = previewBufferBitmap ?: return@Canvas

        // Wash buffer with trailing fade
        bufferCanvas.drawRect(0f, 0f, size.width, size.height, trailFadePaint)

        // Draw glyph streams without object allocations
        val charsLen = activeChars.length
        val charArrayBuffer = CharArray(1)

        for (i in 0 until columns) {
            if (!activeColumns[i]) continue

            val x = i * fontSize
            val currentHeadY = drops[i] * fontSize
            val stepDist = speeds[i]

            // 1. Permanently freeze previous head position into static trail
            if (hasLeadChar[i]) {
                charArrayBuffer[0] = lastLeadChars[i]
                for (s in 1..stepDist) {
                    val frozenY = currentHeadY - (s * fontSize)
                    if (frozenY > 0 && frozenY < size.height + fontSize) {
                        bufferCanvas.drawText(charArrayBuffer, 0, 1, x, frozenY, textPaint)
                    }
                }
            }

            // 2. Select randomized new lead char directly into primitive array
            val newChar = activeChars[Random.nextInt(charsLen)]
            lastLeadChars[i] = newChar
            hasLeadChar[i] = true
            charArrayBuffer[0] = newChar
            bufferCanvas.drawText(charArrayBuffer, 0, 1, x, currentHeadY, headPaint)

            if (currentHeadY - (trailLengths[i] * fontSize) > size.height) {
                val respawnChance = 0.70f + (density * 0.29f)
                if (Random.nextFloat() < respawnChance) {
                    drops[i] = Random.nextInt(-15, 0)
                    activeColumns[i] = Random.nextFloat() <= (density * 1.8f).coerceAtMost(1.0f)
                    hasLeadChar[i] = false
                }
            }
            drops[i] += speeds[i]
        }

        native.drawColor(android.graphics.Color.BLACK)
        val saveId = native.saveLayer(0f, 0f, size.width, size.height, null)

        native.drawBitmap(bufferBitmap, 0f, 0f, null)

        cachedScaledPhoto?.let { photo ->
            if (blendMode == "SCREEN" || blendMode == "ADD") {
                native.drawBitmap(photo, 0f, 0f, basePaint)
            }
            native.drawBitmap(photo, 0f, 0f, photoPaint)
        }

        native.restoreToCount(saveId)
    }
}

/**
 * Robust URI reader that handles content providers, cloud drives, and third-party galleries
 * by streaming directly into internal app storage.
 */
private fun saveUriToInternalStorage(context: Context, uri: Uri) {
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val outFile = File(context.filesDir, "user_photo.jpg")
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

// ============================================================================
// 3. LIVE WALLPAPER SERVICE ENGINE (HARDWARE ACCELERATION & ZERO-ALLOCATION)
// ============================================================================

class MatrixWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = MatrixEngine()

    inner class MatrixEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {
        private val handler = Handler(Looper.getMainLooper())
        private val prefs: SharedPreferences = getSharedPreferences("matrix_prefs", Context.MODE_PRIVATE)

        private var isVisible = false
        private var surfaceWidth = 0
        private var surfaceHeight = 0

        private var fontSize = 30f
        private var density = 0.25f
        private var charSetKey = "MATRIX"
        private var activeChars = CharacterSets.MATRIX

        private var columns = 0
        private var drops = IntArray(0)
        private var speeds = IntArray(0)
        private var trailLengths = IntArray(0)
        private var activeCols = BooleanArray(0)
        private var lastLeadChars = CharArray(0)
        private var hasLeadChar = BooleanArray(0)
        private val singleCharBuffer = CharArray(1)

        private var hue = 120f
        private var brightness = 1.0f
        private var contrast = 1.0f
        private var opacity = 0.85f
        private var blendMode = PorterDuff.Mode.MULTIPLY
        private var batteryShift = false
        private var invertColors = false
        private var visualEffect = "NONE"
        private var currentBatteryPct = 100f
        private var frameIntervalMs = 33L // Adaptive 30 FPS or 20 FPS on low battery

        private var rawPhotoBitmap: Bitmap? = null
        private var scaledPhotoBitmap: Bitmap? = null
        private var codeBufferBitmap: Bitmap? = null
        private var codeBufferCanvas: AndroidCanvas? = null

        private val trailFadePaint = Paint().apply { style = Paint.Style.FILL }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        private val headTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        private val photoBlendPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val photoBasePaint = Paint(Paint.ANTI_ALIAS_FLAG)

        private val batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) {
                    currentBatteryPct = (level.toFloat() / scale.toFloat()) * 100f
                    // Adaptive frame rate: throttle to 20 FPS if battery <= 20%
                    frameIntervalMs = if (currentBatteryPct <= 20f) 50L else 33L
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
                    handler.postDelayed(this, frameIntervalMs)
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
            if (surfaceWidth <= 0 || surfaceHeight <= 0) return
            columns = (surfaceWidth / fontSize).toInt().coerceAtLeast(1)
            drops = IntArray(columns) { Random.nextInt(-60, 0) }
            speeds = IntArray(columns) { Random.nextInt(1, 3) }

            val effectiveDensity = (density / 0.25f).coerceIn(0.2f, 4.0f)
            val minTrail = (12 + (effectiveDensity * 12)).toInt()
            val maxTrail = (22 + (effectiveDensity * 20)).toInt()
            trailLengths = IntArray(columns) { Random.nextInt(minTrail, maxTrail) }
            activeCols = BooleanArray(columns) { Random.nextFloat() <= (density * 1.5f).coerceAtMost(1.0f) }
            lastLeadChars = CharArray(columns) { ' ' }
            hasLeadChar = BooleanArray(columns) { false }

            codeBufferBitmap = Bitmap.createBitmap(surfaceWidth, surfaceHeight, Bitmap.Config.ARGB_8888)
            codeBufferCanvas = AndroidCanvas(codeBufferBitmap!!)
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
            contrast = prefs.getFloat("contrast", 1.0f)
            opacity = prefs.getFloat("opacity", 0.85f)
            fontSize = prefs.getFloat("font_size", 30f)
            density = prefs.getFloat("density", 0.25f)
            charSetKey = prefs.getString("char_set", "MATRIX") ?: "MATRIX"
            activeChars = CharacterSets.getChars(charSetKey)
            batteryShift = prefs.getBoolean("battery_shift", false)
            invertColors = prefs.getBoolean("invert_colors", false)
            visualEffect = prefs.getString("visual_effect", "NONE") ?: "NONE"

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
                floatArrayOf(activeHue, 0.20f, (brightness * 1.35f).coerceIn(0f, 1f))
            )

            textPaint.color = primaryColor
            textPaint.setShadowLayer(10f, 0f, 0f, primaryColor)

            headTextPaint.color = leadHeadColor
            headTextPaint.setShadowLayer(16f, 0f, 0f, leadHeadColor)

            val fadeAlpha = (28 - (density * 24)).toInt().coerceIn(4, 32)
            trailFadePaint.color = android.graphics.Color.argb(fadeAlpha, 0, 0, 0)

            val filter = createCompositeFilter(
                brightness, contrast, activeHue, invertColors, visualEffect
            )

            photoBlendPaint.xfermode = PorterDuffXfermode(blendMode)
            photoBlendPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
            photoBlendPaint.colorFilter = filter

            photoBasePaint.alpha = (opacity * 110).toInt()
            photoBasePaint.colorFilter = filter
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
            var canvas: AndroidCanvas? = null
            try {
                // Hardware-accelerated canvas on API 26+, fallback to lockCanvas
                canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        holder.lockHardwareCanvas()
                    } catch (_: Exception) {
                        holder.lockCanvas()
                    }
                } else {
                    holder.lockCanvas()
                }

                val buffer = codeBufferCanvas
                val bufferBmp = codeBufferBitmap
                if (canvas != null && buffer != null && bufferBmp != null) {
                    buffer.drawRect(
                        0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), trailFadePaint
                    )

                    val charsLen = activeChars.length
                    for (i in 0 until columns) {
                        if (!activeCols[i]) continue

                        val x = i * fontSize
                        val currentHeadY = drops[i] * fontSize
                        val stepDist = speeds[i]

                        // 1. Permanently freeze previous head positions into static trail glyphs
                        if (hasLeadChar[i]) {
                            singleCharBuffer[0] = lastLeadChars[i]
                            for (s in 1..stepDist) {
                                val frozenY = currentHeadY - (s * fontSize)
                                if (frozenY > 0 && frozenY < surfaceHeight + fontSize) {
                                    buffer.drawText(singleCharBuffer, 0, 1, x, frozenY, textPaint)
                                }
                            }
                        }

                        // 2. Select and draw new lead character
                        val newChar = activeChars[Random.nextInt(charsLen)]
                        lastLeadChars[i] = newChar
                        hasLeadChar[i] = true
                        singleCharBuffer[0] = newChar
                        buffer.drawText(singleCharBuffer, 0, 1, x, currentHeadY, headTextPaint)

                        if (currentHeadY - (trailLengths[i] * fontSize) > surfaceHeight) {
                            val respawnChance = 0.70f + (density * 0.29f)
                            if (Random.nextFloat() < respawnChance) {
                                drops[i] = Random.nextInt(-15, 0)
                                activeCols[i] = Random.nextFloat() <= (density * 1.8f).coerceAtMost(1.0f)
                                hasLeadChar[i] = false
                            }
                        }
                        drops[i] += speeds[i]
                    }

                    canvas.drawColor(android.graphics.Color.BLACK)
                    val layerId = canvas.saveLayer(0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), null)

                    canvas.drawBitmap(bufferBmp, 0f, 0f, null)

                    scaledPhotoBitmap?.let { photo ->
                        if (blendMode == PorterDuff.Mode.SCREEN || blendMode == PorterDuff.Mode.ADD) {
                            canvas.drawBitmap(photo, 0f, 0f, photoBasePaint)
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
// 4. COMPOSITE COLOR FILTER (BRIGHTNESS, CONTRAST, INVERT, HUE & SPECIAL FX)
// ============================================================================

fun createCompositeFilter(
    brightness: Float,
    contrast: Float,
    hueDegrees: Float,
    invert: Boolean,
    effect: String
): ColorMatrixColorFilter {
    val resultMatrix = ColorMatrix()

    // 1. Contrast & Brightness Adjustment
    val scale = contrast
    val translate = (1f - scale) * 128f + ((brightness - 1.0f) * 255f)
    val contrastMatrix = ColorMatrix(
        floatArrayOf(
            scale, 0f, 0f, 0f, translate,
            0f, scale, 0f, 0f, translate,
            0f, 0f, scale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    resultMatrix.postConcat(contrastMatrix)

    // 2. Color Inversion
    if (invert) {
        val invertMatrix = ColorMatrix(
            floatArrayOf(
                -1f,  0f,  0f, 0f, 255f,
                 0f, -1f,  0f, 0f, 255f,
                 0f,  0f, -1f, 0f, 255f,
                 0f,  0f,  0f, 1f,   0f
            )
        )
        resultMatrix.postConcat(invertMatrix)
    }

    // 3. Special Visual Effects
    when (effect) {
        "MONOCHROME" -> {
            val grayMatrix = ColorMatrix()
            grayMatrix.setSaturation(0f)
            resultMatrix.postConcat(grayMatrix)
        }
        "SOLARIZE" -> {
            val solarMatrix = ColorMatrix(
                floatArrayOf(
                    1.6f, -0.4f, -0.4f, 0f, -30f,
                    -0.4f, 1.6f, -0.4f, 0f, -30f,
                    -0.4f, -0.4f, 1.8f, 0f, -30f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            resultMatrix.postConcat(solarMatrix)
        }
        "SEPIA" -> {
            val sepiaMatrix = ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            resultMatrix.postConcat(sepiaMatrix)
        }
    }

    // 4. Subtle Hue Rotation towards Glyph Hue (25% strength)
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
    resultMatrix.postConcat(hueMatrix)

    return ColorMatrixColorFilter(resultMatrix)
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
