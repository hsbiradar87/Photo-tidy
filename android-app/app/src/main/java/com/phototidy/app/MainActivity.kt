package com.phototidy.app

import android.Manifest
import android.app.Activity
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
            PhotoTidyApp(vm, onAskPermission = ::askPermission)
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
