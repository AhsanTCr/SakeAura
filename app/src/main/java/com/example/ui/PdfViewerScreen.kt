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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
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
    val listState = rememberLazyListState()

    val currentPageIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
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
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("pdf_close_button")) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close PDF")
                    }
                    Icon(
                        imageVector = Icons.Outlined.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pdfDoc.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        session?.let { holder ->
                            Text(
                                text = "Page ${(currentPageIndex + 1).coerceAtMost(holder.pageCount)} of ${holder.pageCount} • ${(zoomScale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f) },
                        enabled = zoomScale > 1f,
                        modifier = Modifier.testTag("pdf_zoom_out_button")
                    ) {
                        Icon(Icons.Outlined.ZoomOut, contentDescription = "Zoom out")
                    }
                    IconButton(
                        onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) },
                        enabled = zoomScale < 2.5f,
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
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.surfaceVariant)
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            Icons.Outlined.PictureAsPdf,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Could not open PDF", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            loadError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(count = activeHolder.pageCount, key = { it }) { pageIdx ->
                            PdfPageItem(
                                holder = activeHolder,
                                pageIndex = pageIdx,
                                zoomScale = zoomScale
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageItem(
    holder: PdfSessionHolder,
    pageIndex: Int,
    zoomScale: Float
) {
    var bitmap by remember(holder, pageIndex, zoomScale) { mutableStateOf<Bitmap?>(null) }
    var aspect by remember(holder, pageIndex) { mutableFloatStateOf(0.77f) }
    var pageNumber by remember(pageIndex) { mutableIntStateOf(pageIndex + 1) }

    LaunchedEffect(holder, pageIndex, zoomScale) {
        val rendered = withContext(Dispatchers.IO) {
            holder.mutex.withLock {
                runCatching {
                    holder.renderer.openPage(pageIndex).use { page ->
                        // Keep bitmaps crisp yet Android 7 RAM-safe
                        val maxWidth = (1080f * zoomScale).toInt().coerceIn(720, 2200)
                        val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val targetH = (maxWidth * ratio).toInt().coerceIn(400, 3200)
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
            // Recycle safely when page leaves composition to avoid Android 7 OOM
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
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
