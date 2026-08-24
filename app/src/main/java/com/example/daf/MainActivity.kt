package com.example.daf

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MicNone
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.example.daf.ui.RotaryKnob
import com.example.daf.ui.theme.*
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private var pendingPermissionAction: (() -> Unit)? = null

    private val requestPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] ?: false
        if (micGranted) {
            pendingPermissionAction?.invoke()
        } else {
            Toast(this, getString(R.string.permission_denied))
        }
        pendingPermissionAction = null
    }

    private fun requiredPermissions(): List<String> {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return perms
    }

    private fun withMicPermission(action: () -> Unit) {
        val needed = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) {
            action()
        } else {
            pendingPermissionAction = action
            requestPermissions.launch(needed.toTypedArray())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            DafTheme {
                DafScreen(
                    onStart = { withMicPermission { startDafService() } },
                    onStop = { stopDafService() },
                    onUpdate = { delayMs, inputGain, outputVolume ->
                        updateDafService(delayMs, inputGain, outputVolume)
                    },
                    onLanguageSelected = { tag -> setAppLanguage(tag) }
                )
            }
        }
    }

    private fun startDafService() {
        val intent = Intent(this, DafService::class.java).apply { action = DafService.ACTION_START }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopDafService() {
        val intent = Intent(this, DafService::class.java).apply { action = DafService.ACTION_STOP }
        startService(intent)
    }

    private fun updateDafService(delayMs: Int, inputGain: Float, outputVolume: Float) {
        val intent = Intent(this, DafService::class.java).apply {
            action = DafService.ACTION_UPDATE
            putExtra(DafService.EXTRA_DELAY_MS, delayMs)
            putExtra(DafService.EXTRA_INPUT_GAIN, inputGain)
            putExtra(DafService.EXTRA_OUTPUT_VOLUME, outputVolume)
        }
        startService(intent)
    }

    private fun setAppLanguage(tag: String?) {
        val locales = if (tag == null) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }
}

private fun Toast(context: Context, message: String) {
    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
fun DafScreen(
    onStart: () -> Unit,
    onStop: () -> Unit,
    onUpdate: (Int, Float, Float) -> Unit,
    onLanguageSelected: (String?) -> Unit
) {
    val context = LocalContext.current

    var running by remember { mutableStateOf(false) }
    var delayMs by remember { mutableStateOf(225) }
    var delayFieldText by remember { mutableStateOf("225") }
    var inputGain by remember { mutableStateOf(1.0f) }
    var outputVolume by remember { mutableStateOf(1.0f) }

    // Sync mit dem Laufzustand des Service, auch wenn er sich selbst beendet.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                running = intent?.getBooleanExtra(DafService.EXTRA_RUNNING, running) ?: running
            }
        }
        val filter = IntentFilter(DafService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    val statusColor by animateFloatAsState(
        targetValue = if (running) 1f else 0f,
        animationSpec = tween(400),
        label = "statusColor"
    )

    Scaffold(containerColor = BackgroundDeep) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(BackgroundDeep, SurfaceDark))
                )
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource_appName(),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Delayed Auditory Feedback",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(Modifier.height(32.dp))

            // --- Power-Button mit Statusanzeige ---
            val statusLabel = if (running) stringResourceCompat(R.string.status_active)
            else stringResourceCompat(R.string.status_inactive)
            val ringColor = lerpColor(KnobTrack, AccentCyan, statusColor)

            val powerButtonInteractionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(140.dp)
                        .clip(CircleShape)
                        .background(SurfaceElevated)
                        .border(4.dp, ringColor, CircleShape)
                        .clickable(
                            interactionSource = powerButtonInteractionSource,
                            indication = null
                        ) {
                            if (running) onStop() else onStart()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PowerSettingsNew,
                        contentDescription = null,
                        tint = if (running) AccentCyan else TextDisabled,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            AssistChip(
                onClick = { if (running) onStop() else onStart() },
                label = { Text(if (running) stringResourceCompat(R.string.button_deactivate) else stringResourceCompat(R.string.button_activate)) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = SurfaceElevated,
                    labelColor = if (running) AccentCyan else TextSecondary
                )
            )
            Text(
                text = statusLabel,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(Modifier.height(36.dp))

            // --- Verzoegerung: Drehrad + Eingabefeld ---
            SectionCard(title = stringResourceCompat(R.string.section_delay), icon = Icons.Filled.Timer) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    RotaryKnob(
                        value = delayMs,
                        range = DafService.MIN_DELAY_MS..DafService.MAX_DELAY_MS,
                        onValueChange = { newVal ->
                            delayMs = newVal
                            delayFieldText = newVal.toString()
                            if (running) onUpdate(delayMs, inputGain, outputVolume)
                        },
                        size = 130.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$delayMs ${stringResourceCompat(R.string.delay_unit_ms)}",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = delayFieldText,
                            onValueChange = { text ->
                                delayFieldText = text
                                val parsed = text.toIntOrNull()
                                if (parsed != null) {
                                    val clamped = parsed.coerceIn(DafService.MIN_DELAY_MS, DafService.MAX_DELAY_MS)
                                    delayMs = clamped
                                    if (running) onUpdate(delayMs, inputGain, outputVolume)
                                }
                            },
                            label = { Text(stringResourceCompat(R.string.delay_field_label)) },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = dafTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // --- Eingangslautstaerke ---
            SectionCard(title = stringResourceCompat(R.string.section_input_volume), icon = Icons.Filled.MicNone) {
                VolumeSliderRow(
                    value = inputGain,
                    valueRange = 0f..2f,
                    percentLabel = "${(inputGain * 100).roundToInt()}%",
                    activeColor = AccentViolet,
                    onValueChange = {
                        inputGain = it
                        if (running) onUpdate(delayMs, inputGain, outputVolume)
                    }
                )
            }

            Spacer(Modifier.height(20.dp))

            // --- Ausgangslautstaerke ---
            SectionCard(title = stringResourceCompat(R.string.section_output_volume), icon = Icons.Filled.VolumeUp) {
                VolumeSliderRow(
                    value = outputVolume,
                    valueRange = 0f..1f,
                    percentLabel = "${(outputVolume * 100).roundToInt()}%",
                    activeColor = AccentAmber,
                    onValueChange = {
                        outputVolume = it
                        onUpdate(delayMs, inputGain, outputVolume)
                    }
                )
            }

            Spacer(Modifier.height(20.dp))

            // --- Sprache ---
            SectionCard(title = stringResourceCompat(R.string.section_language), icon = Icons.Filled.Language) {
                var selected by remember { mutableStateOf<String?>(null) } // null = System

                FlowRowLanguages {
                    LanguageChip(
                        label = stringResourceCompat(R.string.language_system),
                        selected = selected == null
                    ) { selected = null; onLanguageSelected(null) }
                    LanguageChip(
                        label = stringResourceCompat(R.string.language_de),
                        selected = selected == "de"
                    ) { selected = "de"; onLanguageSelected("de") }
                    LanguageChip(
                        label = stringResourceCompat(R.string.language_en),
                        selected = selected == "en"
                    ) { selected = "en"; onLanguageSelected("en") }
                    LanguageChip(
                        label = stringResourceCompat(R.string.language_tr),
                        selected = selected == "tr"
                    ) { selected = "tr"; onLanguageSelected("tr") }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceDark)
            .border(1.dp, SurfaceElevated, RoundedCornerShape(20.dp))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }
        Spacer(Modifier.height(14.dp))
        content()
    }
}

@Composable
private fun VolumeSliderRow(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    percentLabel: String,
    activeColor: Color,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = KnobTrack
            ),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = percentLabel,
            color = activeColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(52.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun LanguageChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = SurfaceElevated,
            labelColor = TextSecondary,
            selectedContainerColor = AccentCyan.copy(alpha = 0.18f),
            selectedLabelColor = AccentCyan
        ),
        modifier = Modifier.padding(end = 8.dp, bottom = 8.dp)
    )
}

@Composable
private fun FlowRowLanguages(content: @Composable () -> Unit) {
    // Horizontal scrollbare Zeile - auch auf schmalen Bildschirmen sind alle Chips erreichbar.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(androidx.compose.foundation.rememberScrollState())
    ) {
        content()
    }
}

@Composable
private fun stringResourceCompat(id: Int): String = androidx.compose.ui.res.stringResource(id)

@Composable
private fun stringResource_appName(): String = androidx.compose.ui.res.stringResource(R.string.app_name)

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * f,
        green = start.green + (end.green - start.green) * f,
        blue = start.blue + (end.blue - start.blue) * f,
        alpha = start.alpha + (end.alpha - start.alpha) * f
    )
}

@Composable
private fun dafTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = AccentCyan,
    unfocusedBorderColor = KnobTrack,
    focusedLabelColor = AccentCyan,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = AccentCyan
)


