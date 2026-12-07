package com.pdynooo.drinkupforest.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** 로그인(PKCE, RFC 7636). verifier 는 무작위 32바이트, challenge 는 그 SHA-256 */
object Pkce {
    private val enc = Base64.getUrlEncoder().withoutPadding()
    fun verifier(): String = ByteArray(32).also { SecureRandom().nextBytes(it) }.let(enc::encodeToString)
    fun challenge(verifier: String): String = enc.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
}
