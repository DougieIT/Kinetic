package com.specknet.pdiotapp.classification

data class NormalizationParams(
    val mean: List<Float>,
    val std: List<Float>
)

object ModelConfig {
    // Axis order matches the model input (x, y, z).
    val try2Normalization = NormalizationParams(
        mean = listOf(-0.03325532f, -0.59998163f, 0.03538302f),
        std = listOf(0.45624453f, 0.54131043f, 0.51403646f)
    )

    val try3Normalization = NormalizationParams(
        mean = listOf(-0.06434685f, -0.44510961f, 0.06297908f),
        std = listOf(0.50625266f, 0.48976289f, 0.59320394f)
    )

    val activityLabels: Map<Int, String> = mapOf(
        0 to "ascending",
        1 to "descending",
        2 to "lying on back",
        3 to "lying on left",
        4 to "lying on right",
        5 to "lying on stomach",
        6 to "misc",
        7 to "normal walking",
        8 to "running",
        9 to "shuffle walking",
        10 to "sitting / standing"
    )
}
