package com.example.group2mts.common

import android.util.Log
import com.example.group2mts.data.HydrationRepository

/**
 * True when the signed-in account has not finished onboarding yet.
 * If the profile cannot be read, answer false so nobody gets stuck on the onboarding screen.
 */
suspend fun needsOnboarding(): Boolean = try {
    HydrationRepository().getProfile().gender == null
} catch (e: Exception) {
    false
}

/** Turns a raw backend or network exception into a message a user can act on. */
fun friendlyError(e: Exception, fallback: String = "Something went wrong. Please try again."): String {
    Log.e("Gluggo", "Request failed", e)
    val msg = e.message.orEmpty().lowercase()
    return when {
        "invalid login credentials" in msg -> "Wrong email or password."
        "already registered" in msg || "already been registered" in msg ->
            "This email is already registered. Try logging in."
        "email not confirmed" in msg -> "Please confirm your email first, then log in."
        "rate limit" in msg || "too many" in msg ->
            "Too many attempts. Please wait a moment and try again."
        "password should be" in msg -> "Choose a stronger password (at least 6 characters)."
        "unable to resolve" in msg || "timeout" in msg || "timed out" in msg ||
            "failed to connect" in msg || "unknownhost" in msg || "network" in msg ->
            "No internet connection. Check your network and try again."
        else -> fallback
    }
}
