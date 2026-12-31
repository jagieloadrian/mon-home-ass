@file:OptIn(ExperimentalKtorApi::class)

package com.anjo.monhomeass.routing

import com.anjo.monhomeass.model.ConsumptionPeriod
import com.anjo.monhomeass.model.dto.ConsumptionDto
import com.anjo.monhomeass.model.dto.ErrorDto
import com.anjo.monhomeass.repository.StatisticRepo
import io.ktor.http.HttpStatusCode
import io.ktor.openapi.jsonSchema
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.openapi.describe
import io.ktor.server.util.getOrFail
import io.ktor.util.reflect.TypeInfo
import io.ktor.utils.io.ExperimentalKtorApi
import kotlinx.datetime.TimeZone

fun Route.consumptionRoute(repo: StatisticRepo) {
    get("/statistics/{statisticId}/consumption") {
        val used =
            repo.getConsumption(
                call.parameters.getOrFail("statisticId"),
                call.instantParam("from"),
                call.instantParam("to"),
                call.periodParam() ?: ConsumptionPeriod.HOUR,
                call.zoneParam() ?: TimeZone.UTC,
            ) ?: return@get call.respond(HttpStatusCode.NotFound, ErrorDto("Unknown statisticId"))
        call.respond(used, typeInfo = TypeInfo(ArrayList::class))
    }.describe {
        tag("Statistics")
        summary = "Consumption per hour or day, counted from a cumulative meter"

        parameters {
            path("statisticId") {
                schema = jsonSchema<String>()
            }
            query("period") {
                required = false
                description = "hour (default) or day"
                schema = jsonSchema<String>()
            }
            query("zone") {
                required = false
                description = "Time zone of the days, e.g. Europe/Warsaw. Default UTC."
                schema = jsonSchema<String>()
            }
            query("from") {
                required = false
                schema = jsonSchema<Long>()
            }
            query("to") {
                required = false
                schema = jsonSchema<Long>()
            }
        }

        responses {
            HttpStatusCode.OK {
                description = "Oldest first, in the unit of the meter. Empty when the statistic is not a meter."
                schema = jsonSchema<List<ConsumptionDto>>()
            }
            HttpStatusCode.BadRequest {
                description = "period/zone/from/to present but unparseable."
                schema = jsonSchema<ErrorDto>()
            }
            HttpStatusCode.NotFound {
                description = "Unknown statisticId."
                schema = jsonSchema<ErrorDto>()
            }
            HttpStatusCode.ServiceUnavailable {
                description = "Recorder database unreachable or query failed."
                schema = jsonSchema<ErrorDto>()
            }
        }
    }
}
