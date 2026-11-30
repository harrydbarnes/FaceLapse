package com.facelapse.app.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.facelapse.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.io.File

private const val REPO = "harrydbarnes/FaceLapse"
private data class Release(val tag: String, val notes: String, val asset: String)

@Suppress("DEPRECATION")
private fun verify(context: Context, apk: File) {
    val pm = context.packageManager
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val current = pm.getPackageInfo(context.packageName, flags)
    val candidate = requireNotNull(pm.getPackageArchiveInfo(apk.path, flags))
    require(candidate.packageName == current.packageName && PackageInfoCompat.getLongVersionCode(candidate) > PackageInfoCompat.getLongVersionCode(current))
    fun signers(info: PackageInfo) = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
        .orEmpty().map { it.toCharsString() }.toSet()
    val trusted = signers(current)
    require(trusted.isNotEmpty() && signers(candidate) == trusted)
}

private fun connection(url: String) = URL(url).openConnection().apply {
    connectTimeout = 15000
    readTimeout = 30000
}

@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Check for a stable GitHub release.") }
    var release by remember { mutableStateOf<Release?>(null) }
    var verified by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        status = "Installer closed. You can retry the update."
    }
    Text("FaceLapse ${BuildConfig.VERSION_NAME} · GitHub")
    Text(status)
    Button(enabled = !busy, onClick = {
        busy = true
        release = null
        verified = null
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val json = connection("https://api.github.com/repos/$REPO/releases/latest").getInputStream().bufferedReader().use { JSONObject(it.readText()) }
                    require(!json.getBoolean("draft") && !json.getBoolean("prerelease"))
                    val tag = json.getString("tag_name")
                    val parts = Regex("""v(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})""").matchEntire(tag)?.groupValues ?: error("Invalid tag")
                    if (parts[1].toInt()*1_000_000 + parts[2].toInt()*1000 + parts[3].toInt() <= BuildConfig.VERSION_CODE) return@withContext null
                    val asset = "https://github.com/$REPO/releases/download/$tag/FaceLapse.apk"
                    val assets = json.getJSONArray("assets")
                    require((0 until assets.length()).any { assets.getJSONObject(it).getString("browser_download_url") == asset })
                    Release(tag, json.optString("body").take(4000), asset)
                }
                release = result
                status = result?.let { "${it.tag}\n${it.notes}" } ?: "Up to date"
            } catch (_: Exception) { status = "Could not check for updates. Check your connection and retry." }
            finally { busy = false }
        }
    }) { Text("Check for updates") }
    release?.let { update ->
        Button(enabled = !busy, onClick = {
            val ready = verified
            if (ready == null) {
                busy = true
                scope.launch {
                    try {
                        verified = withContext(Dispatchers.IO) {
                            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                            val file = File.createTempFile("release-", ".apk", dir)
                            try {
                                connection(update.asset).getInputStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                                verify(context, file)
                                file
                            } catch (e: Exception) { file.delete(); throw e }
                        }
                        status = "Update verified. Android will ask you to confirm installation."
                    } catch (_: Exception) { status = "Download or signature verification failed. Retry the download." }
                    finally { busy = false }
                }
            } else {
                try {
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                        status = "Allow installation from FaceLapse, then tap Install."
                    } else {
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", ready)
                        installer.launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }
                } catch (_: Exception) { status = "Installer unavailable. Please retry." }
            }
        }) { Text(if (verified == null) "Download and verify" else "Install update") }
    }
}
