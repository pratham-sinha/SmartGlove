package com.smartglove.app

import com.smartglove.app.R

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

enum class CaptureState { IDLE, CAPTURING, COOLDOWN }

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    companion object {
        private const val REQUEST_PERMISSIONS = 1001
        private const val FRAME_COUNT = 25
        private const val FLEX_THRESHOLD = 5.0f
        private const val MIN_CONFIDENCE = 0.45f
        private const val COOLDOWN_MS = 2000L
        private const val AUTO_SPEAK_DELAY_MS = 6000L
        private const val POST_SPEAK_PAUSE_MS = 1500L
    }

    private lateinit var tvStatus: TextView
    private lateinit var tvPairedDevices: TextView
    private lateinit var tvFlex: TextView
    private lateinit var tvAccel: TextView
    private lateinit var tvPacketCount: TextView
    private lateinit var tvRawData: TextView
    private lateinit var tvCaptureState: TextView
    private lateinit var tvCaptureProgress: TextView
    private lateinit var tvCaptureResult: TextView
    private lateinit var tvSentence: TextView
    private lateinit var tvWordCount: TextView
    private lateinit var tvTtsStatus: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnDisconnect: Button
    private lateinit var btnSpeak: Button
    private lateinit var btnClear: Button
    private lateinit var btnUndo: Button

    private var bluetoothAdapter: BluetoothAdapter? = null
    private val btManager = BtConnectionManager()
    private var packetCount = 0
    private var errorCount = 0

    private var captureState = CaptureState.IDLE
    private val captureBuffer = mutableListOf<FloatArray>()
    private var lastCaptureTimeMs = 0L
    private var captureCount = 0

    private var classifier: GestureClassifier? = null
    private val rawWords = mutableListOf<String>()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isSpeaking = false

    private val handler = Handler(Looper.getMainLooper())
    private val autoSpeakRunnable = Runnable { autoSpeak() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvPairedDevices = findViewById(R.id.tvPairedDevices)
        tvFlex = findViewById(R.id.tvFlex)
        tvAccel = findViewById(R.id.tvAccel)
        tvPacketCount = findViewById(R.id.tvPacketCount)
        tvRawData = findViewById(R.id.tvRawData)
        tvCaptureState = findViewById(R.id.tvCaptureState)
        tvCaptureProgress = findViewById(R.id.tvCaptureProgress)
        tvCaptureResult = findViewById(R.id.tvCaptureResult)
        tvSentence = findViewById(R.id.tvSentence)
        tvWordCount = findViewById(R.id.tvWordCount)
        tvTtsStatus = findViewById(R.id.tvTtsStatus)
        btnConnect = findViewById(R.id.btnConnect)
        btnDisconnect = findViewById(R.id.btnDisconnect)
        btnSpeak = findViewById(R.id.btnSpeak)
        btnClear = findViewById(R.id.btnClear)
        btnUndo = findViewById(R.id.btnUndo)

        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
        if (bluetoothAdapter == null) {
            tvStatus.text = "Status: Bluetooth NOT supported"
            btnConnect.isEnabled = false
            return
        }

        setupBluetoothCallbacks()

        if (hasPermissions()) onPermissionsGranted()
        else requestNeededPermissions()

        btnConnect.setOnClickListener { onConnectClicked() }
        btnDisconnect.setOnClickListener { onDisconnectClicked() }
        btnSpeak.setOnClickListener { speakNow() }
        btnClear.setOnClickListener { clearSentence() }
        btnUndo.setOnClickListener { undoLastWord() }

        try {
            classifier = GestureClassifier(this)
        } catch (e: Exception) {
            tvTtsStatus.text = "Model FAILED: ${e.message}"
        }

        tts = TextToSpeech(this, this)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        btManager.disconnect()
        classifier?.close()
        tts?.stop()
        tts?.shutdown()
    }

    // ── TTS ──────────────────────────────────────

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                ttsReady = false
                tvTtsStatus.text = "TTS: English not supported"
            } else {
                ttsReady = true
                setupTtsListener()
                tvTtsStatus.text = "Model ✓  |  TTS ✓  |  Auto: 5s"
                tvTtsStatus.setTextColor(0xFF16C79A.toInt())
            }
        } else {
            ttsReady = false
            tvTtsStatus.text = "TTS: init failed"
        }
    }

    private fun setupTtsListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                handler.post {
                    isSpeaking = true
                    tvCaptureState.text = "State: SPEAKING... (paused)"
                    tvCaptureState.setTextColor(0xFFBB86FC.toInt())
                }
            }

            override fun onDone(utteranceId: String?) {
                handler.post {
                    tvCaptureState.text = "State: Resuming..."
                    tvCaptureState.setTextColor(0xFF888888.toInt())
                    handler.postDelayed({
                        rawWords.clear()
                        updateSentenceDisplay()
                        isSpeaking = false
                        captureState = CaptureState.IDLE
                        tvCaptureState.text = "State: IDLE — waiting for gesture"
                        tvCaptureState.setTextColor(0xFFAAAAAA.toInt())
                        tvCaptureProgress.text = "Frames: 0 / $FRAME_COUNT"
                    }, POST_SPEAK_PAUSE_MS)
                }
            }

            @Deprecated("Deprecated in API")
            override fun onError(utteranceId: String?) {
                handler.post {
                    isSpeaking = false
                    captureState = CaptureState.IDLE
                }
            }
        })
    }

    private fun autoSpeak() {
        if (rawWords.isEmpty() || !ttsReady || isSpeaking) return
        performSpeak()
    }

    private fun speakNow() {
        if (!ttsReady) { Toast.makeText(this, "TTS not ready!", Toast.LENGTH_SHORT).show(); return }
        if (rawWords.isEmpty()) { Toast.makeText(this, "No words!", Toast.LENGTH_SHORT).show(); return }
        if (isSpeaking) { Toast.makeText(this, "Already speaking...", Toast.LENGTH_SHORT).show(); return }
        handler.removeCallbacks(autoSpeakRunnable)
        performSpeak()
    }

    private fun performSpeak() {
        val sentence = SentenceBuilder.build(rawWords.toList())
        tvSentence.text = sentence
        tvSentence.setTextColor(0xFFBB86FC.toInt())
        tvWordCount.text = "Speaking..."
        tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "speak_${System.currentTimeMillis()}")
    }

    // ── SENTENCE ─────────────────────────────────

    private fun addWordToSentence(word: String) {
        if (isSpeaking) return
        rawWords.add(word)
        updateSentenceDisplay()
        handler.removeCallbacks(autoSpeakRunnable)
        handler.postDelayed(autoSpeakRunnable, AUTO_SPEAK_DELAY_MS)
    }

    private fun undoLastWord() {
        if (isSpeaking) return
        if (rawWords.isNotEmpty()) {
            rawWords.removeAt(rawWords.size - 1)
            updateSentenceDisplay()
            handler.removeCallbacks(autoSpeakRunnable)
            if (rawWords.isNotEmpty()) handler.postDelayed(autoSpeakRunnable, AUTO_SPEAK_DELAY_MS)
        }
    }

    private fun clearSentence() {
        handler.removeCallbacks(autoSpeakRunnable)
        tts?.stop()
        isSpeaking = false
        rawWords.clear()
        updateSentenceDisplay()
        captureState = CaptureState.IDLE
        tvCaptureState.text = "State: IDLE — waiting for gesture"
        tvCaptureState.setTextColor(0xFFAAAAAA.toInt())
    }

    private fun updateSentenceDisplay() {
        if (rawWords.isEmpty()) {
            tvSentence.text = "(empty)"
            tvSentence.setTextColor(0xFF888888.toInt())
            tvWordCount.text = "Words: 0"
        } else {
            tvSentence.text = rawWords.joinToString("  ➜  ")
            tvSentence.setTextColor(0xFFFFFFFF.toInt())
            tvWordCount.text = "Words: ${rawWords.size}  |  Auto-speak in 5s..."
        }
    }

    // ── BLUETOOTH ────────────────────────────────

    private fun setupBluetoothCallbacks() {
        btManager.onStatusChanged = { status, isError ->
            tvStatus.text = "Status: $status"
            tvStatus.setTextColor(if (isError) 0xFFE94560.toInt() else 0xFF16C79A.toInt())
        }
        btManager.onDataReceived = { values ->
            packetCount++
            updateSensorDisplay(values)
            processCaptureFrame(values)
        }
        btManager.onMalformedPacket = { _ ->
            errorCount++
            tvPacketCount.text = "Packets: $packetCount  |  Errors: $errorCount"
        }
    }

    private fun updateSensorDisplay(values: FloatArray) {
        tvFlex.text = String.format(Locale.US, "Flex:  %5.1f  %5.1f  %5.1f  %5.1f  %5.1f",
            values[0], values[1], values[2], values[3], values[4])
        tvAccel.text = String.format(Locale.US, "Accel: %6.2f  %6.2f  %6.2f",
            values[5], values[6], values[7])
        tvPacketCount.text = "Packets: $packetCount  |  Errors: $errorCount"
        tvRawData.text = "Raw: ${values.joinToString(",") { "%.2f".format(it) }}"
    }

    // ── CAPTURE ──────────────────────────────────

    private fun processCaptureFrame(values: FloatArray) {
        if (isSpeaking) return

        val now = System.currentTimeMillis()

        when (captureState) {
            CaptureState.IDLE -> {
                if ((0..4).any { values[it] > FLEX_THRESHOLD }) {
                    captureState = CaptureState.CAPTURING
                    captureBuffer.clear()
                    captureBuffer.add(values.copyOf())
                    tvCaptureState.text = "State: CAPTURING"
                    tvCaptureState.setTextColor(0xFFF7D716.toInt())
                    tvCaptureProgress.text = "Frames: 1 / $FRAME_COUNT"

                    // User started a new gesture — reset auto-speak timer
                    if (rawWords.isNotEmpty()) {
                        handler.removeCallbacks(autoSpeakRunnable)
                        handler.postDelayed(autoSpeakRunnable, AUTO_SPEAK_DELAY_MS)
                    }
                }
            }
            CaptureState.CAPTURING -> {
                captureBuffer.add(values.copyOf())
                tvCaptureProgress.text = "Frames: ${captureBuffer.size} / $FRAME_COUNT"
                if (captureBuffer.size >= FRAME_COUNT) {
                    captureCount++
                    lastCaptureTimeMs = now
                    captureState = CaptureState.COOLDOWN
                    tvCaptureState.text = "State: COOLDOWN (2s)"
                    tvCaptureState.setTextColor(0xFFE94560.toInt())
                    tvCaptureProgress.text = "Frames: $FRAME_COUNT / $FRAME_COUNT ✓"
                    onCaptureComplete(captureBuffer.toList())
                }
            }
            CaptureState.COOLDOWN -> {
                // If user is still moving during cooldown, reset auto-speak
                if (rawWords.isNotEmpty() && (0..4).any { values[it] > FLEX_THRESHOLD }) {
                    handler.removeCallbacks(autoSpeakRunnable)
                    handler.postDelayed(autoSpeakRunnable, AUTO_SPEAK_DELAY_MS)
                }

                if (now - lastCaptureTimeMs >= COOLDOWN_MS) {
                    captureState = CaptureState.IDLE
                    tvCaptureState.text = "State: IDLE — waiting for gesture"
                    tvCaptureState.setTextColor(0xFFAAAAAA.toInt())
                    tvCaptureProgress.text = "Frames: 0 / $FRAME_COUNT"
                }
            }
        }
    }

    private fun onCaptureComplete(frames: List<FloatArray>) {
        val features = FeatureExtractor.extract(frames)
        if (features == null) {
            tvCaptureResult.text = "Capture #$captureCount — extraction FAILED"
            tvCaptureResult.setTextColor(0xFFE94560.toInt())
            return
        }
        val result = classifier?.classify(features)
        if (result == null) {
            tvCaptureResult.text = "Capture #$captureCount — inference FAILED"
            tvCaptureResult.setTextColor(0xFFE94560.toInt())
            return
        }
        val confPercent = String.format(Locale.US, "%.1f%%", result.confidence * 100)
        if (result.confidence < MIN_CONFIDENCE) {
            tvCaptureResult.text = "Capture #$captureCount — REJECTED\n${result.label} ($confPercent)"
            tvCaptureResult.setTextColor(0xFFE94560.toInt())
            return
        }
        tvCaptureResult.text = "Capture #$captureCount — ${result.label.uppercase()} ($confPercent)"
        tvCaptureResult.setTextColor(0xFF16C79A.toInt())
        addWordToSentence(result.label)
    }

    // ── CONNECT ──────────────────────────────────

    @SuppressLint("MissingPermission")
    private fun onConnectClicked() {
        if (!hasPermissions()) { requestNeededPermissions(); return }
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) { Toast.makeText(this, "Turn on Bluetooth!", Toast.LENGTH_SHORT).show(); return }
        packetCount = 0; errorCount = 0
        captureState = CaptureState.IDLE; captureBuffer.clear(); isSpeaking = false
        btManager.connect(adapter)
    }

    private fun onDisconnectClicked() {
        btManager.disconnect()
        tvStatus.setTextColor(0xFFAAAAAA.toInt())
        captureState = CaptureState.IDLE; isSpeaking = false
        handler.removeCallbacksAndMessages(null)
    }

    // ── PERMISSIONS ──────────────────────────────

    private fun getRequiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun hasPermissions() = getRequiredPermissions().all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestNeededPermissions() {
        ActivityCompat.requestPermissions(this, getRequiredPermissions(), REQUEST_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSIONS) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED })
                onPermissionsGranted()
            else tvStatus.text = "Status: Permissions denied"
        }
    }

    @SuppressLint("MissingPermission")
    private fun onPermissionsGranted() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled) { tvStatus.text = "Status: Bluetooth is OFF"; return }
        tvStatus.text = "Status: Ready"
        val paired = adapter.bondedDevices
        if (paired.isEmpty()) tvPairedDevices.text = "(none — pair HC-05 first)"
        else {
            val sb = StringBuilder()
            for (d in paired) sb.appendLine("${d.name ?: "Unknown"}  —  ${d.address}")
            tvPairedDevices.text = sb.toString()
        }
    }
}
