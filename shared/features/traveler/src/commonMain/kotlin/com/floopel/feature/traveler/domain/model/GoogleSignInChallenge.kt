package com.floopel.feature.traveler.domain.model

/** One server-issued Google sign-in attempt, kept only while the provider chooser is open. */
class GoogleSignInChallenge(val id: String, val nonce: String) {
    override fun toString() = "GoogleSignInChallenge([REDACTED])"
}
