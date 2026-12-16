package com.specknet.pdiotapp.classification

import org.tensorflow.lite.Interpreter

object ActivityClassifier {
    fun normalize(
        x: Float,
        y: Float,
        z: Float,
        params: NormalizationParams
    ): FloatArray {
        val normalizedX = (x - params.mean[0]) / params.std[0]
        val normalizedY = (y - params.mean[1]) / params.std[1]
        val normalizedZ = (z - params.mean[2]) / params.std[2]
        return floatArrayOf(normalizedX, normalizedY, normalizedZ)
    }

    fun runModel(
        interpreter: Interpreter,
        sensorData: Array<FloatArray>,
        params: NormalizationParams,
        labels: Map<Int, String>
    ): String {
        val normalizedData = sensorData.map { (x, y, z) ->
            normalize(x, y, z, params)
        }.toTypedArray()

        val input = arrayOf(normalizedData) // [1, 50, 3]
        val output = arrayOf(FloatArray(11))
        interpreter.run(input, output)
        return decodeLabel(output[0], labels)
    }

    internal fun decodeLabel(scores: FloatArray, labels: Map<Int, String>): String {
        val index = scores.indices.maxByOrNull { scores[it] } ?: -1
        return labels[index] ?: "Invalid activity number"
    }
}
