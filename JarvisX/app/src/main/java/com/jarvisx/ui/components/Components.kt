package com.jarvisx.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvisx.ui.theme.JX

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, content: LazyListScope.() -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.background(JX.bg),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, titleContentColor = JX.Text, navigationIconContentColor = JX.Text, actionIconContentColor = JX.Primary),
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun JCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(JX.Card)
        .border(1.dp, JX.Line, RoundedCornerShape(20.dp)).let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(16.dp)
    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun SectionTitle(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelSmall, color = JX.Text2, modifier = Modifier.padding(top = 8.dp, start = 4.dp))

@Composable
fun Pill(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun Muted(t: String, modifier: Modifier = Modifier) = Text(t, color = JX.Muted, style = MaterialTheme.typography.bodyMedium, modifier = modifier)

@Composable
fun KV(k: String, v: String?, note: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) { Text(k, style = MaterialTheme.typography.bodyMedium); if (note.isNotEmpty()) Text(note, color = JX.Muted, style = MaterialTheme.typography.labelSmall) }
        Text(v ?: "Not available", color = if (v == null) JX.Muted else JX.Text, fontWeight = if (v == null) FontWeight.Normal else FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = JX.Primary, contentColor = JX.OnPrimary)) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = JX.Primary, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.6f))) {
        Text(text, color = color)
    }
}

@Composable
fun Tile(icon: ImageVector, title: String, sub: String, modifier: Modifier = Modifier, tint: Color = JX.Cyan, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(JX.Card).border(1.dp, JX.Line, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(14.dp).heightIn(min = 96.dp)
            .semantics { contentDescription = "$title. $sub" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = JX.Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Animated "arc reactor" orb. [active] speeds up the rings; [level] (0-1) pulses with the microphone. */
@Composable
fun Orb(size: Dp, active: Boolean, level: Float = 0f, color: Color = JX.Cyan) {
    val t = rememberInfiniteTransition(label = "orb")
    val rot by t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (active) 2500 else 9000, easing = LinearEasing)), label = "rot")
    val pulse by t.animateFloat(0.92f, 1.04f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2
        val c = Offset(r, r)
        val s = pulse + level * 0.25f
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.55f), color.copy(alpha = 0.05f), Color.Transparent), c, r), r)
        drawCircle(color.copy(alpha = 0.9f), r * 0.28f * s, c)
        drawCircle((if (JX.isDark) Color.White else JX.Navy).copy(alpha = 0.7f), r * 0.12f * s, c)
        for (i in 0..2) {
            val rr = r * (0.48f + i * 0.14f)
            drawArc(color.copy(alpha = 0.8f - i * 0.2f), rot * (if (i % 2 == 0) 1 else -1) + i * 40, 250f - i * 50, false, Offset(c.x - rr, c.y - rr), androidx.compose.ui.geometry.Size(rr * 2, rr * 2), style = Stroke(width = 3f + (2 - i)))
        }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "Confirm", danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = JX.Card2, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = if (danger) JX.Red else JX.Primary) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = JX.Muted) } })
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = JX.Muted, modifier = Modifier.size(48.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Muted(text)
    }
}
