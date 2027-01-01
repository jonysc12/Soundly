package com.soundly.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Preview(showBackground = true, backgroundColor = 0xFF060608, name = "Now Playing (4x2, Soundly v3)")
@Composable
fun WideWidgetPreview() {
    Box(
        modifier = Modifier
            .width(360.dp)
            .height(176.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.linearGradient(listOf(Color(0xFF6B3E22), Color(0xFF281911), Color(0xFF140D0A)))
            )
            .padding(18.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFD97706), Color(0xFF7C2D12)))),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Blinding Lights", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("The Weeknd", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1)
                }
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f), modifier = Modifier.size(36.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.FavoriteBorder, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.24f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Color.White),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("2:08", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text("-1:13", color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Shuffle, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(19.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(30.dp))
                    Icon(Icons.Rounded.Pause, null, tint = Color.White, modifier = Modifier.size(36.dp))
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Icon(Icons.Rounded.Repeat, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF060608, name = "QuickBar MiniPlayer (4x1, Soundly v3)")
@Composable
fun QuickBarPreview() {
    Row(
        modifier = Modifier.width(360.dp).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF252A36).copy(alpha = 0.94f))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF4C5162), Color(0xFF222530)))),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("A&W", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("Lana Del Rey", color = Color.White.copy(alpha = 0.68f), fontSize = 12.sp)
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(2.5.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color(0xFF252A36).copy(alpha = 0.94f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color.White, modifier = Modifier.size(23.dp))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF060608, name = "Playlists Bento (4x2, Soundly v3)")
@Composable
fun PlaylistsBentoPreview() {
    Box(
        modifier = Modifier
            .width(360.dp)
            .height(180.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF0E0E10))
            .padding(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(Color(0xFF2C2C34)))
                Spacer(Modifier.width(9.dp))
                Column {
                    Text("Your Playlists", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("Jnys · YouTube Music", color = Color(0xFF7D7D87), fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewTile(Modifier.weight(1f), "Liked Songs", "42 songs", liked = true)
                PreviewTile(Modifier.weight(1f), "in the sky", "18 songs", liked = false)
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewTile(Modifier.weight(1f), "my way", "25 songs", liked = false)
                PreviewTile(Modifier.weight(1f), "Explore", "Library", liked = false)
            }
        }
    }
}

@Composable
private fun PreviewTile(modifier: Modifier, title: String, subtitle: String, liked: Boolean) {
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1A1A1E))
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(
                    if (liked) Brush.linearGradient(listOf(Color(0xFF9C6BFF), Color(0xFF3E7BFA)))
                    else Brush.linearGradient(listOf(Color(0xFF3A4150), Color(0xFF242832)))
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (liked) Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(9.dp))
        Column {
            Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subtitle, color = Color(0xFFB3B3BC), fontSize = 10.sp, maxLines = 1)
        }
    }
}
