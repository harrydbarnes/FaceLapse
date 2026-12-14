package com.facelapse.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.facelapse.app.data.repository.dataStore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val dynamic = booleanPreferencesKey("wallpaper_colours")
private val wallpaper = compositionLocalOf { false }
private val daylight = lightColorScheme(
    primary = Color(0xff5142ae), primaryContainer = Color(0xffe8e1ff), onPrimaryContainer = Color(0xff261865),
    secondaryContainer = Color(0xffffdac5), onSecondaryContainer = Color(0xff512508),
    background = Color(0xfffffaf6), surface = Color(0xfffffaf6), surfaceContainer = Color(0xfff2edf9),
    onSurface = Color(0xff241f37), onBackground = Color(0xff241f37)
)
private val night = darkColorScheme(
    primary = Color(0xffc9bcff), onPrimary = Color(0xff29196a), primaryContainer = Color(0xff42368b),
    onPrimaryContainer = Color(0xffeee8ff), secondaryContainer = Color(0xff663a27),
    onSecondaryContainer = Color(0xffffdcca), background = Color(0xff15131c),
    surface = Color(0xff15131c), surfaceContainer = Color(0xff272331)
)

@Composable
fun WallpaperSetting() {
    if (Build.VERSION.SDK_INT < 31) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ListItem(headlineContent = { Text("Use wallpaper colours") }, trailingContent = {
        Switch(wallpaper.current, { enabled -> scope.launch { context.dataStore.edit { it[dynamic] = enabled } } })
    })
}

@Composable
fun FaceLapseTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val enabled by remember(context) { context.dataStore.data.map { it[dynamic] ?: false } }
        .collectAsStateWithLifecycle(false)
    val colours = when {
        enabled && Build.VERSION.SDK_INT >= 31 -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> night
        else -> daylight
    }
    CompositionLocalProvider(wallpaper provides enabled) {
        MaterialTheme(colorScheme = colours, typography = Typography,
            shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(26.dp),
                extraLarge = RoundedCornerShape(34.dp)), content = content)
    }
}
