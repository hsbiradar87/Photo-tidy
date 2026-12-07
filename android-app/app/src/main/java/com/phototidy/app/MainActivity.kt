package com.phototidy.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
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
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.phototidy.app.data.FeatureStore
import com.phototidy.app.data.PickerClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.phototidy.app.ui.AppViewModel
import com.phototidy.app.ui.PhotoTidyApp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var lastBack = 0L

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

    /** Google's "allow Photo Tidy to see photos you pick" consent screen. */
    private val photosConsent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        try {
            val result = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data)
            result.accessToken?.let(::openPicker) ?: vm.pickerFailed("Google Photos access wasn't granted.")
        } catch (e: Exception) {
            vm.pickerFailed("Google Photos access wasn't granted.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Thumbnails for videos too.
        Coil.setImageLoader(ImageLoader.Builder(this).components { add(VideoFrameDecoder.Factory()) }.build())
        WeeklyScanWorker.schedule(this, FeatureStore.load(this).weeklyScan)
        MonthlyReminderWorker.schedule(this, FeatureStore.load(this).monthlyReminder)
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
            // Back goes up a screen; on the home screen, press back twice to leave the app.
            BackHandler(enabled = true) {
                if (!vm.back()) {
                    val now = System.currentTimeMillis()
                    if (now - lastBack < 2000) {
                        finish()
                    } else {
                        lastBack = now
                        Toast.makeText(this@MainActivity, "Press back again to exit", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            PhotoTidyApp(
                vm,
                onAskPermission = ::askPermission,
                onPickPhotos = ::pickFromGooglePhotos,
                onSignIn = ::signIn,
                onSignOut = ::signOut,
                onPickTakeout = { pickTakeout.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAccess()
    }

    /** Sign in with a Google account already on this phone (no password). */
    private fun signIn() {
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) {
            vm.signInFailed("Google sign-in isn't set up for this build yet.")
            return
        }
        lifecycleScope.launch {
            val cm = CredentialManager.create(this@MainActivity)
            try {
                val result = try {
                    cm.getCredential(
                        this@MainActivity,
                        GetCredentialRequest.Builder().addCredentialOption(
                            GetGoogleIdOption.Builder()
                                .setFilterByAuthorizedAccounts(false)
                                .setServerClientId(clientId)
                                .setAutoSelectEnabled(true)
                                .build(),
                        ).build(),
                    )
                } catch (e: NoCredentialException) {
                    cm.getCredential(
                        this@MainActivity,
                        GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build()).build(),
                    )
                }
                val c = result.credential
                if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val g = GoogleIdTokenCredential.createFrom(c.data)
                    vm.signedIn(g.id, g.displayName)
                } else {
                    vm.signInFailed("That account type isn't supported. Please choose a Google account.")
                }
            } catch (e: GetCredentialCancellationException) {
                // closed by the person
            } catch (e: GetCredentialException) {
                vm.signInFailed("Sign-in didn't work: ${e.message ?: e.type}")
            } catch (e: GoogleIdTokenParsingException) {
                vm.signInFailed("Sign-in didn't work: ${e.message}")
            }
        }
    }

    /** Ask Google for access to photos the person picks, then open Google's picker. */
    private fun pickFromGooglePhotos() {
        vm.pickerStarting(true)
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(PickerClient.SCOPE)))
            .build()
        Identity.getAuthorizationClient(this).authorize(request)
            .addOnSuccessListener { r ->
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) {
                    photosConsent.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    r.accessToken?.let(::openPicker) ?: vm.pickerFailed("Google Photos access wasn't granted.")
                }
            }
            .addOnFailureListener { e ->
                vm.pickerFailed("Couldn't connect to Google Photos: ${e.message}. See docs/GOOGLE_SIGN_IN.md (Picker API).")
            }
    }

    private fun openPicker(token: String) {
        lifecycleScope.launch {
            try {
                val session = withContext(Dispatchers.IO) { PickerClient(token).createSession() }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(session.pickerUri.trimEnd('/') + "/autoclose")))
                vm.pickerOpened(token, session.id)
            } catch (e: Exception) {
                vm.pickerFailed("Couldn't open Google Photos: ${e.message}")
            }
        }
    }

    private fun signOut() {
        vm.signOut()
        lifecycleScope.launch {
            runCatching { CredentialManager.create(this@MainActivity).clearCredentialState(ClearCredentialStateRequest()) }
        }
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
