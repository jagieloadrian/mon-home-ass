package com.anjo.monhomeass.repository

import com.anjo.monhomeass.model.SensorSource
import com.anjo.monhomeass.model.dto.HaRegistries
import com.anjo.monhomeass.model.dto.SensorDto
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

private fun source(
    entityId: String,
    friendlyName: String? = null,
    deviceClass: String? = null,
) = SensorSource(entityId, friendlyName, deviceClass, unit = null, metaName = null, metaUnit = null, unitClass = null)

private fun registries(vararg entities: HaRegistries.Entity) =
    HaRegistries(
        entities = entities.toList(),
        devices =
            listOf(
                HaRegistries.Device(id = "aqara", areaId = "kitchen"),
                HaRegistries.Device(id = "plug", areaId = "office"),
            ),
        areas =
            listOf(
                HaRegistries.Area(areaId = "kitchen", name = "Kitchen", floorId = "ground"),
                HaRegistries.Area(areaId = "office", name = "Office", floorId = null),
            ),
        floors = listOf(HaRegistries.Floor(floorId = "ground", name = "Ground floor")),
    )

class SensorCatalogKtTest :
    StringSpec({

        "should take the area from the device and the floor from the area when the entity has no area of its own" {
            // given
            val input = listOf(source("sensor.air_temperature", "Air sensor Temperature", "temperature"))
            val entity = HaRegistries.Entity("sensor.air_temperature", deviceId = "aqara")

            // when
            val result = sensorCatalog(input, registries(entity))

            // then
            result shouldBe
                listOf(
                    SensorDto("sensor.air_temperature", "Air sensor Temperature", "Kitchen", "Ground floor", "climate", null),
                )
        }

        "should prefer the entity area over the device area when both are set" {
            // given
            val input = listOf(source("sensor.plug_power", deviceClass = "power"))
            val entity = HaRegistries.Entity("sensor.plug_power", deviceId = "aqara", areaId = "office")

            // when
            val result = sensorCatalog(input, registries(entity))

            // then
            result.single().area shouldBe "Office"
            result.single().floor shouldBe null
        }

        "should keep the Home Assistant name of each sensor when one device has several" {
            // given
            val input = listOf(source("sensor.plug_power", "Plug Power", "power"), source("sensor.plug_voltage", "Plug Voltage", "voltage"))
            val entities =
                arrayOf(
                    HaRegistries.Entity("sensor.plug_power", deviceId = "plug"),
                    HaRegistries.Entity("sensor.plug_voltage", deviceId = "plug"),
                )

            // when
            val result = sensorCatalog(input, registries(*entities))

            // then
            result.map { it.name } shouldBe listOf("Plug Power", "Plug Voltage")
        }

        "should add the area to repeated names when the sensors are in different areas" {
            // given
            val input = listOf(source("sensor.a", "Battery"), source("sensor.b", "Battery"), source("sensor.c", "Battery"))
            val entities =
                arrayOf(
                    HaRegistries.Entity("sensor.a", areaId = "kitchen"),
                    HaRegistries.Entity("sensor.b", areaId = "office"),
                )

            // when
            val result = sensorCatalog(input, registries(*entities))

            // then
            result.map { it.name } shouldBe listOf("Battery (Kitchen)", "Battery (Office)", "Battery")
        }

        "should keep the recorder name when the entity has no area" {
            // given
            val input = listOf(source("sensor.outdoor_temperature", "Outdoor temperature", "temperature"))
            val entity = HaRegistries.Entity("sensor.outdoor_temperature")

            // when
            val result = sensorCatalog(input, registries(entity))

            // then
            result shouldBe listOf(SensorDto("sensor.outdoor_temperature", "Outdoor temperature", null, null, "climate", null))
        }

        "should suffix repeated names in entity id order when two sensors of one area share a name" {
            // given
            val input = listOf(source("sensor.b", "Temperature"), source("sensor.a", "Temperature"))
            val entities = arrayOf(HaRegistries.Entity("sensor.a", deviceId = "aqara"), HaRegistries.Entity("sensor.b", deviceId = "aqara"))

            // when
            val result = sensorCatalog(input, registries(*entities))

            // then
            result.map { it.entityId to it.name } shouldBe
                listOf("sensor.a" to "Temperature (Kitchen)", "sensor.b" to "Temperature (Kitchen) 2")
        }

        "should put the sensor into the diagnostic category when its entity category is diagnostic or config" {
            // given
            val input = listOf(source("sensor.a", deviceClass = "temperature"), source("sensor.b", deviceClass = "battery"))
            val entities =
                arrayOf(
                    HaRegistries.Entity("sensor.a", entityCategory = "diagnostic"),
                    HaRegistries.Entity("sensor.b", entityCategory = "config"),
                )

            // when
            val result = sensorCatalog(input, registries(*entities))

            // then
            result.map { it.category } shouldBe listOf("diagnostic", "diagnostic")
        }

        "should keep the recorder-only sensor when the entity is missing from the registry" {
            // given
            val input = listOf(source("opower:elec_cost"))

            // when
            val result = sensorCatalog(input, registries())

            // then
            result shouldBe listOf(SensorDto("opower:elec_cost", "Elec cost", null, null, "other", null))
        }
    })
