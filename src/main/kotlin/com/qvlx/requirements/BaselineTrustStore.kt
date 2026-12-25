package com.qvlx.requirements

import com.intellij.ide.util.PropertiesComponent
import java.security.SecureRandom
import java.util.Base64

object BaselineTrustStore {
    private const val KEY = "requirements.traceBaseline.authenticationKey.v1"

    fun key(): ByteArray {
        val properties = PropertiesComponent.getInstance()
        val existing = properties.getValue(KEY)
        if (!existing.isNullOrBlank()) {
            return runCatching { Base64.getUrlDecoder().decode(existing) }
                .getOrNull()
                ?.takeIf { it.size >= 32 }
                ?: createKey(properties)
        }
        return createKey(properties)
    }

    private fun createKey(properties: PropertiesComponent): ByteArray {
        val generated = ByteArray(32)
        SecureRandom().nextBytes(generated)
        properties.setValue(
            KEY,
            Base64.getUrlEncoder().withoutPadding().encodeToString(generated)
        )
        return generated
    }
}
