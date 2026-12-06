package com.phototidy.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phototidy.app.ui.AppViewModel
import com.phototidy.app.ui.PhotoTidyApp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    private val systemDialog = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.onSystemResult(it.resultCode == Activity.RESULT_OK)
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshAccess()
    }

    /** System file picker for the Google Takeout .zip files (works for files on the phone and in Google Drive). */
    private val pickTakeout = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNullOrEmpty()) return@registerForActivityResult
        uris.forEach { u ->
            // Keep access after the app restarts, so background scans can read them.
            runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        vm.setTakeoutFiles(uris)
    }

    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Lets the background scan show its progress and "done" notifications (Android 13+).
        if (Build.VERSION.SDK_INT >= 33 && savedInstanceState == null &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            val request by vm.request.collectAsStateWithLifecycle()
            LaunchedEffect(request) {
                val r = request
                if (r != null && !r.launched) {
                    r.launched = true
                    systemDialog.launch(IntentSenderRequest.Builder(r.intent.intentSender).build())
                }
            }
            BackHandler(enabled = vm.state.collectAsStateWithLifecycle().value.stack.size > 1) { vm.back() }
            PhotoTidyApp(
                vm,
                onAskPermission = ::askPermission,
                onPickTakeout = { pickTakeout.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAccess()
    }

    private fun askPermission() {
        val perms = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permission.launch(perms)
    }
}
