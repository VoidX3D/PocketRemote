package dev.voidx3d.pocketremote

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Built-in offline viewer for text, Markdown, code, PDF, office files, e-books and images. */
class DocumentViewerActivity : ComponentActivity() {
    companion object {
        fun start(context: Context, uri: Uri, name: String, mime: String?) {
            val intent = Intent(context, DocumentViewerActivity::class.java).apply {
                data = uri
                putExtra("name", name)
                putExtra("mime", mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null) {
            finish()
            return
        }
        val name = intent.getStringExtra("name")?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
        val mime = intent.getStringExtra("mime")
        setContent {
            val appearance = remember { loadAppearance(AppPrefs.get(applicationContext)) }
            PocketRemoteTheme(appearance) {
                DocumentViewerScreen(uri = uri, name = name, mime = mime, onBack = { finish() })
            }
        }
    }
}

@Composable
private fun DocumentViewerScreen(uri: Uri, name: String, mime: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val isPdf = remember(name, mime, uri) {
        val ext = name.substringAfterLast('.', "").lowercase()
        ext == "pdf" || mime?.lowercase() == "application/pdf" ||
            context.contentResolver.getType(uri)?.lowercase() == "application/pdf"
    }
    var loading by remember { mutableStateOf(true) }
    var parsed by remember { mutableStateOf<ParsedDocument?>(null) }
    var pageIndex by rememberSaveable { mutableIntStateOf(0) }
    var pdfPage by rememberSaveable { mutableIntStateOf(0) }
    var pdfPageCount by remember { mutableIntStateOf(0) }
    var pdfBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pdfError by remember { mutableStateOf<String?>(null) }

    BackHandler { onBack() }

    LaunchedEffect(uri, name, mime, isPdf) {
        if (isPdf) return@LaunchedEffect
        loading = true
        parsed = withContext(Dispatchers.IO) { DocumentParsers.parse(context, uri, name, mime) }
        loading = false
    }
    LaunchedEffect(uri, isPdf, pdfPage) {
        if (!isPdf) return@LaunchedEffect
        loading = true
        try {
            val result = withContext(Dispatchers.IO) {
                val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("The PDF could not be opened.")
                val renderer = PdfRenderer(descriptor)
                try {
                    val count = renderer.pageCount
                    val safePage = pdfPage.coerceIn(0, (count - 1).coerceAtLeast(0))
                    val bitmap = if (count > 0) {
                        val page = renderer.openPage(safePage)
                        try {
                            Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888).also { bmp ->
                                bmp.eraseColor(AndroidColor.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        } finally {
                            page.close()
                        }
                    } else null
                    Pair(count, bitmap)
                } finally {
                    renderer.close()
                    descriptor.close()
                }
            }
            pdfPageCount = result.first
            if (result.first > 0 && pdfPage >= result.first) {
                pdfPage = result.first - 1
            }
            pdfBitmap = result.second
            pdfError = null
        } catch (error: Exception) {
            pdfError = error.message ?: "The PDF could not be rendered."
            pdfBitmap = null
        } finally {
            loading = false
        }
    }

    fun openExternal() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime ?: context.contentResolver.getType(uri) ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.viewer_open_external)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.media_no_handler, Toast.LENGTH_SHORT).show()
        }
    }

    val kindLabel = when (val doc = parsed) {
        is ParsedDocument.Html -> if (doc.markdown) stringResource(R.string.viewer_markdown) else stringResource(R.string.viewer_text)
        is ParsedDocument.Paged -> if (doc.kind == PagedKind.SLIDES) stringResource(R.string.viewer_slides) else stringResource(R.string.viewer_document)
        is ParsedDocument.Raster -> stringResource(R.string.viewer_image)
        is ParsedDocument.Pdf -> stringResource(R.string.viewer_pdf)
        is ParsedDocument.Unsupported -> stringResource(R.string.viewer_document)
        null -> if (isPdf) stringResource(R.string.viewer_pdf) else stringResource(R.string.viewer_document)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        kindLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = { openExternal() }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, stringResource(R.string.viewer_open_external))
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text(
                                stringResource(R.string.viewer_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    isPdf -> PdfContent(
                        bitmap = pdfBitmap,
                        error = pdfError,
                        page = pdfPage,
                        pageCount = pdfPageCount,
                        onPrevious = { if (pdfPage > 0) pdfPage-- },
                        onNext = { if (pdfPage + 1 < pdfPageCount) pdfPage++ },
                        onOpenExternal = { openExternal() },
                    )
                    else -> when (val doc = parsed) {
                        is ParsedDocument.Html -> HtmlContent(doc.html)
                        is ParsedDocument.Paged -> PagedContent(
                            doc = doc,
                            pageIndex = pageIndex.coerceIn(0, (doc.sections.size - 1).coerceAtLeast(0)),
                            onPage = { pageIndex = it },
                        )
                        is ParsedDocument.Raster -> RasterContent(doc.bitmap)
                        is ParsedDocument.Unsupported -> UnsupportedContent(doc.detail) { openExternal() }
                        is ParsedDocument.Pdf -> Unit
                        null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HtmlContent(html: String) {
    key(html) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(AndroidColor.TRANSPARENT)
                    settings.apply {
                        javaScriptEnabled = false
                        domStorageEnabled = false
                        databaseEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        builtInZoomControls = true
                        displayZoomControls = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        setSupportZoom(true)
                    }
                    isVerticalScrollBarEnabled = true
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            },
            onRelease = { view -> view.destroy() },
        )
    }
}

@Composable
private fun PagedContent(
    doc: ParsedDocument.Paged,
    pageIndex: Int,
    onPage: (Int) -> Unit,
) {
    val section = doc.sections.getOrNull(pageIndex)
    val scroll = rememberScrollState()
    LaunchedEffect(pageIndex) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (section?.title != null) {
                Text(
                    section.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (section == null || section.lines.isEmpty()) {
                Text(
                    stringResource(R.string.viewer_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                section.lines.forEach { line ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            line,
                            style = if (doc.kind == PagedKind.SLIDES && doc.sections.size == 1) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            fontFamily = if (doc.kind == PagedKind.DOCUMENT && section.lines.size > 12) FontFamily.Monospace else FontFamily.Default,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (doc.sections.size > 1) {
            PageNavigation(
                pageIndex = pageIndex,
                pageCount = doc.sections.size,
                onPrevious = { onPage((pageIndex - 1).coerceAtLeast(0)) },
                onNext = { onPage((pageIndex + 1).coerceAtMost(doc.sections.size - 1)) },
            )
        }
    }
}

@Composable
private fun PdfContent(
    bitmap: Bitmap?,
    error: String?,
    page: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    if (error != null) {
        ViewerError(title = stringResource(R.string.viewer_error_title), body = error, onOpenExternal = onOpenExternal)
        return
    }
    if (bitmap == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.viewer_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val scroll = rememberScrollState()
    LaunchedEffect(page) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.viewer_page, page + 1, pageCount),
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow),
            )
            Spacer(Modifier.height(12.dp))
        }
        if (pageCount > 1) {
            PageNavigation(
                pageIndex = page,
                pageCount = pageCount,
                onPrevious = onPrevious,
                onNext = onNext,
            )
        }
    }
}

@Composable
private fun PageNavigation(
    pageIndex: Int,
    pageCount: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onPrevious,
                enabled = pageIndex > 0,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.ChevronLeft, null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.viewer_previous_page))
            }
            Text(
                stringResource(R.string.viewer_page, pageIndex + 1, pageCount),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onNext,
                enabled = pageIndex + 1 < pageCount,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.viewer_next_page))
                Icon(Icons.Outlined.ChevronRight, null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun RasterContent(bitmap: Bitmap) {
    Box(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow),
        )
    }
}

@Composable
private fun UnsupportedContent(detail: String?, onOpenExternal: () -> Unit) {
    ViewerError(
        title = stringResource(R.string.viewer_unsupported_title),
        body = detail ?: stringResource(R.string.viewer_unsupported_body),
        onOpenExternal = onOpenExternal,
    )
}

@Composable
private fun ViewerError(title: String, body: String, onOpenExternal: () -> Unit) {
    Box(
        Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        PocketCard(contentPadding = 24.dp) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BrandIconTile(
                    Icons.Outlined.ErrorOutline,
                    container = MaterialTheme.colorScheme.errorContainer,
                    content = MaterialTheme.colorScheme.onErrorContainer,
                    size = 64.dp,
                    corner = 22.dp,
                    iconSize = 30.dp,
                )
                Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                FilledTonalButton(
                    onClick = onOpenExternal,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Outlined.Description, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.viewer_open_external))
                }
            }
        }
    }
}
