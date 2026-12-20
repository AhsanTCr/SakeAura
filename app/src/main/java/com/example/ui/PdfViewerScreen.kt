package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class ActivePdfDocument(
    val uri: Uri,
    val title: String
)

private class PdfSessionHolder(
    private val pfd: ParcelFileDescriptor,
    val renderer: PdfRenderer
) {
    val mutex = Mutex()
    val pageCount: Int get() = renderer.pageCount

    fun close() {
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

private fun openPdfSession(context: Context, uri: Uri): Result<PdfSessionHolder> = runCatching {
    val pfd = when {
        uri.scheme == "file" -> {
            val file = File(requireNotNull(uri.path))
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        else -> {
            context.contentResolver.openFileDescriptor(uri, "r")
                ?: error("Unable to open PDF file descriptor.")
        }
    }
    PdfSessionHolder(pfd, PdfRenderer(pfd))
}

@Composable
fun PdfViewerScreen(
    pdfDoc: ActivePdfDocument,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var session by remember(pdfDoc.uri) { mutableStateOf<PdfSessionHolder?>(null) }
    var loadError by remember(pdfDoc.uri) { mutableStateOf<String?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var showJumpDialog by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }

    fun applyZoom(targetScale: Float) {
        val clamped = targetScale.coerceIn(1f, 3f)
        zoomScale = clamped
        if (clamped <= 1.02f) {
            panX = 0f
            panY = 0f
        } else {
            val maxPanX = containerSize.width * (clamped - 1f) / 2f
            val maxPanY = containerSize.height * (clamped - 1f) / 2f
            panX = panX.coerceIn(-maxPanX, maxPanX)
            panY = panY.coerceIn(-maxPanY, maxPanY)
        }
    }

    BackHandler(onBack = onClose)

    LaunchedEffect(pdfDoc.uri) {
        loadError = null
        session = null
        val opened = withContext(Dispatchers.IO) { openPdfSession(context, pdfDoc.uri) }
        opened.onSuccess { session = it }
            .onFailure { err -> loadError = err.message ?: "Unable to open PDF." }
    }

    DisposableEffect(session) {
        val current = session
        onDispose { current?.close() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("pdf_close_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close PDF")
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = (session?.pageCount ?: 0) > 1) { showJumpDialog = true }
                            .heightIn(min = 48.dp)
                            .testTag("pdf_jump_page_trigger"),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = pdfDoc.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        session?.let { holder ->
                            val jumpHint = if (holder.pageCount > 1) " • Tap to jump" else ""
                            Text(
                                text = "Page ${(currentPageIndex + 1).coerceAtMost(holder.pageCount)}/${holder.pageCount} • ${(zoomScale * 100).toInt()}%$jumpHint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = { applyZoom(zoomScale - 0.5f) },
                        enabled = zoomScale > 1.02f,
                        modifier = Modifier.testTag("pdf_zoom_out_button")
                    ) {
                        Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out")
                    }
                    IconButton(
                        onClick = { applyZoom(zoomScale + 0.5f) },
                        enabled = zoomScale < 2.98f,
                        modifier = Modifier.testTag("pdf_zoom_in_button")
                    ) {
                        Icon(Icons.Outlined.ZoomIn, contentDescription = "Zoom in")
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                val shareUri = if (pdfDoc.uri.scheme == "file") {
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        File(requireNotNull(pdfDoc.uri.path))
                                    )
                                } else {
                                    pdfDoc.uri
                                }
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(shareUri, "application/pdf")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(Intent.createChooser(intent, "Open PDF externally"))
                            }
                        },
                        modifier = Modifier.testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = "Open externally")
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            when {
                loadError != null -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                Icons.Outlined.PictureAsPdf,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text("Could not open PDF", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                loadError.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                session == null -> {
                    CircularProgressIndicator()
                }
                session!!.pageCount == 0 -> {
                    Text("This PDF has no pages.", style = MaterialTheme.typography.bodyMedium)
                }
                else -> {
                    val activeHolder = session!!
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                            .onSizeChanged { containerSize = it }
                            .pointerInput(activeHolder) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (zoomScale > 1.15f) applyZoom(1f) else applyZoom(2f)
                                    }
                                )
                            }
                            .pointerInput(activeHolder) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val nextScale = (zoomScale * zoom).coerceIn(1f, 3f)
                                    val scaleChanged = kotlin.math.abs(zoom - 1f) > 0.005f
                                    if (scaleChanged || nextScale > 1.02f) {
                                        zoomScale = nextScale
                                        if (nextScale <= 1.02f) {
                                            panX = 0f
                                            panY = 0f
                                        } else {
                                            val maxPanX = containerSize.width * (nextScale - 1f) / 2f
                                            val maxPanY = containerSize.height * (nextScale - 1f) / 2f
                                            panX = (panX + pan.x).coerceIn(-maxPanX, maxPanX)
                                            panY = (panY + pan.y).coerceIn(-maxPanY, maxPanY)
                                        }
                                    }
                                }
                            }
                    ) {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = zoomScale <= 1.05f,
                            contentPadding = PaddingValues(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panX
                                    translationY = panY
                                }
                        ) {
                            items(count = activeHolder.pageCount, key = { it }) { pageIdx ->
                                PdfPageItem(
                                    holder = activeHolder,
                                    pageIndex = pageIdx
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val activeHolder = session
    if (showJumpDialog && activeHolder != null && activeHolder.pageCount > 1) {
        var pageInput by remember { mutableStateOf((currentPageIndex + 1).coerceAtMost(activeHolder.pageCount).toString()) }
        val parsedPage = pageInput.toIntOrNull()
        val isValid = parsedPage != null && parsedPage in 1..activeHolder.pageCount

        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to page") },
            text = {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { raw -> pageInput = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("Page (1–${activeHolder.pageCount})") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pdf_jump_page_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = (parsedPage ?: 1) - 1
                        showJumpDialog = false
                        applyZoom(1f)
                        coroutineScope.launch {
                            listState.animateScrollToItem(target.coerceIn(0, activeHolder.pageCount - 1))
                        }
                    },
                    enabled = isValid,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pdf_jump_page_go")
                ) {
                    Text("Go")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showJumpDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PdfPageItem(
    holder: PdfSessionHolder,
    pageIndex: Int
) {
    var bitmap by remember(holder, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(holder, pageIndex) { mutableFloatStateOf(0.77f) }
    val pageNumber = remember(pageIndex) { pageIndex + 1 }

    LaunchedEffect(holder, pageIndex) {
        val rendered = withContext(Dispatchers.IO) {
            holder.mutex.withLock {
                runCatching {
                    holder.renderer.openPage(pageIndex).use { page ->
                        val maxWidth = 1200
                        val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val targetH = (maxWidth * ratio).toInt().coerceIn(400, 2200)
                        val bmp = Bitmap.createBitmap(maxWidth, targetH, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(AndroidColor.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp to (page.width.toFloat() / page.height.toFloat().coerceAtLeast(1f))
                    }
                }.getOrNull()
            }
        }
        if (rendered != null) {
            bitmap = rendered.first
            aspect = rendered.second
        }
    }

    DisposableEffect(bitmap) {
        val bmp = bitmap
        onDispose {
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect.coerceIn(0.4f, 2.0f))
    ) {
        val currentBmp = bitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "PDF page $pageNumber",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        }
    }
}
