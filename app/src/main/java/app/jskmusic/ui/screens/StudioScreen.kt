package app.jskmusic.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.jskmusic.data.EqPreset
import app.jskmusic.ui.LocalAppContainer
import app.jskmusic.ui.components.BackBar
import app.jskmusic.ui.components.pressScale
import app.jskmusic.ui.theme.JskColors
import kotlin.math.abs
import kotlin.math.sin

/**
 * Studio: the customisation hub.
 *
 * Everything here acts on the live audio stream, so changes are audible
 * immediately without restarting the song — 8D orbit, equaliser presets, bass,
 * mono downmix and output gain.
 */
@Composable
fun StudioScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val settings = container.settings
    val equalizer = container.equalizer
    val player = container.player
    val state by settings.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1B2A4A), JskColors.Background),
                    endY = 900f
                )
            ),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item { BackBar(onBack) }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "Studio",
                    style = MaterialTheme.typography.headlineMedium,
                    color = JskColors.TextPrimary
                )
                Text(
                    "Shape the sound. Everything is live, everything is free.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JskColors.TextSecondary
                )
            }
        }

        // ------------------------------------------------------------ 8D
        item {
            StudioCard(title = "8D audio") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OrbitVisual(
                        active = state.spatialEnabled,
                        intensity = state.spatialIntensity,
                        orbitSeconds = state.spatialOrbitSeconds,
                        modifier = Modifier.size(88.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Sound orbits your head",
                            style = MaterialTheme.typography.titleSmall,
                            color = JskColors.TextPrimary
                        )
                        Text(
                            "Uses a Haas delay and per-ear gain to place the music " +
                                "around you. Works best with headphones.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JskColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.spatialEnabled,
                        onCheckedChange = {
                            settings.setSpatialEnabled(it)
                            player.syncSpatial()
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = JskColors.Accent
                        )
                    )
                }

                if (state.spatialEnabled) {
                    Spacer(Modifier.height(14.dp))
                    StudioSlider(
                        label = "Strength",
                        value = state.spatialIntensity.toFloat(),
                        range = 0f..100f,
                        valueText = "${state.spatialIntensity}%"
                    ) {
                        settings.setSpatialIntensity(it.toInt())
                        player.syncSpatial()
                    }
                    StudioSlider(
                        label = "Orbit speed",
                        value = state.spatialOrbitSeconds.toFloat(),
                        range = 4f..30f,
                        valueText = "${state.spatialOrbitSeconds}s per loop"
                    ) {
                        settings.setSpatialOrbitSeconds(it.toInt())
                        player.syncSpatial()
                    }
                }
            }
        }

        // ------------------------------------------------------------ EQ
        item {
            StudioCard(title = "Equaliser") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Five-band equaliser",
                            style = MaterialTheme.typography.titleSmall,
                            color = JskColors.TextPrimary
                        )
                        Text(
                            when {
                                !state.equalizerEnabled -> "Off"
                                equalizer.attachedSession > 0 -> "Active · ${equalizer.bandCount} bands"
                                else -> "Applies when a song is playing"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = JskColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.equalizerEnabled,
                        onCheckedChange = {
                            settings.setEqualizerEnabled(it)
                            equalizer.apply(settings.current)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = JskColors.Accent
                        )
                    )
                }

                if (state.equalizerEnabled) {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EqPreset.entries.toList()) { preset ->
                            PresetChip(
                                label = preset.label,
                                selected = state.equalizerPreset == preset.name
                            ) {
                                settings.setEqualizerPreset(preset)
                                equalizer.apply(settings.current)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    StudioSlider(
                        label = "Bass",
                        value = state.bassBoost.toFloat(),
                        range = 0f..1000f,
                        valueText = "${state.bassBoost / 10}%"
                    ) {
                        settings.setBassBoost(it.toInt())
                        equalizer.apply(settings.current)
                    }
                }
            }
        }

        // ------------------------------------------------------------ output
        item {
            StudioCard(title = "Output") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Mono downmix",
                            style = MaterialTheme.typography.titleSmall,
                            color = JskColors.TextPrimary
                        )
                        Text(
                            "Fold both channels together — useful with one earbud, " +
                                "or for single-sided hearing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JskColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = state.monoDownmix,
                        onCheckedChange = { settings.setMonoDownmix(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = JskColors.Accent
                        )
                    )
                }
                Spacer(Modifier.height(12.dp))
                StudioSlider(
                    label = "Extra gain",
                    value = state.volumeBoost.toFloat(),
                    range = 0f..100f,
                    valueText = "${state.volumeBoost}%"
                ) { settings.setVolumeBoost(it.toInt()) }
                Text(
                    "Gain is softly limited so louder never means distorted.",
                    style = MaterialTheme.typography.labelSmall,
                    color = JskColors.TextSecondary
                )
            }
        }

        item {
            Text(
                "8D and the equaliser both run on the decoded stream, so they stack " +
                    "with any pair of headphones.",
                style = MaterialTheme.typography.labelSmall,
                color = JskColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp)
            )
        }
    }
}

/** Animated orbit: a dot circling a head, mirroring what the audio is doing. */
@Composable
private fun OrbitVisual(
    active: Boolean,
    intensity: Int,
    orbitSeconds: Int,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "orbit")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            // Must never be zero: Compose divides by the spec duration.
            animation = tween(durationMillis = (orbitSeconds * 1000).coerceAtLeast(2000)),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitAngle"
    )

    Canvas(modifier) {
        val radius = size.minDimension / 2f * 0.66f
        val center = Offset(size.width / 2f, size.height / 2f)

        // orbit ring
        drawCircle(
            color = JskColors.Accent.copy(alpha = if (active) 0.30f else 0.12f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.5f)
        )
        // head
        drawCircle(
            color = JskColors.SurfaceHighest,
            radius = size.minDimension * 0.13f,
            center = center
        )

        if (active) {
            val rad = Math.toRadians(angle.toDouble())
            val strength = (intensity / 100f).coerceIn(0.15f, 1f)
            // Ellipse so it reads as an orbit seen from the front, not a dial.
            val x = center.x + (radius * strength * sin(rad)).toFloat()
            val y = center.y - (radius * 0.34f * kotlin.math.cos(rad)).toFloat()
            drawCircle(color = JskColors.Accent, radius = size.minDimension * 0.075f, center = Offset(x, y))
            // faint trailing dot on the opposite side
            val ox = center.x - (radius * strength * sin(rad)).toFloat()
            val oy = center.y + (radius * 0.34f * kotlin.math.cos(rad)).toFloat()
            drawCircle(
                color = JskColors.Accent.copy(alpha = 0.35f),
                radius = size.minDimension * 0.045f,
                center = Offset(ox, oy)
            )
        } else {
            drawCircle(
                color = JskColors.TextSecondary.copy(alpha = 0.5f),
                radius = size.minDimension * 0.05f,
                center = Offset(center.x + radius * 0.55f, center.y)
            )
        }
    }
}

@Composable
private fun StudioCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(JskColors.Surface)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = JskColors.Accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = JskColors.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun StudioSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = JskColors.TextSecondary,
            modifier = Modifier.width(84.dp)
        )
        Slider(
            value = value.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = JskColors.Accent,
                activeTrackColor = JskColors.Accent,
                inactiveTrackColor = JskColors.SurfaceHighest
            )
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelSmall,
            color = JskColors.TextSecondary,
            modifier = Modifier.width(84.dp),
            textAlign = TextAlign.End,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) JskColors.Accent else JskColors.SurfaceHigh)
            .pressScale(0.94f, onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) Color.Black else JskColors.TextPrimary,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
