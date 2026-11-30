package com.facelapse.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.facelapse.app.BuildConfig
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability

@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val manager = remember { AppUpdateManagerFactory.create(context) }
    var status by remember { mutableStateOf("Check Google Play for updates.") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        status = "Update flow closed. You can check again."
    }
    Text("FaceLapse ${BuildConfig.VERSION_NAME} · Google Play")
    Text(status)
    Button(onClick = {
        status = "Checking Google Play…"
        manager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE || info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                val started = manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build())
                status = if (started) "Update available" else "Open Google Play to update."
            } else status = "Up to date"
        }.addOnFailureListener { status = "Could not check. Check your connection and Google Play account." }
    }) { Text("Check for updates") }
}
