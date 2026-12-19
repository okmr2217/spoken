package dev.paritto.spoken

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import dev.paritto.spoken.polish.PolishClient
import dev.paritto.spoken.polish.Polisher
import dev.paritto.spoken.recording.RecordingState
import dev.paritto.spoken.recording.SessionStore
import dev.paritto.spoken.settings.KeystoreCipher
import dev.paritto.spoken.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

// DataStore はプロセスで1つにする。壊れていたら空で作り直す。
private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SpokenApp : Application() {
    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(settingsDataStore, KeystoreCipher())
    }
    val polisher: Polisher by lazy { Polisher(settingsRepository, PolishClient()) }

    /** 音声は、バックアップの対象にならないフォルダに置く。 */
    val sessionStore: SessionStore by lazy { SessionStore(File(noBackupFilesDir, "sessions")) }

    /** 録音サービスが更新し、画面が読む。 */
    val recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle())
}
