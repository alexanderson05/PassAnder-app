package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.EntryType
import com.example.ui.theme.LocalPassAnderColors

@Composable
fun PassAnderAtmosphereBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalPassAnderColors.current
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ext.neonEmeraldGlow, Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.08f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.15f, size.height * 0.08f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(ext.neonVioletGlow, Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.35f),
                        radius = size.maxDimension * 0.5f
                    ),
                    radius = size.maxDimension * 0.5f,
                    center = Offset(size.width * 0.9f, size.height * 0.35f)
                )
            },
        content = content
    )
}

@Composable
fun GlassMetallicCard(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalPassAnderColors.current
    val shape = RoundedCornerShape(22.dp)
    val borderBrush = if (accentColor != null) {
        Brush.linearGradient(
            listOf(accentColor.copy(alpha = 0.55f), ext.glassBorder)
        )
    } else {
        Brush.linearGradient(listOf(ext.glassBorder, ext.glassBorder.copy(alpha = 0.45f)))
    }

    val cardModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                listOf(ext.metallicTop.copy(alpha = 0.92f), ext.metallicBottom.copy(alpha = 0.92f))
            )
        )
        .border(BorderStroke(1.dp, borderBrush), shape)
        .let { m ->
            if (onClick != null) m.clickable(onClick = onClick) else m
        }
        .padding(padding)

    Column(modifier = cardModifier, content = content)
}

@Composable
fun EmeraldPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    testTag: String? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PassAnderTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            actions()
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}

fun entryTypeIcon(type: EntryType): ImageVector = when (type) {
    EntryType.WEBSITE -> PassAnderIcons.Language
    EntryType.EMAIL -> Icons.Filled.Email
    EntryType.GMAIL -> Icons.Filled.Email
    EntryType.SENSITIVE_NOTE -> PassAnderIcons.Notes
    EntryType.RECOVERY_CODE -> PassAnderIcons.Restore
    EntryType.SERVER_CREDENTIAL -> PassAnderIcons.Storage
    EntryType.API_KEY -> PassAnderIcons.Key
    EntryType.WIFI_PASSWORD -> PassAnderIcons.Wifi
    EntryType.CUSTOM -> Icons.Filled.Lock
}

@Composable
fun entryTypeLabel(type: EntryType): String = when (type) {
    EntryType.WEBSITE -> stringResource(R.string.type_website)
    EntryType.EMAIL -> stringResource(R.string.type_email)
    EntryType.GMAIL -> stringResource(R.string.type_gmail)
    EntryType.SENSITIVE_NOTE -> stringResource(R.string.type_note)
    EntryType.RECOVERY_CODE -> stringResource(R.string.type_recovery)
    EntryType.SERVER_CREDENTIAL -> stringResource(R.string.type_server)
    EntryType.API_KEY -> stringResource(R.string.type_api_key)
    EntryType.WIFI_PASSWORD -> stringResource(R.string.type_wifi)
    EntryType.CUSTOM -> stringResource(R.string.type_custom)
}

@Composable
fun EntryIconBadge(
    type: EntryType,
    modifier: Modifier = Modifier
) {
    val tint = when (type) {
        EntryType.WEBSITE, EntryType.WIFI_PASSWORD, EntryType.CUSTOM -> MaterialTheme.colorScheme.primary
        EntryType.API_KEY, EntryType.SERVER_CREDENTIAL, EntryType.RECOVERY_CODE -> MaterialTheme.colorScheme.secondary
        EntryType.EMAIL, EntryType.GMAIL, EntryType.SENSITIVE_NOTE -> MaterialTheme.colorScheme.tertiary
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = entryTypeIcon(type),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}
