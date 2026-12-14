package com.custom.gta5launcher

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefs by lazy { getSharedPreferences("gta5_launcher_prefs", Context.MODE_PRIVATE) }

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
            }

            val docFile = DocumentFile.fromTreeUri(this, uri)
            val folderName = docFile?.name ?: "GTA5"
            val readablePath = uri.lastPathSegment?.replace("primary:", "/storage/emulated/0/") ?: uri.toString()

            prefs.edit()
                .putString("game_uri", uri.toString())
                .putString("game_path", readablePath)
                .putString("folder_name", folderName)
                .apply()

            runOnUiThread {
                webView.evaluateJavascript("window.onNativeFolderSelected(${JSONObject.quote(readablePath)}, ${JSONObject.quote(folderName)})", null)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(LauncherBridge(), "AndroidLauncher")
        }

        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    inner class LauncherBridge {

        @JavascriptInterface
        fun getSavedPath(): String {
            return prefs.getString("game_path", "") ?: ""
        }

        @JavascriptInterface
        fun openFolderPicker() {
            runOnUiThread {
                folderPickerLauncher.launch(null)
            }
        }

        @JavascriptInterface
        fun clearSavedFolder() {
            prefs.edit().remove("game_uri").remove("game_path").remove("folder_name").apply()
        }

        @JavascriptInterface
        fun launchGame(mode: String, graphics: String, modsJson: String) {
            val savedUriStr = prefs.getString("game_uri", null)
            val savedPath = prefs.getString("game_path", "") ?: ""

            runOnUiThread {
                if (savedUriStr.isNullOrEmpty()) {
                    Toast.makeText(this@MainActivity, "Сначала выберите папку с GTA 5!", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }

                // Попытка запустить установленный пакет игры/клиента, если он есть на устройстве,
                // или открыть директорию/передать параметры запуска.
                val knownPackages = listOf(
                    "com.rockstargames.gtav",
                    "com.gta5.mobile",
                    "com.winlator",
                    "com.termux.x11"
                )

                var launched = false
                for (pkg in knownPackages) {
                    val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        launchIntent.putExtra("GAME_PATH", savedPath)
                        launchIntent.putExtra("GAME_URI", savedUriStr)
                        launchIntent.putExtra("GAME_MODE", mode)
                        launchIntent.putExtra("GRAPHICS_PRESET", graphics)
                        launchIntent.putExtra("ACTIVE_MODS", modsJson)
                        startActivity(launchIntent)
                        launched = true
                        break
                    }
                }

                if (!launched) {
                    // Открываем выбранную папку игры через системный проводник, если внешний клиент не установлен
                    try {
                        val openFolderIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(savedUriStr), "vnd.android.document/directory")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(openFolderIntent)
                    } catch (_: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "Запуск GTA 5 ($mode) из $savedPath",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }
}
