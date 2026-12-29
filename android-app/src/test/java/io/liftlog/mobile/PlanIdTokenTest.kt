package io.liftlog.mobile

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import org.junit.Assert.*
import org.junit.Test
import java.util.Date

class PlanIdTokenTest {
    private val now=1700000000000L
    private val client="oaiapp_test"
    private val key=RSAKeyGenerator(2048).keyID("test").generate()
    private val jwks=JWKSet(key.toPublicJWK()).toString()
    private fun jwt(verified:Boolean=true,expiry:Long=now+120000):String {
        val claims=JWTClaimsSet.Builder().issuer("https://auth.openai.com").audience(client)
            .subject("test-subject").issueTime(Date(now)).expirationTime(Date(expiry))
            .claim("nonce","test-nonce").claim("email","test@example.invalid")
            .claim("email_verified",verified).build()
        return SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(),claims).apply{sign(RSASSASigner(key))}.serialize()
    }
    @Test fun verifiedIdentity(){
        assertEquals("test-subject" to "test@example.invalid",PlanIdToken.verify(jwt(),jwks,client,"test-nonce",now))
    }
    @Test fun rejectsWrongClaims(){
        assertThrows(IllegalArgumentException::class.java){PlanIdToken.verify(jwt(),jwks,client,"other",now)}
        assertThrows(IllegalArgumentException::class.java){PlanIdToken.verify(jwt(),jwks,"other","test-nonce",now)}
        assertThrows(IllegalArgumentException::class.java){PlanIdToken.verify(jwt(false),jwks,client,"test-nonce",now)}
        assertThrows(IllegalArgumentException::class.java){PlanIdToken.verify(jwt(expiry=now-120000),jwks,client,"test-nonce",now)}
    }
    @Test fun rejectsOtherSigningKey(){
        val other=JWKSet(RSAKeyGenerator(2048).keyID("test").generate().toPublicJWK()).toString()
        assertThrows(IllegalArgumentException::class.java){PlanIdToken.verify(jwt(),other,client,"test-nonce",now)}
    }
}
