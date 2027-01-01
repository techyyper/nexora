package com.kyy.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object EditMode { var on by mutableStateOf(false) }

@Composable
fun EditOverlay(onWallpapers: () -> Unit, onHome: () -> Unit, onWidgets: () -> Unit, onSettings: () -> Unit) {
    BackHandler { EditMode.on = false }
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Text("Готово", color = Color.White, fontSize = 16.sp,
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).clip(CircleShape)
                .background(Color.Black.copy(.35f)).clickable { EditMode.on = false }.padding(horizontal = 16.dp, vertical = 8.dp))
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(
                Triple("Обои", Icons.Rounded.Create, onWallpapers), Triple("Главная", Icons.Rounded.Home, onHome),
                Triple("Виджеты", Icons.Rounded.Add, onWidgets), Triple("Настройки", Icons.Rounded.Settings, onSettings)
            ).forEach { (name, icon, action) ->
                Column(Modifier.clickable { EditMode.on = false; action() }.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, name, tint = Color.White, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(name, color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}
