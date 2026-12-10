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
import android.view.MotionEvent
import android.view.SurfaceHolder
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

// ============================================================================
// TOUCH RIPPLE DATA MODEL
// ============================================================================

data class TouchRipple(
    val x: Float,
    val y: Float,
    var radius: Float = 0f,
    val maxRadius: Float = 420f,
    val ringWidth: Float = 75f,
    var alpha: Float = 1.0f
) {
    fun update(step: Float = 22f): Boolean {
        radius += step
        alpha = (1.0f - (radius / maxRadius)).coerceIn(0f, 1f)
        return radius < maxRadius
    }
}

// ============================================================================
// CHARACTER SET DEFINITIONS & GLITCH COLOR PALETTE
// ============================================================================

object CharacterSets {
    const val MATRIX = "アイウエオカキクケコサシスセソタチツテトナニヌネノハヒフヘホマミムメモヤユヨラリルレロワヲン0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    const val DIGITS_ONLY = "0123456789"
    const val BINARY = "01"
    const val SHAPES = "★☆✦✧♥♡●○◆◇▲△■□✿•·"
    const val CYBER_RUNES = "λπΩ§⟨⟩→⇄⚡░▒▓≡≈≠±×÷√∞"
    const val GLITCH = "☠☣⚡░▒▓#@%&*!?"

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

data class PaletteColor(val name: String, val argb: Int, val composeColor: Color)

object GlitchPalette {
    val COLORS = listOf(
        PaletteColor("Electric Cyan", 0xFF00F0FF.toInt(), Color(0xFF00F0FF)),
        PaletteColor("Neon Green", 0xFF00FF41.toInt(), Color(0xFF00FF41)),
        PaletteColor("Crimson Red", 0xFFFF003C.toInt(), Color(0xFFFF003C)),
        PaletteColor("Hot Magenta", 0xFFFF007F.toInt(), Color(0xFFFF007F)),
        PaletteColor("Cyber Yellow", 0xFFFFE600.toInt(), Color(0xFFFFE600)),
        PaletteColor("Electric Blue", 0xFF0066FF.toInt(), Color(0xFF0066FF)),
        PaletteColor("Neon Orange", 0xFFFF6600.toInt(), Color(0xFFFF6600)),
        PaletteColor("Acid Violet", 0xFF9D00FF.toInt(), Color(0xFF9D00FF)),
        PaletteColor("Lime Glow", 0xFF76FF03.toInt(), Color(0xFF76FF03)),
        PaletteColor("Golden Amber", 0xFFFFB700.toInt(), Color(0xFFFFB700)),
        PaletteColor("Pure White", 0xFFFFFFFF.toInt(), Color(0xFFFFFFFF)),
        PaletteColor("Deep Teal", 0xFF00FFA3.toInt(), Color(0xFF00FFA3))
    )

    val DEFAULT_COLOR = 0xFF00F0FF.toInt() // Electric Cyan
}

// ============================================================================
// 1. MAIN ACTIVITY & LIVE SETTINGS SCREEN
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
    var touchDisruptionEnabled by remember { mutableStateOf(prefs.getBoolean("touch_disruption_enabled", true)) }
    var glitchColor by remember { mutableIntStateOf(prefs.getInt("glitch_color", GlitchPalette.DEFAULT_COLOR)) }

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

    val selectedGlitchName = remember(glitchColor) {
        GlitchPalette.COLORS.find { it.argb == glitchColor }?.name ?: "Custom"
    }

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
            touchDisruptionEnabled = touchDisruptionEnabled,
            glitchColor = glitchColor,
            modifier = Modifier.fillMaxSize()
        )

        // Semi-transparent scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.40f))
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

            // Touch interactive notification banner
            if (touchDisruptionEnabled) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xDD002A0A))) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "⚡ Touch disruption active: tap or drag to radiate a shockwave!",
                            color = Color(0xFF80FF95),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 1. Background Photo
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("1. Background Photo", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Opens all third-party galleries, Google Photos, SD cards, and files", color = Color.Gray, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { photoPickerLauncher.launch("image/*") },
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

            // 3. Touch Disruption Toggle & Glitch Color Palette
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("3. Touch Disruption Effect", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Radiates an outward shockwave and scrambles code on touch", color = Color.Gray, fontSize = 11.sp)
                        }
                        Switch(
                            checked = touchDisruptionEnabled,
                            onCheckedChange = {
                                touchDisruptionEnabled = it
                                prefs.edit().putBoolean("touch_disruption_enabled", it).apply()
                            }
                        )
                    }

                    if (touchDisruptionEnabled) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = Color(0x33FFFFFF))
                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Glitch Ring & Rune Color", color = Color.LightGray, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(selectedGlitchName, color = Color(glitchColor), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.height(10.dp))

                        // 12-Color Palette (2 rows of 6 color chips)
                        val rows = GlitchPalette.COLORS.chunked(6)
                        rows.forEach { colorRow ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                colorRow.forEach { paletteItem ->
                                    val isSelected = (glitchColor == paletteItem.argb)
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .padding(4.dp)
                                            .clip(CircleShape)
                                            .background(paletteItem.composeColor)
                                            .border(
                                                width = if (isSelected) 3.dp else 1.dp,
                                                color = if (isSelected) Color.White else Color(0x66FFFFFF),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                glitchColor = paletteItem.argb
                                                prefs.edit().putInt("glitch_color", paletteItem.argb).apply()
                                            }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }

            // 4. Text Density & Font Size
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("4. Text Size & Rain Density", color = Color.White, fontWeight = FontWeight.SemiBold)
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

                    Text("Stream Density & Coverage: ${(densityVal * 100).toInt()}%", color = Color.LightGray, fontSize = 13.sp)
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

            // 5. Image Contrast, Invert & Special FX
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("5. Image Effects & Inversion", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // 6. Battery-Level Adaptive Color
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("6. Battery-Adaptive Color Shift", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // 7. Base Rain Color, Brightness & Opacity
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("7. Base Rain Color & Blending", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // 8. Blending Modes
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xCC161616))) {
                Column(modifier = Modifier.padding(14.dp).fillMaxWidth()) {
                    Text("8. Blending Mode", color = Color.White, fontWeight = FontWeight.SemiBold)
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

            // Apply Button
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
// 2. REAL-TIME PREVIEW COMPOSABLE WITH TOGGLEABLE TOUCH DISRUPTION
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
    touchDisruptionEnabled: Boolean,
    glitchColor: Int,
    modifier: Modifier = Modifier
) {
    val rawPhoto = remember(photoReloadTrigger) {
        val file = File(context.filesDir, "user_photo.jpg")
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    val activeRipples = remember { CopyOnWriteArrayList<TouchRipple>() }

    // Clear active shockwaves immediately when toggled off
    LaunchedEffect(touchDisruptionEnabled) {
        if (!touchDisruptionEnabled) {
            activeRipples.clear()
        }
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

    var columns by remember { mutableIntStateOf(0) }
    var drops by remember { mutableStateOf(intArrayOf()) }
    var speeds by remember { mutableStateOf(intArrayOf()) }
    var trailLengths by remember { mutableStateOf(intArrayOf()) }
    var activeColumns by remember { mutableStateOf(booleanArrayOf()) }
    var lastLeadChars by remember { mutableStateOf(listOf<String>()) }
    var hasLeadChar by remember { mutableStateOf(booleanArrayOf()) }

    var previewBufferBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBufferCanvas by remember { mutableStateOf<AndroidCanvas?>(null) }

    Canvas(
        modifier = modifier.pointerInput(touchDisruptionEnabled) {
            if (touchDisruptionEnabled) {
                detectTapGestures(
                    onPress = { offset ->
                        if (activeRipples.size >= 5) activeRipples.removeAt(0)
                        activeRipples.add(TouchRipple(offset.x, offset.y))
                    }
                )
            }
        }
    ) {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)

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
            lastLeadChars = List(columns) { " " }
            hasLeadChar = BooleanArray(columns) { false }

            previewBufferBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            previewBufferCanvas = AndroidCanvas(previewBufferBitmap!!)
            previewBufferCanvas?.drawColor(android.graphics.Color.BLACK)
        }

        val native = drawContext.canvas.nativeCanvas
        val bufferCanvas = previewBufferCanvas ?: return@Canvas
        val bufferBitmap = previewBufferBitmap ?: return@Canvas

        // Update active ripples if enabled
        if (touchDisruptionEnabled) {
            val rippleIter = activeRipples.iterator()
            while (rippleIter.hasNext()) {
                val rip = rippleIter.next()
                if (!rip.update(22f)) {
                    activeRipples.remove(rip)
                }
            }
        }

        val fadeAlpha = (28 - (density * 24)).toInt().coerceIn(4, 32)
        val trailFadePaint = Paint().apply {
            color = android.graphics.Color.argb(fadeAlpha, 0, 0, 0)
            style = Paint.Style.FILL
        }

        val primaryColor = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 1.0f, brightness.coerceIn(0f, 1f))
        )
        val headColor = android.graphics.Color.HSVToColor(
            floatArrayOf(hue, 0.20f, (brightness * 1.35f).coerceIn(0f, 1f))
        )

        val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            color = headColor
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            setShadowLayer(14f, 0f, 0f, headColor)
        }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            color = primaryColor
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            setShadowLayer(8f, 0f, 0f, primaryColor)
        }

        val glitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize * 1.15f
            color = glitchColor
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            setShadowLayer(16f, 0f, 0f, glitchColor)
        }

        val rippleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = glitchColor
        }

        bufferCanvas.drawRect(0f, 0f, size.width, size.height, trailFadePaint)

        // Draw radiating ripple waves on the buffer if enabled
        if (touchDisruptionEnabled) {
            for (rip in activeRipples) {
                rippleRingPaint.alpha = (rip.alpha * 180).toInt().coerceIn(0, 255)
                bufferCanvas.drawCircle(rip.x, rip.y, rip.radius, rippleRingPaint)
            }
        }

        val updatedLastChars = lastLeadChars.toMutableList()
        val charsLen = activeChars.length
        val glitchLen = CharacterSets.GLITCH.length

        for (i in 0 until columns) {
            if (!activeColumns[i]) continue

            val baseX = i * fontSize
            val baseY = drops[i] * fontSize
            val stepDist = speeds[i]

            // 1. Draw persistent trailing frozen glyphs
            if (hasLeadChar[i]) {
                val trailChar = updatedLastChars[i]
                for (s in 1..stepDist) {
                    val frozenY = baseY - (s * fontSize)
                    if (frozenY > 0 && frozenY < size.height + fontSize) {
                        var drawX = baseX
                        var drawY = frozenY
                        var glyph = trailChar
                        var paintToUse = textPaint

                        if (touchDisruptionEnabled) {
                            for (rip in activeRipples) {
                                val dist = hypot(drawX - rip.x, drawY - rip.y)
                                val ringDist = kotlin.math.abs(dist - rip.radius)
                                if (ringDist < rip.ringWidth) {
                                    val intensity = (1.0f - (ringDist / rip.ringWidth)) * rip.alpha
                                    val angle = atan2(drawY - rip.y, drawX - rip.x)
                                    val pushAmount = intensity * 45f
                                    drawX += cos(angle) * pushAmount
                                    drawY += sin(angle) * pushAmount
                                    glyph = CharacterSets.GLITCH[Random.nextInt(glitchLen)].toString()
                                    paintToUse = glitchPaint
                                    break
                                }
                            }
                        }
                        bufferCanvas.drawText(glyph, drawX, drawY, paintToUse)
                    }
                }
            }

            // 2. Select and draw new lead character
            var leadDrawX = baseX
            var leadDrawY = baseY
            var leadGlyph = activeChars[Random.nextInt(charsLen)].toString()
            var leadPaint = headPaint

            if (touchDisruptionEnabled) {
                for (rip in activeRipples) {
                    val dist = hypot(leadDrawX - rip.x, leadDrawY - rip.y)
                    val ringDist = kotlin.math.abs(dist - rip.radius)
                    if (ringDist < rip.ringWidth) {
                        val intensity = (1.0f - (ringDist / rip.ringWidth)) * rip.alpha
                        val angle = atan2(leadDrawY - rip.y, leadDrawX - rip.x)
                        val pushAmount = intensity * 60f
                        leadDrawX += cos(angle) * pushAmount
                        leadDrawY += sin(angle) * pushAmount
                        leadGlyph = CharacterSets.GLITCH[Random.nextInt(glitchLen)].toString()
                        leadPaint = glitchPaint
                        drops[i] += Random.nextInt(1, 4) // Disrupt stream speed
                        break
                    }
                }
            }

            updatedLastChars[i] = leadGlyph
            hasLeadChar[i] = true
            bufferCanvas.drawText(leadGlyph, leadDrawX, leadDrawY, leadPaint)

            if (baseY - (trailLengths[i] * fontSize) > size.height) {
                val respawnChance = 0.70f + (density * 0.29f)
                if (Random.nextFloat() < respawnChance) {
                    drops[i] = Random.nextInt(-15, 0)
                    activeColumns[i] = Random.nextFloat() <= (density * 1.8f).coerceAtMost(1.0f)
                    hasLeadChar[i] = false
                }
            }
            drops[i] += speeds[i]
        }
        lastLeadChars = updatedLastChars

        native.drawColor(android.graphics.Color.BLACK)
        val saveId = native.saveLayer(0f, 0f, size.width, size.height, null)

        native.drawBitmap(bufferBitmap, 0f, 0f, null)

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
                colorFilter = createCompositeFilter(brightness, contrast, hue, invertColors, visualEffect)
            }

            if (blendMode == "SCREEN" || blendMode == "ADD") {
                val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
// 3. LIVE WALLPAPER SERVICE ENGINE (WITH TOGGLEABLE TOUCH DISRUPTION)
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
        private var lastLeadChars = mutableListOf<String>()
        private var hasLeadChar = BooleanArray(0)

        private var hue = 120f
        private var brightness = 1.0f
        private var contrast = 1.0f
        private var opacity = 0.85f
        private var blendMode = PorterDuff.Mode.MULTIPLY
        private var batteryShift = false
        private var invertColors = false
        private var visualEffect = "NONE"
        private var touchDisruptionEnabled = true
        private var glitchColor = GlitchPalette.DEFAULT_COLOR
        private var currentBatteryPct = 100f

        // Active radiating shockwaves from touch events
        private val activeRipples = CopyOnWriteArrayList<TouchRipple>()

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
        private val glitchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
        }
        private val rippleRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val photoBlendPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val photoBasePaint = Paint(Paint.ANTI_ALIAS_FLAG)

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
            loadPreferences()
            setTouchEventsEnabled(touchDisruptionEnabled)
            prefs.registerOnSharedPreferenceChangeListener(this)
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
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

        /**
         * Intercept touch input from home and lock screens to emit shockwave ripples.
         */
        override fun onTouchEvent(event: MotionEvent?) {
            super.onTouchEvent(event)
            if (!touchDisruptionEnabled) return
            event ?: return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    if (activeRipples.size >= 5) {
                        activeRipples.removeAt(0)
                    }
                    activeRipples.add(TouchRipple(event.x, event.y))
                }
            }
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
            lastLeadChars = MutableList(columns) { " " }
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
            touchDisruptionEnabled = prefs.getBoolean("touch_disruption_enabled", true)
            glitchColor = prefs.getInt("glitch_color", GlitchPalette.DEFAULT_COLOR)

            // Dynamically configure native touch event delivery
            setTouchEventsEnabled(touchDisruptionEnabled)
            if (!touchDisruptionEnabled) {
                activeRipples.clear()
            }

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
            glitchPaint.textSize = fontSize * 1.15f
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

            glitchPaint.color = glitchColor
            glitchPaint.setShadowLayer(16f, 0f, 0f, glitchColor)

            rippleRingPaint.color = glitchColor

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
                    // Update active ripples if enabled
                    if (touchDisruptionEnabled) {
                        val ripIter = activeRipples.iterator()
                        while (ripIter.hasNext()) {
                            val rip = ripIter.next()
                            if (!rip.update(22f)) {
                                activeRipples.remove(rip)
                            }
                        }
                    }

                    buffer.drawRect(
                        0f, 0f, surfaceWidth.toFloat(), surfaceHeight.toFloat(), trailFadePaint
                    )

                    // Draw radiating shockwave rings on buffer if enabled
                    if (touchDisruptionEnabled) {
                        for (rip in activeRipples) {
                            rippleRingPaint.alpha = (rip.alpha * 180).toInt().coerceIn(0, 255)
                            buffer.drawCircle(rip.x, rip.y, rip.radius, rippleRingPaint)
                        }
                    }

                    val charsLen = activeChars.length
                    val glitchLen = CharacterSets.GLITCH.length

                    for (i in 0 until columns) {
                        if (!activeCols[i]) continue

                        val baseX = i * fontSize
                        val baseY = drops[i] * fontSize
                        val stepDist = speeds[i]

                        // 1. Permanently freeze previous head positions into static trail glyphs
                        if (hasLeadChar[i]) {
                            val trailChar = lastLeadChars[i]
                            for (s in 1..stepDist) {
                                val frozenY = baseY - (s * fontSize)
                                if (frozenY > 0 && frozenY < surfaceHeight + fontSize) {
                                    var drawX = baseX
                                    var drawY = frozenY
                                    var glyph = trailChar
                                    var paintToUse = textPaint

                                    if (touchDisruptionEnabled) {
                                        for (rip in activeRipples) {
                                            val dist = hypot(drawX - rip.x, drawY - rip.y)
                                            val ringDist = kotlin.math.abs(dist - rip.radius)
                                            if (ringDist < rip.ringWidth) {
                                                val intensity = (1.0f - (ringDist / rip.ringWidth)) * rip.alpha
                                                val angle = atan2(drawY - rip.y, drawX - rip.x)
                                                val push = intensity * 45f
                                                drawX += cos(angle) * push
                                                drawY += sin(angle) * push
                                                glyph = CharacterSets.GLITCH[Random.nextInt(glitchLen)].toString()
                                                paintToUse = glitchPaint
                                                break
                                            }
                                        }
                                    }
                                    buffer.drawText(glyph, drawX, drawY, paintToUse)
                                }
                            }
                        }

                        // 2. Select and draw new lead character
                        var leadDrawX = baseX
                        var leadDrawY = baseY
                        var leadGlyph = activeChars[Random.nextInt(charsLen)].toString()
                        var leadPaint = headTextPaint

                        if (touchDisruptionEnabled) {
                            for (rip in activeRipples) {
                                val dist = hypot(leadDrawX - rip.x, leadDrawY - rip.y)
                                val ringDist = kotlin.math.abs(dist - rip.radius)
                                if (ringDist < rip.ringWidth) {
                                    val intensity = (1.0f - (ringDist / rip.ringWidth)) * rip.alpha
                                    val angle = atan2(leadDrawY - rip.y, leadDrawX - rip.x)
                                    val push = intensity * 60f
                                    leadDrawX += cos(angle) * push
                                    leadDrawY += sin(angle) * push
                                    leadGlyph = CharacterSets.GLITCH[Random.nextInt(glitchLen)].toString()
                                    leadPaint = glitchPaint
                                    drops[i] += Random.nextInt(1, 4)
                                    break
                                }
                            }
                        }

                        lastLeadChars[i] = leadGlyph
                        hasLeadChar[i] = true
                        buffer.drawText(leadGlyph, leadDrawX, leadDrawY, leadPaint)

                        if (baseY - (trailLengths[i] * fontSize) > surfaceHeight) {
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
// 4. COMPOSITE COLOR FILTER
// ============================================================================

fun createCompositeFilter(
    brightness: Float,
    contrast: Float,
    hueDegrees: Float,
    invert: Boolean,
    effect: String
): ColorMatrixColorFilter {
    val resultMatrix = ColorMatrix()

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
