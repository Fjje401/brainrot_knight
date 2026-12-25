package com.example.knightsofbrainrot

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.knightsofbrainrot.ui.theme.KnightsofbrainrotTheme
import kotlinx.coroutines.delay

class PauseActivity : ComponentActivity() {

    companion object {
        var isShowing: Boolean = false
            private set
        var currentPackage: String? = null
            private set
        var isTimesUp: Boolean = false
            private set
        private var activeInstance: PauseActivity? = null

        const val EXTRA_TIMES_UP = "extra_times_up"
        const val EXTRA_TARGET_PACKAGE = "extra_target_package"

        fun closeIfPackage(pkg: String) {
            if (isShowing && currentPackage == pkg) {
                activeInstance?.finish()
            }
        }

        fun finishIfShowing() {
            if (isShowing) {
                activeInstance?.finish()
            }
        }
    }

    private var isTimesUpState by mutableStateOf(false)
    private var targetPackageState by mutableStateOf("")
    private var sessionGranted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isShowing = true
        activeInstance = this
        sessionGranted = false
        enableEdgeToEdge()

        isTimesUpState = intent.getBooleanExtra(EXTRA_TIMES_UP, false)
        targetPackageState = intent.getStringExtra(EXTRA_TARGET_PACKAGE) ?: ""
        currentPackage = targetPackageState
        isTimesUp = isTimesUpState

        onBackPressedDispatcher.addCallback(this) {
            handleCloseOrNeverMind()
        }

        setContent {
            KnightsofbrainrotTheme {
                PauseScreen(
                    targetPackage = targetPackageState,
                    isTimesUp = isTimesUpState,
                    onStartSession = { minutes ->
                        sessionGranted = true
                        AppDetectorService.startSession(targetPackageState, minutes)
                        finish()
                    },
                    onExtendSession = { minutes ->
                        sessionGranted = true
                        AppDetectorService.extendSession(minutes)
                        finish()
                    },
                    onCloseOrNeverMind = {
                        handleCloseOrNeverMind()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sessionGranted = false
        isTimesUpState = intent.getBooleanExtra(EXTRA_TIMES_UP, false)
        targetPackageState = intent.getStringExtra(EXTRA_TARGET_PACKAGE) ?: ""
        currentPackage = targetPackageState
        isTimesUp = isTimesUpState
    }

    override fun onResume() {
        super.onResume()
        isShowing = true
        activeInstance = this
        currentPackage = targetPackageState
        isTimesUp = isTimesUpState
    }

    override fun onStop() {
        super.onStop()
        if (!sessionGranted && activeInstance == this) {
            AppDetectorService.endSession()
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (activeInstance == this) {
            activeInstance = null
            isShowing = false
            currentPackage = null
            isTimesUp = false
            if (!sessionGranted) {
                AppDetectorService.endSession()
            }
        }
    }

    private fun handleCloseOrNeverMind() {
        sessionGranted = false
        AppDetectorService.endSession()
        goHome()
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(homeIntent)
        finish()
    }
}

@Composable
fun PauseScreen(
    targetPackage: String,
    isTimesUp: Boolean,
    onStartSession: (Int) -> Unit,
    onExtendSession: (Int) -> Unit,
    onCloseOrNeverMind: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDebug = remember(context) {
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    var secondsRemaining by remember(targetPackage, isTimesUp) { mutableIntStateOf(if (isTimesUp) 0 else 5) }

    LaunchedEffect(targetPackage, isTimesUp) {
        if (!isTimesUp) {
            secondsRemaining = 5
            while (secondsRemaining > 0) {
                delay(1000)
                secondsRemaining--
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (isTimesUp) {
                Text(
                    text = "Time's up",
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Your time for this app has ended.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = { onExtendSession(5) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "+5 min")
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = onCloseOrNeverMind,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Close")
                }
            } else {
                Text(
                    text = "You're here again",
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                if (secondsRemaining > 0) {
                    Text(
                        text = secondsRemaining.toString(),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        text = "Ready",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                val isButtonsEnabled = secondsRemaining == 0

                Button(
                    onClick = { onStartSession(5) },
                    enabled = isButtonsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (isButtonsEnabled) "5 min" else "5 min ($secondsRemaining)")
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { onStartSession(10) },
                    enabled = isButtonsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (isButtonsEnabled) "10 min" else "10 min ($secondsRemaining)")
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { onStartSession(20) },
                    enabled = isButtonsEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (isButtonsEnabled) "20 min" else "20 min ($secondsRemaining)")
                }

                if (isDebug) {
                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = { onStartSession(1) },
                        enabled = isButtonsEnabled,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = if (isButtonsEnabled) "1 min (debug)" else "1 min (debug) ($secondsRemaining)")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = onCloseOrNeverMind,
                    enabled = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Never mind")
                }
            }
        }
    }
}
