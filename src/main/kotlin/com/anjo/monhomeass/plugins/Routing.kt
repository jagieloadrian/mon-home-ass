package com.anjo.monhomeass.plugins

import com.anjo.monhomeass.repository.EventRepo
import com.anjo.monhomeass.repository.MigrationRepo
import com.anjo.monhomeass.repository.RecorderRepo
import com.anjo.monhomeass.repository.SchemaChangesRepo
import com.anjo.monhomeass.repository.SensorRepo
import com.anjo.monhomeass.repository.StateMetadataRepo
import com.anjo.monhomeass.repository.StateRepo
import com.anjo.monhomeass.repository.StatisticMetaRepo
import com.anjo.monhomeass.repository.StatisticRepo
import com.anjo.monhomeass.repository.StatisticRunRepo
import com.anjo.monhomeass.routing.areaRoute
import com.anjo.monhomeass.routing.consumptionRoute
import com.anjo.monhomeass.routing.entitiesRoute
import com.anjo.monhomeass.routing.eventsRoute
import com.anjo.monhomeass.routing.migrationRoute
import com.anjo.monhomeass.routing.recorderRoute
import com.anjo.monhomeass.routing.schemaChangesRoute
import com.anjo.monhomeass.routing.sensorsRoute
import com.anjo.monhomeass.routing.stateHistoryRoute
import com.anjo.monhomeass.routing.stateRoute
import com.anjo.monhomeass.routing.statisticMetaRoute
import com.anjo.monhomeass.routing.statisticRoute
import com.anjo.monhomeass.routing.statisticRunRoute
import com.anjo.monhomeass.routing.statisticShortTermRoute
import com.anjo.monhomeass.routing.statisticSummaryRoute
import io.ktor.http.ContentType
import io.ktor.openapi.OpenApiDoc
import io.ktor.openapi.OpenApiInfo
import io.ktor.server.application.Application
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.openapi.OpenApiDocSource
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.routing.routingRoot

fun Application.configureRouting() {
    val eventRepo: EventRepo by dependencies
    val migrationRepo: MigrationRepo by dependencies
    val recorderRepo: RecorderRepo by dependencies
    val schemaChangesRepo: SchemaChangesRepo by dependencies
    val stateMetadataRepo: StateMetadataRepo by dependencies
    val statisticMetaRepo: StatisticMetaRepo by dependencies
    val statisticRepo: StatisticRepo by dependencies
    val stateRepo: StateRepo by dependencies
    val statisticRunRepo: StatisticRunRepo by dependencies
    val sensorRepo: SensorRepo by dependencies
    val signIn = environment.config.signIn()
    signIn?.let(::configureSignIn)
    routing {
        signedIn(signIn) {
            allow(signIn, VIEWER, ADMIN)
            route("/raw") {
                allow(signIn, ADMIN)
                migrationRoute(migrationRepo)
                recorderRoute(recorderRepo)
                schemaChangesRoute(schemaChangesRepo)
                eventsRoute(eventRepo)
                statisticRunRoute(statisticRunRepo)
            }
            entitiesRoute(stateMetadataRepo)
            statisticMetaRoute(statisticMetaRepo)
            statisticRoute(statisticRepo)
            statisticShortTermRoute(statisticRepo)
            statisticSummaryRoute(statisticRepo)
            stateRoute(stateRepo)
            stateHistoryRoute(stateRepo)
            sensorsRoute(sensorRepo)
            consumptionRoute(statisticRepo)
            areaRoute(sensorRepo, statisticRepo)
        }
    }

    val openApiDocInfo = OpenApiDoc(info = OpenApiInfo("Monitor Home Assistant Stats", "1.0"))
    val openApiDoc =
        OpenApiDocSource
            .Routing(ContentType.Application.Json) {
                routingRoot.descendants()
            }.read(this, openApiDocInfo)
    val openApiDocYaml =
        OpenApiDocSource
            .Routing(ContentType.Application.Yaml) {
                routingRoot.descendants()
            }.read(this, openApiDocInfo)

    routing {
        swaggerRoute(signIn)
        get("/openapi.json") {
            call.respondText(openApiDoc.content, openApiDoc.contentType)
        }
        get("/openapi.yaml") {
            call.respondText(openApiDocYaml.content, openApiDocYaml.contentType)
        }
    }
}
