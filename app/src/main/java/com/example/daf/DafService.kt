package com.example.daf

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.*
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

class DafService : Service() {

    companion object {
        const val ACTION_START = "com.example.daf.action.START"
        const val ACTION_STOP = "com.example.daf.action.STOP"
        const val ACTION_UPDATE = "com.example.daf.action.UPDATE"

        const val EXTRA_DELAY_MS = "extra_delay_ms"
        const val EXTRA_INPUT_GAIN = "extra_input_gain"   // 0.0 .. 2.0 (0-200%)
        const val EXTRA_OUTPUT_VOLUME = "extra_output_volume" // 0.0 .. 1.0

        const val MIN_DELAY_MS = 0
        const val MAX_DELAY_MS = 1000

        const val ACTION_STATE_CHANGED = "com.example.daf.action.STATE_CHANGED"
        const val EXTRA_RUNNING = "extra_running"
    }

    private var running = false
    private var audioThread: Thread? = null
    private lateinit var audioManager: AudioManager
    private var scoReceiver: BroadcastReceiver? = null
    private var track: AudioTrack? = null

    private val sampleRate = 16000

    // Live-adjustable parameters (read from the audio thread, written from the UI thread)
    @Volatile private var delayMs: Int = 225
    @Volatile private var inputGain: Float = 1.0f
    @Volatile private var outputVolume: Float = 1.0f

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopDaf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                applyExtras(intent)
                return START_STICKY
            }
            else -> {
                applyExtras(intent)
                startForeground(1, buildNotification())
                startDaf()
                return START_STICKY
            }
        }
    }

    private fun applyExtras(intent: Intent?) {
        intent ?: return
        if (intent.hasExtra(EXTRA_DELAY_MS)) {
            delayMs = intent.getIntExtra(EXTRA_DELAY_MS, delayMs).coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
        }
        if (intent.hasExtra(EXTRA_INPUT_GAIN)) {
            inputGain = intent.getFloatExtra(EXTRA_INPUT_GAIN, inputGain).coerceIn(0f, 2f)
        }
        if (intent.hasExtra(EXTRA_OUTPUT_VOLUME)) {
            outputVolume = intent.getFloatExtra(EXTRA_OUTPUT_VOLUME, outputVolume).coerceIn(0f, 1f)
            track?.setVolume(outputVolume)
        }
    }

    override fun onDestroy() {
        stopDaf()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val channelId = "daf_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId, "DAF Service", NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.notification_title))
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
    }

    /**
     * Sucht das beste verfuegbare Eingabegeraet:
     * 1. USB-Headset / USB-Dongle (2.4GHz-Empfaenger haengt hier dran) - beste Qualitaet
     * 2. Bluetooth SCO (klassisches Bluetooth-Headset-Mikrofon) - schlechtere Qualitaet, braucht SCO-Aufbau
     * 3. Eingebautes Mikrofon als Fallback
     */
    private fun pickInputDevice(): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }?.let { return it }
        devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }?.let { return it }
        return devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    private fun pickOutputDevice(): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
        }?.let { return it }
        devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }?.let { return it }
        return devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    }

    /** Baut die Bluetooth-SCO-Verbindung auf und wartet (mit Timeout), bis sie aktiv ist. */
    private fun startBluetoothScoAndWait(): Boolean {
        val latch = CountDownLatch(1)
        var connected = false

        scoReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val state = intent?.getIntExtra(
                    AudioManager.EXTRA_SCO_AUDIO_STATE, AudioManager.SCO_AUDIO_STATE_ERROR
                )
                if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                    connected = true
                    latch.countDown()
                } else if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED) {
                    latch.countDown()
                }
            }
        }
        registerReceiver(scoReceiver, IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED))

        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audioManager.startBluetoothSco()
        @Suppress("DEPRECATION")
        audioManager.isBluetoothScoOn = true

        latch.await(5, TimeUnit.SECONDS)
        return connected
    }

    private fun stopBluetoothSco() {
        scoReceiver?.let {
            try { unregisterReceiver(it) } catch (_: IllegalArgumentException) {}
        }
        scoReceiver = null
        @Suppress("DEPRECATION")
        audioManager.isBluetoothScoOn = false
        @Suppress("DEPRECATION")
        audioManager.stopBluetoothSco()
        audioManager.mode = AudioManager.MODE_NORMAL
    }

    private fun broadcastState() {
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName).putExtra(EXTRA_RUNNING, running))
    }

    private fun startDaf() {
        if (running) return
        running = true
        broadcastState()

        val inputDevice = pickInputDevice()
        val outputDevice = pickOutputDevice()
        val usingBluetooth = inputDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO

        if (usingBluetooth) {
            startBluetoothScoAndWait()
            // kein harter Abbruch bei Timeout - manche Geraete brauchen laenger,
            // AudioRecord faellt in dem Fall auf das eingebaute Mikrofon zurueck
        }

        // Ringpuffer wird fuer den maximal moeglichen Delay dimensioniert,
        // damit das Drehrad live (ohne Neustart des Audio-Threads) verstellt werden kann.
        val maxDelaySamples = sampleRate * MAX_DELAY_MS / 1000

        val audioSource = if (usingBluetooth) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.MIC
        }

        val minBufIn = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val minBufOut = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )

        val recorder = AudioRecord(
            audioSource,
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBufIn, 4096)
        )
        inputDevice?.let { recorder.preferredDevice = it }

        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (usingBluetooth) AudioAttributes.USAGE_VOICE_COMMUNICATION
                        else AudioAttributes.USAGE_MEDIA
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBufOut, 4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        outputDevice?.let { newTrack.preferredDevice = it }
        newTrack.setVolume(outputVolume)
        track = newTrack

        val ring = ShortArray(maxDelaySamples + sampleRate)
        var writePos = 0
        var readPos = 0

        audioThread = thread(start = true) {
            recorder.startRecording()
            newTrack.play()
            val chunk = ShortArray(256)

            while (running) {
                val n = recorder.read(chunk, 0, chunk.size)
                if (n <= 0) continue

                val gain = inputGain
                for (i in 0 until n) {
                    val amplified = (chunk[i] * gain).toInt()
                    ring[writePos] = max(Short.MIN_VALUE.toInt(), min(Short.MAX_VALUE.toInt(), amplified)).toShort()
                    writePos = (writePos + 1) % ring.size
                }

                val delaySamples = (sampleRate * delayMs / 1000).coerceIn(0, maxDelaySamples)
                val available = (writePos - readPos + ring.size) % ring.size
                if (available >= delaySamples) {
                    val out = ShortArray(n)
                    for (i in 0 until n) {
                        out[i] = ring[readPos]
                        readPos = (readPos + 1) % ring.size
                    }
                    newTrack.write(out, 0, out.size)
                }
            }

            recorder.stop()
            recorder.release()
            newTrack.stop()
            newTrack.release()

            if (usingBluetooth) stopBluetoothSco()
        }
    }

    private fun stopDaf() {
        running = false
        audioThread?.join(2000)
        audioThread = null
        track = null
        broadcastState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
}
