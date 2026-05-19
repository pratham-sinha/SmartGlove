package com.smartglove.app

import kotlin.math.abs
import kotlin.math.sqrt

object FeatureExtractor {

    private const val NUM_CHANNELS = 8       // f0,f1,f2,f3,f4,ax,ay,az
    private const val NUM_FEATURES = 7       // per channel
    private const val TOTAL_FEATURES = 56    // 8 × 7

    fun extract(frames: List<FloatArray>): FloatArray? {
        if (frames.isEmpty()) return null

        val numFrames = frames.size  // expected: 25

        // Validate all frames have 8 values
        for (frame in frames) {
            if (frame.size != NUM_CHANNELS) return null
        }

        val features = FloatArray(TOTAL_FEATURES)

        // Process each channel independently
        for (ch in 0 until NUM_CHANNELS) {

            // Step 1: Extract this channel's values across all frames
            val values = FloatArray(numFrames) { i -> frames[i][ch] }

            // Step 2: Compute 7 features

            // ── mean ──
            var sum = 0.0f
            for (v in values) sum += v
            val mean = sum / numFrames

            // ── std (population, ddof=0 to match numpy.std()) ──
            var varianceSum = 0.0f
            for (v in values) {
                val diff = v - mean
                varianceSum += diff * diff
            }
            val std = sqrt((varianceSum / numFrames).toDouble()).toFloat()

            // ── max ──
            var max = values[0]
            for (v in values) if (v > max) max = v

            // ── min ──
            var min = values[0]
            for (v in values) if (v < min) min = v

            // ── range ──
            val range = max - min

            // ── velocity (absolute differences between consecutive frames) ──
            var totalAbsDiff = 0.0f
            for (i in 1 until numFrames) {
                totalAbsDiff += abs(values[i] - values[i - 1])
            }
            val numDiffs = numFrames - 1  // 24 diffs for 25 frames
            val meanVelocity = if (numDiffs > 0) totalAbsDiff / numDiffs else 0.0f
            val totalMovement = totalAbsDiff

            // Step 3: Store in output array
            val offset = ch * NUM_FEATURES
            features[offset + 0] = mean
            features[offset + 1] = std
            features[offset + 2] = max
            features[offset + 3] = min
            features[offset + 4] = range
            features[offset + 5] = meanVelocity
            features[offset + 6] = totalMovement
        }

        return features
    }
}
