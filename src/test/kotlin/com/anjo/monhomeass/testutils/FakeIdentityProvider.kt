package com.anjo.monhomeass.testutils

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sun.net.httpserver.HttpServer
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant

fun signInConfig(issuer: String) =
    testApplicationConfig().apply {
        put("ktor.auth.enabled", "true")
        put("ktor.auth.issuer", issuer)
        put("ktor.auth.client_id", "mon-home-ass")
    }

class FakeIdentityProvider : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val key = rsa()
    private val otherKey = rsa()
    val issuer = "http://127.0.0.1:${server.address.port}/application/o/mon-home-ass/"

    init {
        server.createContext("/application/o/mon-home-ass/jwks/") {
            val public = key.public as RSAPublicKey
            val (n, e) = base64(public.modulus) to base64(public.publicExponent)
            val body = """{"keys":[{"kty":"RSA","kid":"k1","use":"sig","alg":"RS256","n":"$n","e":"$e"}]}""".toByteArray()
            it.sendResponseHeaders(200, body.size.toLong())
            it.responseBody.use { out -> out.write(body) }
        }
        server.start()
    }

    fun token(
        vararg groups: String,
        issuer: String = this.issuer,
        audience: String = "mon-home-ass",
        expiresAt: Instant? = Clock.System.now() + 5.minutes,
        forged: Boolean = false,
    ): String =
        JWT
            .create()
            .withKeyId("k1")
            .withIssuer(issuer)
            .withAudience(audience)
            .withSubject("ann")
            .withExpiresAt(expiresAt?.toJavaInstant())
            .withClaim("groups", groups.toList())
            .sign((if (forged) otherKey else key).let { Algorithm.RSA256(it.public as RSAPublicKey, it.private as RSAPrivateKey) })

    override fun close() = server.stop(0)
}

private fun rsa(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

private fun base64(number: BigInteger) =
    Base64.getUrlEncoder().withoutPadding().encodeToString(number.toByteArray().dropWhile { it == 0.toByte() }.toByteArray())
