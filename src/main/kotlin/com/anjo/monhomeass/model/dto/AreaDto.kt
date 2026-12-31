package com.anjo.monhomeass.model.dto

import kotlinx.serialization.Serializable

@Serializable
data class AreaDto(
    val area: String,
    val floor: String?,
    val sensors: List<AreaSensorDto>,
)

@Serializable
data class AreaSensorDto(
    val entityId: String,
    val name: String,
    val category: String,
    val unit: String?,
    val value: Double?,
    val updatedTs: Long?,
)
