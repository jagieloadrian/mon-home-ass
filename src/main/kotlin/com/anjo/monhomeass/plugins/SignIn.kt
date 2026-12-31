package com.anjo.monhomeass.plugins

import com.anjo.monhomeass.model.dto.ErrorDto
import com.auth0.jwk.JwkProviderBuilder
import io.ktor.http.HttpStatusCode
import io.ktor.openapi.OAuthFlow
import io.ktor.openapi.OAuthFlows
import io.ktor.server.application.Application
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.install
import io.ktor.server.application.isHandled
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.openapi.registerOAuth2SecurityScheme
import java.net.URI
import java.util.concurrent.TimeUnit

const val VIEWER = "mon-home-ass-viewer"
const val ADMIN = "mon-home-ass-admin"
val SCOPES = listOf("openid", "email", "profile")

private const val PROVIDER = "oidc"
private const val GROUPS_CLAIM = "groups"
private const val CLOCK_SKEW_SECONDS = 60L
private const val JWKS_CACHE_SIZE = 10L
private const val JWKS_CACHE_HOURS = 24L
private const val JWKS_FETCHES_PER_MINUTE = 10L

data class SignIn(
    val issuer: String,
    val clientId: String,
)

fun ApplicationConfig.signIn(): SignIn? {
    if (propertyOrNull("ktor.auth.enabled")?.getString() == "false") return null
    val issuer = propertyOrNull("ktor.auth.issuer")?.getString().orEmpty()
    require(issuer.isNotBlank()) { "OIDC_ISSUER is required, AUTH_ENABLED=false is for local development only" }
    return SignIn(issuer.trimEnd('/') + "/", property("ktor.auth.client_id").getString())
}

fun Application.configureSignIn(signIn: SignIn) {
    val issuer = URI(signIn.issuer)
    val keys =
        JwkProviderBuilder(issuer.resolve("jwks/").toURL())
            .cached(JWKS_CACHE_SIZE, JWKS_CACHE_HOURS, TimeUnit.HOURS)
            .rateLimited(JWKS_FETCHES_PER_MINUTE, 1, TimeUnit.MINUTES)
            .build()
    install(Authentication) {
        jwt(PROVIDER) {
            verifier(keys, signIn.issuer) {
                withAudience(signIn.clientId)
                acceptLeeway(CLOCK_SKEW_SECONDS)
            }
            validate { token -> JWTPrincipal(token.payload).takeIf { token.subject != null && token.expiresAt != null } }
            challenge { _, _ -> call.respond(HttpStatusCode.Unauthorized, ErrorDto("Sign in first")) }
        }
    }
    registerOAuth2SecurityScheme(
        PROVIDER,
        OAuthFlows(
            authorizationCode =
                OAuthFlow(
                    authorizationUrl = issuer.resolve("../authorize/").toString(),
                    tokenUrl = issuer.resolve("../token/").toString(),
                    scopes = SCOPES.associateWith { it },
                ),
        ),
    )
}

fun Route.signedIn(
    signIn: SignIn?,
    build: Route.() -> Unit,
) {
    if (signIn == null) build() else authenticate(PROVIDER, build = build)
}

fun Route.allow(
    signIn: SignIn?,
    vararg groups: String,
) {
    if (signIn != null) install(RequireGroup) { allowed = groups.toSet() }
}

private class RequireGroupConfig {
    var allowed: Set<String> = emptySet()
}

private val RequireGroup =
    createRouteScopedPlugin("RequireGroup", ::RequireGroupConfig) {
        val allowed = pluginConfig.allowed
        on(AuthenticationChecked) { call ->
            if (call.isHandled) return@on
            val groups =
                call
                    .principal<JWTPrincipal>()
                    ?.payload
                    ?.getClaim(GROUPS_CLAIM)
                    ?.asList(String::class.java)
                    .orEmpty()
            if (groups.none(allowed::contains)) call.respond(HttpStatusCode.Forbidden, ErrorDto("Your account has no access"))
        }
    }
