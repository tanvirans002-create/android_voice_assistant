package tanvir.packages.MyFirstApp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {

    private val REQ_PERMS = 100

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme {
                SetupScreen(
                    onRequestPermissions = { requestNeededPermissions() },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
                    onOpenAppSettings = { openAppSettings() }
                )
            }
        }
    }

    private fun requestNeededPermissions() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.RECORD_AUDIO)

            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.READ_CONTACTS)
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this,
                needed.toTypedArray(),
                REQ_PERMS
            )
        }
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = android.net.Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }
}

@Composable
private fun SetupScreen(
    onRequestPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Voice Assistant Setup", style = MaterialTheme.typography.headlineSmall)

        Text(
            "1) Grant Microphone + Contacts permission.\n" +
                    "2) Enable Accessibility service.\n" +
                    "3) Use Volume Up triple-press anywhere to speak a command.",
            style = MaterialTheme.typography.bodyMedium
        )

        Button(onClick = onRequestPermissions) {
            Text("Grant Permissions")
        }

        Button(onClick = onOpenAccessibilitySettings) {
            Text("Open Accessibility Settings")
        }

        OutlinedButton(onClick = onOpenAppSettings) {
            Text("Open App Settings")
        }

        Text(
            "Commands:\n" +
                    "- open whatsapp\n" +
                    "- open youtube and search cats\n" +
                    "- search john (in WhatsApp)\n" +
                    "- search lo-fi (in YouTube)\n" +
                    "- call john",
            style = MaterialTheme.typography.bodySmall
        )
    }
}