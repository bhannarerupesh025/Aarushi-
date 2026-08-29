package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceBorder
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.VioletSecondary

data class QuickPrompt(
    val title: String,
    val command: String,
    val icon: ImageVector,
    val tintColor: Color
)

@Composable
fun QuickPromptBar(
    onPromptSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val prompts = listOf(
        QuickPrompt("WhatsApp kholo", "WhatsApp kholo.", Icons.Default.Chat, NeonEmerald),
        QuickPrompt("Open WhatsApp", "Open WhatsApp.", Icons.Default.Chat, NeonEmerald),
        QuickPrompt("Call Mummy", "Mummy ko call karo.", Icons.Default.Call, SaffronPrimary),
        QuickPrompt("Call 9876543210", "Call 9876543210.", Icons.Default.Call, CyanAccent),
        QuickPrompt("Open YouTube", "Open YouTube.", Icons.Default.PlayArrow, SaffronPrimary),
        QuickPrompt("Hindi mein baat karo", "Hindi mein baat karo.", Icons.Default.Language, SaffronPrimary),
        QuickPrompt("Talk in English", "Talk to me in English.", Icons.Default.Language, CyanAccent),
        QuickPrompt("Hinglish mein baat karo", "Hinglish mein baat karo.", Icons.Default.Language, VioletSecondary),
        QuickPrompt("Open Settings", "Open device settings.", Icons.Default.Settings, VioletSecondary)
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        prompts.forEach { item ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkSurface)
                    .border(1.dp, DarkSurfaceBorder, RoundedCornerShape(16.dp))
                    .clickable { onPromptSelected(item.command) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.title,
                    tint = item.tintColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = TextPrimary,
                        fontSize = 12.sp
                    )
                )
            }
        }
    }
}
