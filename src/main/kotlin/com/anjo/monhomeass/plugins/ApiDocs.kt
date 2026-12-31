package com.anjo.monhomeass.plugins

import com.anjo.monhomeass.model.dto.ErrorDto
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFilePath
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondRedirect
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.util.getOrFail
import java.util.Properties

private const val WEBJAR = "org.webjars/swagger-ui"
private val FILE_NAME = Regex("[A-Za-z0-9-]+(\\.[a-z0-9]+)+")

fun Route.swaggerRoute(signIn: SignIn?) {
    val version = swaggerVersion()
    val oauth =
        signIn?.let {
            """ui.initOAuth({clientId: "${it.clientId}", scopes: "${SCOPES.joinToString(
                " ",
            )}", usePkceWithAuthorizationCodeGrant: true});"""
        }
    get("/swagger") { call.respondRedirect("/swagger/index.html") }
    get("/swagger/swagger-initializer.js") {
        call.respondText(
            """
            window.onload = () => {
              const ui = SwaggerUIBundle({
                url: "/openapi.json",
                dom_id: "#swagger-ui",
                deepLinking: true,
                presets: [SwaggerUIBundle.presets.apis, SwaggerUIStandalonePreset],
                layout: "StandaloneLayout",
              });
              ${oauth.orEmpty()}
            };
            """.trimIndent(),
            ContentType.Text.JavaScript,
        )
    }
    get("/swagger/{file}") {
        val file = call.parameters.getOrFail("file")
        val page =
            if (FILE_NAME.matches(
                    file,
                )
            ) {
                SignIn::class.java.getResource("/META-INF/resources/webjars/swagger-ui/$version/$file")
            } else {
                null
            }
        if (page == null) {
            call.respond(HttpStatusCode.NotFound, ErrorDto("Unknown page"))
        } else {
            call.respondBytes(page.readBytes(), ContentType.defaultForFilePath(file))
        }
    }
}

private fun swaggerVersion(): String {
    val properties = checkNotNull(SignIn::class.java.getResourceAsStream("/META-INF/maven/$WEBJAR/pom.properties"))
    return Properties().apply { properties.use(::load) }.getProperty("version")
}
