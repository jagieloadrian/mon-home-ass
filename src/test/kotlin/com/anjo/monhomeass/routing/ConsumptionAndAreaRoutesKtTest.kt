package com.anjo.monhomeass.routing

import com.anjo.monhomeass.model.dto.AreaDto
import com.anjo.monhomeass.model.dto.AreaSensorDto
import com.anjo.monhomeass.model.dto.ConsumptionDto
import com.anjo.monhomeass.model.dto.SensorDto
import com.anjo.monhomeass.model.tables.Statistic
import com.anjo.monhomeass.model.tables.StatisticMetaData
import com.anjo.monhomeass.model.tables.StatisticShortTerm
import com.anjo.monhomeass.plugins.configureSerialization
import com.anjo.monhomeass.repository.SensorRepo
import com.anjo.monhomeass.repository.StatisticRepo
import com.anjo.monhomeass.testutils.prepareDatabase
import com.anjo.monhomeass.testutils.testApplicationConfig
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private const val METER = "sensor.meter"

class ConsumptionAndAreaRoutesKtTest :
    StringSpec({
        val evening = Instant.parse("2026-12-30T21:00:00Z")

        fun meta(
            row: Long,
            entity: String,
        ) = StatisticMetaData.insert {
            it[id] = row
            it[statisticId] = entity
            it[meanType] = 0
        }

        fun seed() {
            TransactionManager.defaultDatabase = prepareDatabase()
            transaction {
                SchemaUtils.drop(Statistic, StatisticShortTerm, StatisticMetaData)
                SchemaUtils.create(StatisticMetaData, Statistic, StatisticShortTerm)
                meta(1, METER)
                meta(2, "sensor.temperature")
                listOf(100.0, 101.0, 103.0, 106.0, null, 110.0).forEachIndexed { i, reading ->
                    Statistic.insert {
                        it[id] = i.toLong()
                        it[metadataId] = 1
                        it[startTs] = evening + i.hours
                        it[sum] = reading
                    }
                }
                listOf(20.0, 21.5).forEachIndexed { i, value ->
                    StatisticShortTerm.insert {
                        it[id] = i.toLong()
                        it[metadataId] = 2
                        it[startTs] = evening + i.hours
                        it[mean] = value
                    }
                }
            }
        }

        fun consumption(
            query: String,
            entity: String = METER,
        ): Pair<HttpStatusCode, List<ConsumptionDto>> {
            lateinit var answer: Pair<HttpStatusCode, List<ConsumptionDto>>
            testApplication {
                environment { config = testApplicationConfig() }
                val response = client.get("/statistics/$entity/consumption$query")
                val body = if (response.status == HttpStatusCode.OK) response.bodyAsText() else "[]"
                answer = response.status to Json.decodeFromString(body)
            }
            return answer
        }

        "should count the consumption of every hour from the reading before it" {
            // given
            seed()

            // when
            val all = consumption("").second
            val part = consumption("?from=${(evening + 2.hours).epochSeconds}&to=${(evening + 3.hours).epochSeconds}").second

            // then
            all.map { it.consumption } shouldBe listOf(1.0, 2.0, 3.0, 4.0)
            all.first().startTs shouldBe (evening + 1.hours).epochSeconds
            part.map { it.consumption } shouldBe listOf(2.0, 3.0)
        }

        "should add up days in the asked time zone" {
            // given
            seed()

            // when
            val warsaw = consumption("?period=day&zone=Europe/Warsaw").second
            val utc = consumption("?period=day").second

            // then
            warsaw shouldBe
                listOf(
                    ConsumptionDto(Instant.parse("2026-12-29T23:00:00Z").epochSeconds, 1.0),
                    ConsumptionDto(Instant.parse("2026-12-30T23:00:00Z").epochSeconds, 9.0),
                )
            utc.map { it.consumption } shouldBe listOf(3.0, 7.0)
        }

        "should refuse bad parameters and unknown meters, and answer nothing for a sensor that is not a meter" {
            // given
            seed()

            // when and then
            consumption("?period=week").first shouldBe HttpStatusCode.BadRequest
            consumption("?zone=Mars/Base").first shouldBe HttpStatusCode.BadRequest
            consumption("", "sensor.unknown").first shouldBe HttpStatusCode.NotFound
            consumption("", "sensor.temperature") shouldBe (HttpStatusCode.OK to emptyList())
        }

        "should show a room with the latest value of its sensors" {
            // given
            seed()
            val sensors = mockk<SensorRepo>()
            coEvery { sensors.getAll(area = any()) } returns emptyList()
            coEvery { sensors.getAll(area = "Living room") } returns
                listOf(
                    SensorDto("sensor.temperature", "Temperature", "Living room", "Ground floor", "climate", "°C"),
                    SensorDto("sensor.silent", "Silent", "Living room", "Ground floor", "other", null),
                )

            testApplication {
                environment { config = MapApplicationConfig() }
                application {
                    configureSerialization()
                    routing { areaRoute(sensors, StatisticRepo(mockk())) }
                }

                // when
                val room = client.get("/areas/Living%20room")
                val unknown = client.get("/areas/Attic")

                // then
                Json.decodeFromString<AreaDto>(room.bodyAsText()) shouldBe
                    AreaDto(
                        "Living room",
                        "Ground floor",
                        listOf(
                            AreaSensorDto("sensor.temperature", "Temperature", "climate", "°C", 21.5, (evening + 1.hours).epochSeconds),
                            AreaSensorDto("sensor.silent", "Silent", "other", null, null, null),
                        ),
                    )
                unknown.status shouldBe HttpStatusCode.NotFound
            }
        }
    })
