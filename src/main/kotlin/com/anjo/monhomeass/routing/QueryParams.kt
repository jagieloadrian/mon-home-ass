package com.anjo.monhomeass.routing

import com.anjo.monhomeass.model.ConsumptionPeriod
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.BadRequestException
import kotlinx.datetime.TimeZone
import kotlin.time.Instant

internal fun ApplicationCall.instantParam(name: String): Instant? = queryParam(name, ::parseInstant)

internal fun ApplicationCall.limitParam(): Int? = queryParam("limit") { it.toIntOrNull()?.takeIf { v -> v >= 0 } }

internal fun ApplicationCall.offsetParam(): Long? = queryParam("offset") { it.toLongOrNull()?.takeIf { v -> v >= 0 } }

internal fun ApplicationCall.periodParam(): ConsumptionPeriod? =
    queryParam("period") { value -> ConsumptionPeriod.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } }

internal fun ApplicationCall.zoneParam(): TimeZone? = queryParam("zone") { runCatching { TimeZone.of(it) }.getOrNull() }

private inline fun <T : Any> ApplicationCall.queryParam(
    name: String,
    parse: (String) -> T?,
): T? = request.queryParameters[name]?.let { parse(it) ?: throw BadRequestException("Invalid '$name' value") }

private fun parseInstant(value: String): Instant? =
    value.toLongOrNull()?.let { Instant.fromEpochSeconds(it) }
        ?: runCatching { Instant.parse(value) }.getOrNull()
