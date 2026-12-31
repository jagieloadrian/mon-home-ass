@file:OptIn(ExperimentalKtorApi::class)

package com.anjo.monhomeass.routing

import com.anjo.monhomeass.model.dto.AreaDto
import com.anjo.monhomeass.model.dto.AreaSensorDto
import com.anjo.monhomeass.model.dto.ErrorDto
import com.anjo.monhomeass.repository.SensorRepo
import com.anjo.monhomeass.repository.StatisticRepo
import io.ktor.http.HttpStatusCode
import io.ktor.openapi.jsonSchema
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.openapi.describe
import io.ktor.server.util.getOrFail
import io.ktor.utils.io.ExperimentalKtorApi

fun Route.areaRoute(
    sensorRepo: SensorRepo,
    statisticRepo: StatisticRepo,
) {
    get("/areas/{area}") {
        val area = call.parameters.getOrFail("area")
        val sensors = sensorRepo.getAll(area = area)
        if (sensors.isEmpty()) return@get call.respond(HttpStatusCode.NotFound, ErrorDto("Unknown area"))
        val latest = statisticRepo.getLatest(sensors.map { it.entityId })
        call.respond(
            AreaDto(
                area = area,
                floor = sensors.firstNotNullOfOrNull { it.floor },
                sensors =
                    sensors.map {
                        val last = latest[it.entityId]
                        AreaSensorDto(it.entityId, it.name, it.category, it.unit, last?.mean ?: last?.state, last?.startTs)
                    },
            ),
        )
    }.describe {
        tag("Sensors")
        summary = "One room with the latest value of each of its sensors"

        parameters {
            path("area") {
                description = "Exact area name."
                schema = jsonSchema<String>()
            }
        }

        responses {
            HttpStatusCode.OK {
                description = "The room, its floor and its sensors. A value is at most about ten minutes old."
                schema = jsonSchema<AreaDto>()
            }
            HttpStatusCode.NotFound {
                description = "No sensor has this area."
                schema = jsonSchema<ErrorDto>()
            }
            HttpStatusCode.ServiceUnavailable {
                description = "Recorder database unreachable or query failed."
                schema = jsonSchema<ErrorDto>()
            }
        }
    }
}
