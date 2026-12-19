package dev.paritto.spoken.recording

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import dev.paritto.spoken.MainActivity
import dev.paritto.spoken.R
import dev.paritto.spoken.SpokenApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * マイクを使うフォアグラウンドサービス。画面を消しても、ほかのアプリに移っても録音を続ける。
 * 開始は [start] だけから、画面が見えている間に行う（Android の制限）。
 */
class RecordingService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val state: MutableStateFlow<RecordingState> get() = (application as SpokenApp).recordingState

    /** 録音中だけ入っている。立てると録音が終わる。メインスレッドだけで触る。 */
    private var stopFlag: AtomicBoolean? = null
    private var lastStartId = 0
    private var startedAt = 0L

    /** 最初の音声が届く前に知らせが来ることもあるので、状態とは別に覚えておく。 */
    @Volatile
    private var silenced = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_STOP) requestStop() else startRecording()
        // 強制終了のあとに画面なしで再開しても、マイクは使えない
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopFlag?.set(true)
        super.onDestroy()
    }

    private fun startRecording() {
        val alreadyRecording = stopFlag != null
        if (!alreadyRecording) startedAt = System.currentTimeMillis()
        try {
            startForeground(
                NOTIFICATION_RECORDING,
                recordingNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: RuntimeException) {
            // 許可がない（SecurityException）か、画面が見えていない（ForegroundServiceStartNotAllowedException）
            Log.w(TAG, "cannot enter foreground: ${e.javaClass.simpleName}")
            if (!alreadyRecording) {
                state.value = RecordingState.Idle(failure = RecordingFailure.MICROPHONE)
                stopSelf(lastStartId)
            }
            return
        }
        if (alreadyRecording) return

        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_FAILED)
        val stop = AtomicBoolean(false)
        stopFlag = stop
        thread(name = "spoken-recorder") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val result = record(stop)
            mainHandler.post { finish(result) }
        }
    }

    private fun requestStop() {
        val stop = stopFlag
        if (stop == null) {
            stopSelf(lastStartId)
            return
        }
        stop.set(true)
        // 最後の音声を書き終えるまでのわずかな間も、止めたことを画面に出す
        state.update { if (it is RecordingState.Active) it.copy(stopping = true) else it }
    }

    private fun finish(result: RecordingState.Idle) {
        stopFlag = null
        state.value = result
        vibrate()
        if (result.failure != null) notifyFailure(result.failure)
        stopForeground(STOP_FOREGROUND_REMOVE)
        // 番号を渡すと、この間に次の開始が届いていれば止まらない
        stopSelf(lastStartId)
    }

    /** 録音のスレッドで動く。止めるまで戻らない。 */
    @SuppressLint("MissingPermission") // startForeground が、許可がなければ先に失敗する
    private fun record(stop: AtomicBoolean): RecordingState.Idle {
        // 画面を消したときに、読み取りの途中で CPU が止まらないようにする
        @SuppressLint("WakelockTimeout") // 長さを決めず、自分で止めるまで続けるため
        val wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "spoken:recording")
            .apply { acquire() }
        var bytes = 0L
        var startElapsed = 0L
        var recordedId: Long? = null
        val store = (application as SpokenApp).sessionStore
        val failure = try {
            val session = store.create()
            recordedId = session.id
            PcmFileSink(session.audioFile).use { file ->
                // 段階4では、ここで同じ音声を Gemini への送信にも渡す
                Recorder(
                    openSource = {
                        silenced = false
                        AudioRecordSource(this) { silenced = it }
                    },
                    sink = file,
                    stop = stop,
                    onProgress = { total ->
                        if (bytes == 0L) {
                            startElapsed = SystemClock.elapsedRealtime() - Pcm.durationMs(total)
                            vibrate()
                        }
                        bytes = total
                        onRecorded(total, stop)
                    },
                ).run()
            }
        } catch (_: IOException) {
            RecordingFailure.STORAGE
        } finally {
            wakeLock.release()
        }
        // 欠けを調べるための長さだけを残す。音声の中身は出さない
        val elapsed = if (bytes > 0) SystemClock.elapsedRealtime() - startElapsed else 0
        Log.i(TAG, "finished: audio=${Pcm.durationMs(bytes)}ms elapsed=${elapsed}ms failure=$failure")
        store.prune(recordedId.takeIf { bytes > 0 })
        return RecordingState.Idle(saved = bytes > 0, failure = failure)
    }

    private fun onRecorded(totalBytes: Long, stop: AtomicBoolean) {
        val ms = Pcm.durationMs(totalBytes)
        // 停止と重なったら計算し直されるので、「保存しています」の表示を古い値で戻さない
        state.update { RecordingState.Active(ms, silenced, stop.get()) }
    }

    private fun vibrate() {
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun recordingNotification(): Notification {
        createChannel()
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(getString(R.string.notification_recording))
            .setContentText(getString(R.string.notification_recording_text))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setWhen(startedAt)
            .setUsesChronometer(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            // ロック画面からも止められるようにする。話した内容は載せていない
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_stop),
                    getString(R.string.recording_stop),
                    stopIntent,
                ).build(),
            )
            .build()
    }

    /** 画面を見ていない間に、録音が勝手に終わったことを知らせる。 */
    private fun notifyFailure(failure: RecordingFailure) {
        // 許可がなければ、録音画面の表示だけで知らせる
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val text = getString(failureText(failure))
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_FAILED,
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_mic)
                .setContentTitle(getString(R.string.notification_failed))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        // ACTION_MAIN を付けない。付けると、開いたときに次の録音が始まる
        Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun createChannel() {
        // 音も振動もなしで、ロック画面にも出る重要度にする
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.notification_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val TAG = "SpokenRecording"
        private const val ACTION_STOP = "dev.paritto.spoken.action.STOP_RECORDING"
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_RECORDING = 1
        private const val NOTIFICATION_FAILED = 2

        /** マイクの許可を得たあと、画面が見えている間に呼ぶ。録音中なら何もしない。 */
        fun start(context: Context) {
            val state = (context.applicationContext as SpokenApp).recordingState
            if (state.value !is RecordingState.Idle) return
            state.value = RecordingState.Starting
            try {
                context.startForegroundService(Intent(context, RecordingService::class.java))
            } catch (e: RuntimeException) {
                Log.w(TAG, "cannot start service: ${e.javaClass.simpleName}")
                state.value = RecordingState.Idle(failure = RecordingFailure.MICROPHONE)
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
        }

        fun failureText(failure: RecordingFailure): Int = when (failure) {
            RecordingFailure.MICROPHONE -> R.string.error_recording_microphone
            RecordingFailure.STORAGE -> R.string.error_recording_storage
        }
    }
}
