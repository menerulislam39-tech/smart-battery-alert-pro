package com.smartbattery.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.smartbattery.admin.ui.theme.SbaAdminTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Live Firebase stream (SSE): while this screen is open,
        // values changed elsewhere arrive at once — no reopening, no
        // polling. The secret is collected here so the stream
        // (re)starts with the current secret and stops when the
        // secret is cleared. repeatOnLifecycle cancels the stream the
        // moment the app goes to the background and restarts it when
        // it comes back. No service, no WorkManager, nothing runs
        // while the app is not on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    viewModel.secret.collect { secret ->
                        viewModel.startLiveStream(secret)
                    }
                } finally {
                    viewModel.stopLiveStream()
                }
            }
        }
        setContent {
            SbaAdminTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val secretLoaded by viewModel.secretLoaded.collectAsState()
                    val secret by viewModel.secret.collectAsState()
                    when {
                        !secretLoaded -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                        secret == null -> SecretScreen(viewModel)
                        else -> AdminScreen(viewModel)
                    }
                }
            }
        }
    }
}

/** First screen: type the Firebase Database secret once. */
@Composable
private fun SecretScreen(viewModel: AdminViewModel) {
    val input by viewModel.secretInput.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val result by viewModel.result.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("SBA Admin", fontSize = 28.sp)
        Spacer(Modifier.height(12.dp))
        Text("Firebase Database secret লেখো — একবারই লাগবে, শুধু এই ফোনে থাকবে।")
        Spacer(Modifier.height(8.dp))
        Text(
            "কোথায় পাবে: Firebase console → menarultech প্রজেক্ট → Project settings → " +
                "Service accounts → Database secrets। সিক্রেট কাউকে পাঠাবে না।"
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { viewModel.setSecretInput(it) },
            label = { Text("Database secret") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text("সেভ করার পর সিক্রেট যাচাই করা হবে — ভুল হলে সাথে সাথে জানিয়ে দেওয়া হবে।")
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { viewModel.saveSecret() },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("সেভ করো", fontSize = 18.sp)
        }
        if (result != null) {
            Spacer(Modifier.height(12.dp))
            Text(result!!)
        }
    }
}

/** Main screen: status switch + update fields. */
@Composable
private fun AdminScreen(viewModel: AdminViewModel) {
    val enabled by viewModel.statusEnabled.collectAsState()
    val message by viewModel.statusMessage.collectAsState()
    val code by viewModel.updVersionCode.collectAsState()
    val name by viewModel.updVersionName.collectAsState()
    val apkUrl by viewModel.updApkUrl.collectAsState()
    val notes by viewModel.updNotes.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val result by viewModel.result.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("SBA Admin", fontSize = 28.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("সিক্রেট দেওয়া আছে", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { viewModel.clearSecret() }) {
                Text("বদলাও")
            }
        }
        OutlinedButton(
            onClick = { viewModel.loadCurrent(force = true) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("বর্তমান মান পড়ো")
        }
        Text("অ্যাপ চালু / বন্ধ", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (enabled) "অ্যাপ চালু আছে" else "অ্যাপ বন্ধ আছে",
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = enabled,
                onCheckedChange = { viewModel.setStatusEnabled(it) }
            )
        }
        OutlinedTextField(
            value = message,
            onValueChange = { viewModel.setStatusMessage(it) },
            label = { Text("বন্ধ থাকলে দেখানো মেসেজ") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { viewModel.saveStatus() },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("স্ট্যাটাস সেভ করো", fontSize = 18.sp)
        }
        Text("আপডেট দাও", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = code,
            onValueChange = { viewModel.setUpdVersionCode(it) },
            label = { Text("versionCode (সংখ্যা)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = name,
            onValueChange = { viewModel.setUpdVersionName(it) },
            label = { Text("versionName") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = apkUrl,
            onValueChange = { viewModel.setUpdApkUrl(it) },
            label = { Text("APK লিংক") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { viewModel.setUpdNotes(it) },
            label = { Text("নোট (ইউজারকে কী বলবে)") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { viewModel.saveUpdate() },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Text("আপডেট সেভ করো", fontSize = 18.sp)
        }
        if (result != null) {
            Text(result!!)
        }
    }
}
