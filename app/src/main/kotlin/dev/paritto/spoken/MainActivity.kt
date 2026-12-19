package dev.paritto.spoken

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.paritto.spoken.recording.RecordingService
import dev.paritto.spoken.ui.MicPermission
import dev.paritto.spoken.ui.RecordScreen
import dev.paritto.spoken.ui.SpokenTheme

/** 録音画面。アプリのアイコンから開くと、すぐ録音を始める。 */
class MainActivity : ComponentActivity() {
    private val viewModel: RecordViewModel by viewModels {
        viewModelFactory {
            initializer { RecordViewModel(application as SpokenApp) }
        }
    }

    private var micPermission by mutableStateOf(MicPermission.GRANTED)
    private var notificationsAllowed by mutableStateOf(true)

    /** 開いたら録音を始める印。マイクのサービスは画面が見えてからしか始められないので、onResume で使う。 */
    private var startOnResume = false

    private val permissionRequest =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            // 通知の許可だけを断られても、録音はできる。要求が重なって取り消されると、結果は空になる
            val mic = results[Manifest.permission.RECORD_AUDIO]
            if (mic == true) {
                startWhenVisible()
            } else if (mic == false && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
                // 2回断られると、システムは許可の画面をもう出さない
                micPermission = MicPermission.BLOCKED
            }
            refreshPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 画面の回転や、裏で終了したあとの復元では、勝手に始めない
        if (savedInstanceState == null) startOnResume = isLauncherIntent(intent)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.recordingState.collectAsStateWithLifecycle()
            val sessions by viewModel.sessions.collectAsStateWithLifecycle()
            val playback by viewModel.playback.collectAsStateWithLifecycle()
            SpokenTheme {
                RecordScreen(
                    state = state,
                    micPermission = micPermission,
                    notificationsAllowed = notificationsAllowed,
                    sessions = sessions,
                    playback = playback,
                    onStart = ::startRecording,
                    onStop = { RecordingService.stop(this) },
                    onPlay = viewModel::play,
                    onStopPlayback = viewModel::stopPlayback,
                    onOpenSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                    onOpenAppSettings = ::openAppSettings,
                    onOpenNotificationSettings = ::openNotificationSettings,
                )
            }
        }
    }

    /** 画面が残っているときに、もう一度アイコンから開かれた。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isLauncherIntent(intent)) startOnResume = true
    }

    override fun onResume() {
        super.onResume()
        refreshPermissions()
        if (startOnResume) {
            startOnResume = false
            if (!isGranted(Manifest.permission.RECORD_AUDIO) &&
                shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
            ) {
                // 前に一度断られている。理由を見せて、ボタンを押してもらう
                return
            }
            startRecording()
        }
    }

    override fun onStop() {
        viewModel.stopPlayback()
        super.onStop()
    }

    private fun startRecording() {
        if (isGranted(Manifest.permission.RECORD_AUDIO)) {
            viewModel.stopPlayback()
            RecordingService.start(this)
            return
        }
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (!notificationsAllowed && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        permissionRequest.launch(permissions.toTypedArray())
    }

    private fun startWhenVisible() {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) startRecording() else startOnResume = true
    }

    private fun refreshPermissions() {
        micPermission = when {
            isGranted(Manifest.permission.RECORD_AUDIO) -> MicPermission.GRANTED
            micPermission == MicPermission.BLOCKED -> MicPermission.BLOCKED
            else -> MicPermission.NEEDED
        }
        notificationsAllowed = isGranted(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun isGranted(permission: String) =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun isLauncherIntent(intent: Intent) = intent.action == Intent.ACTION_MAIN

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
    }

    private fun openNotificationSettings() {
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        )
    }
}
