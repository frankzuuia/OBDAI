package com.frkqr.obdai

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import com.frkqr.obdai.data.local.ObdAiOfflineDatabase
import com.frkqr.obdai.hardware.AutoScannerDiscoveryEngine
import com.frkqr.obdai.hardware.UniversalScannerConnectionManager
import com.frkqr.obdai.security.AndroidKeystoreSecretStore
import com.frkqr.obdai.sync.OfflineFirstDiagnosticRepository
import com.frkqr.obdai.ui.ObdAiRootApp
import com.frkqr.obdai.ui.viewmodel.ObdAiCockpitController
import java.io.ByteArrayOutputStream

class MainActivity : ComponentActivity() {

    private lateinit var offlineDatabase: ObdAiOfflineDatabase
    private lateinit var cockpitController: ObdAiCockpitController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        offlineDatabase = ObdAiOfflineDatabase.buildPersistent(applicationContext)
        val repository = OfflineFirstDiagnosticRepository(offlineDatabase)
        val scannerManager = UniversalScannerConnectionManager(applicationContext)
        val discoveryEngine = AutoScannerDiscoveryEngine(applicationContext)
        val keystoreStore = AndroidKeystoreSecretStore(applicationContext)

        cockpitController = ObdAiCockpitController(
            scannerManager = scannerManager,
            discoveryEngine = discoveryEngine,
            offlineRepository = repository,
            keystoreStore = keystoreStore
        )
        cockpitController.restorePersistedSession()
        handleDeepLinkIntent(intent)

        setContent {
            val permissionsLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { /* Granted permissions handled seamlessly on action */ }

            val cameraLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.TakePicturePreview()
            ) { bitmap: Bitmap? ->
                if (bitmap != null) {
                    val out = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
                    cockpitController.analyzeEngineBayPhoto(out.toByteArray())
                }
            }

            val pdfPickerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes != null && bytes.isNotEmpty()) {
                        val lastSeg = uri.lastPathSegment?.substringAfterLast('/') ?: "manual_taller.pdf"
                        val cleanName = if (lastSeg.endsWith(".pdf", ignoreCase = true)) lastSeg else "$lastSeg.pdf"
                        cockpitController.uploadManualPdf(
                            fileName = cleanName,
                            title = cleanName.removeSuffix(".pdf"),
                            pdfBytes = bytes
                        )
                    }
                }
            }

            LaunchedEffect(Unit) {
                val perms = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    perms.add(Manifest.permission.BLUETOOTH_SCAN)
                    perms.add(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    perms.add(Manifest.permission.ACCESS_FINE_LOCATION)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                permissionsLauncher.launch(perms.toTypedArray())
            }

            ObdAiRootApp(
                controller = cockpitController,
                onRequestEngineBayCamera = { cameraLauncher.launch(null) },
                onPickManualPdf = { pdfPickerLauncher.launch("application/pdf") },
                onLaunchExternalUrl = { url ->
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "com.frkqr.obdai" || data.path?.startsWith("/auth") == true) {
            cockpitController.handleOAuthCallbackUri(data.toString())
        }
    }

    override fun onDestroy() {
        if (::offlineDatabase.isInitialized) {
            offlineDatabase.close()
        }
        super.onDestroy()
    }
}
