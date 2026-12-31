package com.anjo.monhomeass.plugins

import com.anjo.monhomeass.testutils.FakeIdentityProvider
import com.anjo.monhomeass.testutils.prepareDatabase
import com.anjo.monhomeass.testutils.signInConfig
import com.anjo.monhomeass.testutils.withSeededSensors
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpStatusCode.Companion.Forbidden
import io.ktor.http.HttpStatusCode.Companion.OK
import io.ktor.http.HttpStatusCode.Companion.Unauthorized
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

class SignInKtTest :
    StringSpec({
        val provider = FakeIdentityProvider()
        afterSpec { provider.close() }

        fun get(
            path: String,
            token: String?,
        ): Pair<HttpStatusCode, String> {
            lateinit var answer: Pair<HttpStatusCode, String>
            testApplication {
                environment { config = signInConfig(provider.issuer) }
                answer = client.get(path) { token?.let(::bearerAuth) }.let { it.status to it.bodyAsText() }
            }
            return answer
        }

        "should refuse a call without a valid token" {
            // given
            prepareDatabase()
            val expired = Clock.System.now() - 5.minutes

            // when
            val answers =
                listOf(
                    null,
                    "not-a-token",
                    provider.token(VIEWER, forged = true),
                    provider.token(VIEWER, issuer = "https://evil.example.com/"),
                    provider.token(VIEWER, audience = "statistics"),
                    provider.token(VIEWER, expiresAt = expired),
                    provider.token(VIEWER, expiresAt = null),
                ).map { get("/sensors", it) }

            // then
            answers.map { it.first }.distinct() shouldBe listOf(Unauthorized)
            answers.first().second shouldContain "Sign in first"
        }

        "should let viewers read sensors and only admins read the recorder internals" {
            // given
            val database = prepareDatabase()

            // when
            val statuses =
                withSeededSensors(database) {
                    listOf(
                        "/sensors" to provider.token(VIEWER),
                        "/sensors" to provider.token(ADMIN),
                        "/sensors" to provider.token("statistics-admin"),
                        "/sensors" to provider.token(),
                        "/raw/migrations" to provider.token(VIEWER),
                    ).map { (path, token) -> get(path, token).first }
                }
            val adminOnRaw = get("/raw/migrations", provider.token(ADMIN)).first

            // then
            statuses shouldBe listOf(OK, OK, Forbidden, Forbidden, Forbidden)
            (adminOnRaw in setOf(Unauthorized, Forbidden)) shouldBe false
        }

        "should protect every documented path" {
            // given
            prepareDatabase()
            val paths =
                Regex(
                    "\"(/[^\"]*)\":\\s*\\{\\s*\"get\"",
                ).findAll(get("/openapi.json", null).second).map { it.groupValues[1] }.toList()

            // when
            val open = paths.filter { get(it.replace(Regex("\\{[^}]*}"), "x"), null).first != Unauthorized }

            // then
            paths.size shouldBe paths.distinct().size
            paths.contains("/sensors") shouldBe true
            open shouldBe emptyList()
        }

        "should keep the API page open and prepare its sign-in" {
            // given
            prepareDatabase()

            // when
            val pages = listOf("/swagger", "/swagger/swagger-ui-bundle.js", "/swagger/oauth2-redirect.html").map { get(it, null).first }
            val script = get("/swagger/swagger-initializer.js", null).second
            val docs = get("/openapi.json", null).second

            // then
            pages.distinct() shouldBe listOf(OK)
            script shouldContain "clientId: \"mon-home-ass\""
            script shouldContain "usePkceWithAuthorizationCodeGrant: true"
            docs shouldContain "/application/o/authorize/"
        }

        "should not start without an issuer unless sign-in is turned off" {
            shouldThrow<IllegalArgumentException> { MapApplicationConfig("ktor.auth.enabled" to "true").signIn() }
            shouldThrow<IllegalArgumentException> { MapApplicationConfig().signIn() }
            MapApplicationConfig("ktor.auth.enabled" to "false").signIn() shouldBe null
        }
    })
