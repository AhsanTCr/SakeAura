package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.ReaderBlockKind
import com.example.browser.ReaderModeState
import com.example.data.AppThemeMode
import com.example.data.ReaderTheme
import kotlin.math.roundToInt

@Composable
fun ReaderModeScreen(
    state: ReaderModeState,
    appThemeMode: AppThemeMode,
    fontScale: Float,
    readerTheme: ReaderTheme,
    onChangeFontScale: (Float) -> Unit,
    onSelectReaderTheme: (ReaderTheme) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var showStyleControls by remember { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    val useDarkApp = when (appThemeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val backgroundColor: Color
    val primaryTextColor: Color
    val secondaryTextColor: Color
    val accentColor: Color
    val surfaceColor: Color

    when (readerTheme) {
        ReaderTheme.SEPIA -> {
            backgroundColor = Color(0xFFF6EFE2)
            primaryTextColor = Color(0xFF33291E)
            secondaryTextColor = Color(0xFF6B5B4A)
            accentColor = Color(0xFF8C5A2B)
            surfaceColor = Color(0xFFEDE2CE)
        }
        ReaderTheme.DARK -> {
            backgroundColor = Color(0xFF121417)
            primaryTextColor = Color(0xFFE7EAEE)
            secondaryTextColor = Color(0xFF9AA3AE)
            accentColor = Color(0xFF8BB8FF)
            surfaceColor = Color(0xFF1C2026)
        }
        ReaderTheme.AUTO -> {
            backgroundColor = if (useDarkApp) Color(0xFF121417) else MaterialTheme.colorScheme.background
            primaryTextColor = MaterialTheme.colorScheme.onBackground
            secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            accentColor = MaterialTheme.colorScheme.primary
            surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        }
    }

    val listState = rememberLazyListState()
    val scrollProgress by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (total - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
    }

    Scaffold(
        containerColor = backgroundColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Surface(color = backgroundColor, tonalElevation = 0.dp) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("reader_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Close Reader Mode",
                                tint = primaryTextColor
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                text = when (state) {
                                    is ReaderModeState.Ready -> state.article.siteHost
                                    is ReaderModeState.Loading -> "Preparing Reader…"
                                    is ReaderModeState.Error -> "Reader Mode"
                                    ReaderModeState.Idle -> "Reader Mode"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = primaryTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (state is ReaderModeState.Ready) {
                                val cachedLabel = if (state.article.isFromOfflineCache) " • Offline" else ""
                                Text(
                                    text = "${state.article.readTimeMinutes} min read$cachedLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryTextColor,
                                    maxLines = 1
                                )
                            }
                        }
                        IconButton(
                            onClick = { showStyleControls = !showStyleControls },
                            modifier = Modifier.testTag("reader_text_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FormatSize,
                                contentDescription = "Adjust text size and theme",
                                tint = if (showStyleControls) accentColor else primaryTextColor
                            )
                        }
                    }

                    if (state is ReaderModeState.Ready) {
                        LinearProgressIndicator(
                            progress = { scrollProgress },
                            color = accentColor,
                            trackColor = secondaryTextColor.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                        )
                    } else {
                        HorizontalDivider(color = secondaryTextColor.copy(alpha = 0.18f))
                    }

                    AnimatedVisibility(visible = showStyleControls) {
                        Surface(
                            color = surfaceColor,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Text Size",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = primaryTextColor
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        IconButton(
                                            onClick = { onChangeFontScale((fontScale - 0.1f).coerceIn(0.85f, 1.6f)) },
                                            enabled = fontScale > 0.86f,
                                            modifier = Modifier.testTag("reader_font_decrease")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Remove,
                                                contentDescription = "Decrease text size",
                                                tint = primaryTextColor
                                            )
                                        }
                                        Text(
                                            text = "${(fontScale * 100f).roundToInt()}%",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = primaryTextColor,
                                            modifier = Modifier.widthIn(min = 48.dp)
                                        )
                                        IconButton(
                                            onClick = { onChangeFontScale((fontScale + 0.1f).coerceIn(0.85f, 1.6f)) },
                                            enabled = fontScale < 1.59f,
                                            modifier = Modifier.testTag("reader_font_increase")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Add,
                                                contentDescription = "Increase text size",
                                                tint = primaryTextColor
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReaderTheme.entries.forEach { themeOption ->
                                        FilterChip(
                                            selected = readerTheme == themeOption,
                                            onClick = { onSelectReaderTheme(themeOption) },
                                            label = { Text(themeOption.displayName, maxLines = 1) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("reader_theme_${themeOption.name}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            when (state) {
                is ReaderModeState.Loading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = accentColor)
                        Text(
                            text = "Cleaning up article…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTextColor
                        )
                    }
                }

                is ReaderModeState.Error -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Reader Mode unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            color = primaryTextColor
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = secondaryTextColor
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onRetry,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("reader_retry_button")
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                is ReaderModeState.Ready -> {
                    val bodyFontSp = (17f * fontScale).sp
                    val bodyLineHeightSp = (17f * fontScale * 1.58f).sp
                    val headingFontSp = (21f * fontScale).sp
                    val headingLineHeightSp = (21f * fontScale * 1.32f).sp
                    val titleFontSp = (26f * fontScale).sp
                    val titleLineHeightSp = (26f * fontScale * 1.24f).sp

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 680.dp)
                            .fillMaxWidth()
                            .testTag("reader_content_list")
                    ) {
                        item(key = "reader_header") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = state.article.title,
                                    fontSize = titleFontSp,
                                    lineHeight = titleLineHeightSp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryTextColor
                                )
                                Text(
                                    text = "${state.article.siteHost} • ${state.article.readTimeMinutes} min read",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = secondaryTextColor
                                )
                                Spacer(Modifier.height(4.dp))
                                HorizontalDivider(color = secondaryTextColor.copy(alpha = 0.22f))
                            }
                        }

                        items(state.article.blocks) { block ->
                            when (block.kind) {
                                ReaderBlockKind.HEADING -> {
                                    Text(
                                        text = block.text,
                                        fontSize = headingFontSp,
                                        lineHeight = headingLineHeightSp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryTextColor,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                }
                                ReaderBlockKind.QUOTE -> {
                                    Surface(
                                        color = surfaceColor,
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = block.text,
                                            fontSize = bodyFontSp,
                                            lineHeight = bodyLineHeightSp,
                                            fontStyle = FontStyle.Italic,
                                            color = secondaryTextColor,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                        )
                                    }
                                }
                                ReaderBlockKind.BULLET -> {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "•",
                                            fontSize = bodyFontSp,
                                            lineHeight = bodyLineHeightSp,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor,
                                            modifier = Modifier.padding(end = 10.dp)
                                        )
                                        Text(
                                            text = block.text,
                                            fontSize = bodyFontSp,
                                            lineHeight = bodyLineHeightSp,
                                            color = primaryTextColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                ReaderBlockKind.PARAGRAPH -> {
                                    Text(
                                        text = block.text,
                                        fontSize = bodyFontSp,
                                        lineHeight = bodyLineHeightSp,
                                        color = primaryTextColor
                                    )
                                }
                            }
                        }

                        item(key = "reader_footer") {
                            Spacer(Modifier.height(24.dp))
                            HorizontalDivider(color = secondaryTextColor.copy(alpha = 0.2f))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "End of article",
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryTextColor
                            )
                        }
                    }
                }

                ReaderModeState.Idle -> Unit
            }
        }
    }
}
