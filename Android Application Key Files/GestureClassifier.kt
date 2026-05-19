package com.smartglove.app

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/**
 * Loads an ONNX Random Forest model from assets and runs gesture inference.
 *
 * Input:  FloatArray of 56 features → tensor shape [1, 56]
 * Output: Predicted gesture label + confidence score
 *
 * 25 gesture classes in training order:
 * bottle, call, college, come, food, give, go, hello, help, home,
 * i, medicine, money, no, take, think, vehicle, want, water, what,
 * when, where, why, yes, you
 */
class GestureClassifier(context: Context) {

    companion object {
        private const val MODEL_FILE = "gesture_model.onnx"
        private const val INPUT_SIZE = 56

        // Must match EXACT order used during Python training
        private val GESTURE_LABELS = arrayOf(
            "bottle", "call", "college", "come", "food",
            "give", "go", "hello", "help", "home",
            "i", "medicine", "money", "no", "take",
            "think", "vehicle", "want", "water", "what",
            "when", "where", "why", "yes", "you"
        )
    }

    /** Result from a single inference call. */
    data class Result(
        val label: String,      // predicted gesture name
        val classIndex: Int,    // index in GESTURE_LABELS
        val confidence: Float   // probability of predicted class (0.0 to 1.0)
    )

    // ONNX Runtime environment and session (created once, reused)
    private val ortEnv: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val ortSession: OrtSession

    init {
        // Load model bytes from assets
        val modelBytes = context.assets.open(MODEL_FILE).use { it.readBytes() }

        // Create session with default options
        ortSession = ortEnv.createSession(modelBytes)
    }

    /**
     * Run inference on 56 extracted features.
     *
     * @param features FloatArray of exactly 56 values
     * @return Result with label, index, and confidence, or null if error
     */
    fun classify(features: FloatArray): Result? {
        if (features.size != INPUT_SIZE) return null

        try {
            // Get the model's input name (usually "input" or "float_input")
            val inputName = ortSession.inputNames.first()

            // Create input tensor with shape [1, 56]
            val floatBuffer = FloatBuffer.wrap(features)
            val inputTensor = OnnxTensor.createTensor(
                ortEnv,
                floatBuffer,
                longArrayOf(1, INPUT_SIZE.toLong())
            )

            // Run inference
            val output = ortSession.run(mapOf(inputName to inputTensor))

            // ────────────────────────────────────────────────
            // Parse output
            // ────────────────────────────────────────────────
            // Random Forest ONNX models typically have 2 outputs:
            //   output[0] = predicted label (long or string)
            //   output[1] = probabilities map
            //
            // We try to get probabilities first for confidence.
            // If the model only has 1 output, we handle that too.
            // ────────────────────────────────────────────────

            var predictedIndex = -1
            var confidence = 0.0f

            if (output.size() >= 2) {
                // Output 1: probability map — typically List<Map<Long, Float>>
                val probResult = output.get(1)
                val probValue = probResult?.value

                if (probValue is List<*> && probValue.isNotEmpty()) {
                    @Suppress("UNCHECKED_CAST")
                    val probMap = probValue[0] as? Map<Long, Float>

                    if (probMap != null && probMap.isNotEmpty()) {
                        // Find class with highest probability
                        var maxProb = -1.0f
                        var maxIdx = 0L

                        for ((idx, prob) in probMap) {
                            if (prob > maxProb) {
                                maxProb = prob
                                maxIdx = idx
                            }
                        }

                        predictedIndex = maxIdx.toInt()
                        confidence = maxProb
                    }
                }
            }

            // Fallback: use output[0] as predicted class index
            if (predictedIndex < 0) {
                val labelResult = output.get(0)
                val labelValue = labelResult?.value

                predictedIndex = when (labelValue) {
                    is LongArray -> labelValue[0].toInt()
                    is IntArray -> labelValue[0]
                    is Long -> labelValue.toInt()
                    is String -> GESTURE_LABELS.indexOf(labelValue)
                    is Array<*> -> {
                        val first = (labelValue as? Array<String>)?.firstOrNull()
                        if (first != null) GESTURE_LABELS.indexOf(first) else -1
                    }
                    else -> -1
                }
                // If we only have label without probabilities, confidence = 1.0
                if (confidence == 0.0f) confidence = 1.0f
            }

            // Clean up tensors
            inputTensor.close()
            output.close()

            // Validate index
            if (predictedIndex < 0 || predictedIndex >= GESTURE_LABELS.size) {
                return null
            }

            return Result(
                label = GESTURE_LABELS[predictedIndex],
                classIndex = predictedIndex,
                confidence = confidence
            )

        } catch (e: Exception) {
            e.printStackTrace()
            return null
        }
    }

    /** Release ONNX resources. Call when Activity is destroyed. */
    fun close() {
        ortSession.close()
        ortEnv.close()
    }
}
