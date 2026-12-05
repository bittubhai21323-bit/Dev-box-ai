package com.example.devboxai.firebase

import java.security.MessageDigest

/**
 * Privacy rule (Boss, 2026-12-05): "Koi bhi dusra admi ya koi bhi ho, user ka
 * detail/name koi bhi na dekh sake mere permission ke bina. User ka IP hash me
 * aye, lekin hash se IP na bane, usi hash se user ke paas jaye jiska IP ka
 * hash tha."
 *
 * Matlab:
 * - Server par user ki pehchan (IP / device) sirf SHA-256 HASH me save hogi.
 * - Hash se asli IP/detail wapas nahi ban sakta (one-way hai).
 * - Wahi hash dubara aaye to pata chalega ye wahi user hai — bina uska
 *   naam/IP dekhe.
 * - Raw IP, naam, ya koi personal detail server par kabhi save nahi hogi.
 */
object PrivacyHash {

    // Namak (salt) — hash ko aur majboot karta hai, taaki aam IP ki list se
    // koi match karke asli IP na nikaal le.
    private const val SALT = "devbox-privacy-2026"

    /** Kisi bhi pehchan wali cheez (IP, device id) ka one-way hash. */
    fun hash(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("$SALT|${value.trim().lowercase()}".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** IP ka hash — server par sirf ye jayega, asli IP kabhi nahi. */
    fun ipHash(ip: String): String = hash(ip)

    /** Device ka hash — user ko pehchanne ke liye, bina detail dikhaye. */
    fun deviceHash(deviceId: String): String = hash(deviceId)
}
