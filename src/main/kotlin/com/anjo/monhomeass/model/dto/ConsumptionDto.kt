package com.anjo.monhomeass.model.dto

import kotlinx.serialization.Serializable

@Serializable
data class ConsumptionDto(
    val startTs: Long,
    val consumption: Double,
)
