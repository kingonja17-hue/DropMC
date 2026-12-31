package com.russoviller.cryogenic.ui.screens.dropmc

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.russoviller.cryogenic.viewmodel.ModpackImportViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DropMCOverlay(
    modpackImportViewModel: ModpackImportViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDropMC by rememberSaveable { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        filePathCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        filePathCallback = null
    }

    BackHandler(enabled = showDropMC) {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            showDropMC = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showDropMC) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            allowFileAccess = true
                            allowContentAccess = true
                            mediaPlaybackRequiresUserGesture = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                        }

                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                webView: WebView?,
                                callback: ValueCallback<Array<Uri>>?,
                                params: FileChooserParams?
                            ): Boolean {
                                filePathCallback?.onReceiveValue(null)
                                filePathCallback = callback
                                val acceptTypes = params?.acceptTypes
                                    ?.filter { it.isNotBlank() }
                                    ?.toTypedArray()
                                    ?.takeIf { it.isNotEmpty() }
                                    ?: arrayOf("*/*")
                                runCatching {
                                    filePickerLauncher.launch(acceptTypes)
                                }.onFailure {
                                    filePathCallback?.onReceiveValue(null)
                                    filePathCallback = null
                                }
                                                            return true
                        }
                    }
                    addJavascriptInterface(object {
                            @JavascriptInterface
                            fun openLauncher() {
                                scope.launch(Dispatchers.Main) {
                                    showDropMC = false
                                }
                            }

                            @JavascriptInterface
                            fun importModpack(fileName: String, dataUrl: String) {
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        val cleanBase64 = dataUrl.substringAfter(",", dataUrl)
                                        val bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
                                        val safeName = fileName.ifBlank { "dropmc_pack.mrpack" }
                                        val dir = File(ctx.cacheDir, "dropmc_packs").apply { mkdirs() }
                                        val outFile = File(dir, safeName)
                                        outFile.writeBytes(bytes)
                                        val fileUri = Uri.fromFile(outFile)

                                        withContext(Dispatchers.Main) {
                                            showDropMC = false
                                            modpackImportViewModel.import(
                                                context = ctx,
                                                uri = fileUri
                                            )
                                        }
                                    }.onFailure { err ->
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(
                                                ctx,
                                                "Error al importar modpack: ${err.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }

                            @JavascriptInterface
                            fun importModpackUrl(urlStr: String, fileName: String) {
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(
                                                ctx,
                                                "Descargando $fileName...",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        val safeName = fileName.ifBlank { "dropmc_pack.mrpack" }
                                        val dir = File(ctx.cacheDir, "dropmc_packs").apply { mkdirs() }
                                        val outFile = File(dir, safeName)
                                        URL(urlStr).openStream().use { input ->
                                            outFile.outputStream().use { output ->
                                                input.copyTo(output)
                                            }
                                        }
                                        val fileUri = Uri.fromFile(outFile)

                                        withContext(Dispatchers.Main) {
                                            showDropMC = false
                                            modpackImportViewModel.import(
                                                context = ctx,
                                                uri = fileUri
                                            )
                                        }
                                    }.onFailure { err ->
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(
                                                ctx,
                                                "Error al descargar enlace: ${err.message}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                }
                            }
                        }, "DropMCBridge")

                        loadUrl("file:///android_asset/dropmc/index.html")
                        webViewRef = this
                    }
                },
                update = { webViewRef = it }
            )
        } else {
            Button(
                onClick = { showDropMC = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 12.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF10B981),
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "DropMC",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
