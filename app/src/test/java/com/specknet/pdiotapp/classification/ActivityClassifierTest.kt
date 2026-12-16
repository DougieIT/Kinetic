package com.specknet.pdiotapp.classification

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityClassifierTest {
    @Test
    fun meansNormalizeToZeroForBothModels() {
        for (params in listOf(ModelConfig.try2Normalization, ModelConfig.try3Normalization)) {
            val (x, y, z) = params.mean
            assertArrayEquals(floatArrayOf(0f, 0f, 0f), ActivityClassifier.normalize(x, y, z, params), 0f)
        }
    }

    @Test
    fun eachAxisUsesItsOwnMeanAndStandardDeviationInXYZOrder() {
        val params = NormalizationParams(mean = listOf(1f, 2f, 3f), std = listOf(2f, 4f, 8f))
        val result = ActivityClassifier.normalize(5f, -2f, 7f, params)

        assertArrayEquals(floatArrayOf(2f, -1f, 0.5f), result, 0f)
    }

    @Test
    fun highestScoreSelectsTheLastActivityWhenItWins() {
        val scores = FloatArray(11)
        scores[3] = 0.2f
        scores[10] = 0.8f

        assertEquals("sitting / standing", ActivityClassifier.decodeLabel(scores, ModelConfig.activityLabels))
    }

    @Test
    fun tiedScoresSelectTheFirstMaximum() {
        val scores = FloatArray(11)
        scores[2] = 0.5f
        scores[8] = 0.5f

        assertEquals("lying on back", ActivityClassifier.decodeLabel(scores, ModelConfig.activityLabels))
    }

    @Test
    fun missingLabelUsesTheExistingFallback() {
        val scores = FloatArray(11)
        scores[5] = 1f

        assertEquals("Invalid activity number", ActivityClassifier.decodeLabel(scores, emptyMap()))
    }
}
