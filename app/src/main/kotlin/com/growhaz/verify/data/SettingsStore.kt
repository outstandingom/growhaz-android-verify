package com.growhaz.verify.data

import android.content.Context
import android.content.SharedPreferences

data class AppSettings(
    val supabaseUrl: String = DEFAULT_SUPABASE_URL,
    val supabaseAnonKey: String = DEFAULT_SUPABASE_ANON_KEY,
    val ocrMode: String = OCR_MODE_ON_DEVICE,
    val ocrUrl: String = "",
    val ocrModel: String = "ocr-1",
    val ocrApiKey: String = "",
    val ocrFormat: String = "AUTO",
    val defaultAnchorOnBlockchain: Boolean = false,
    val defaultAnchorProcess: Boolean = false,
) {
    companion object {
        const val DEFAULT_SUPABASE_URL = "https://hkigsjwppfbtkuqhaxsp.supabase.co"
        const val DEFAULT_SUPABASE_ANON_KEY =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImhraWdzandwcGZidGt1cWhheHNwIiwicm9sZSI6ImFub24iLCJpYXQiOjE3NjkxODY2MjEsImV4cCI6MjA4NDc2MjYyMX0.wNueoaWZWlJY5TnQiZQKEfKwaSPhyt69X3M80ezO-Gc"
        const val OCR_MODE_ON_DEVICE = "ON_DEVICE_ONLY"
        const val OCR_MODE_SELF_HOSTED = "SELF_HOSTED_WITH_FALLBACK"
    }
}

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
)

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("growhaz_verify_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings = AppSettings(
        supabaseUrl = prefs.getString("supabase_url", AppSettings.DEFAULT_SUPABASE_URL)
            ?.ifBlank { AppSettings.DEFAULT_SUPABASE_URL } ?: AppSettings.DEFAULT_SUPABASE_URL,
        supabaseAnonKey = prefs.getString("supabase_anon_key", AppSettings.DEFAULT_SUPABASE_ANON_KEY)
            ?.ifBlank { AppSettings.DEFAULT_SUPABASE_ANON_KEY } ?: AppSettings.DEFAULT_SUPABASE_ANON_KEY,
        ocrMode = prefs.getString("ocr_mode", AppSettings.OCR_MODE_ON_DEVICE)
            ?: AppSettings.OCR_MODE_ON_DEVICE,
        ocrUrl = prefs.getString("ocr_url", "") ?: "",
        ocrModel = prefs.getString("ocr_model", "ocr-1") ?: "ocr-1",
        ocrApiKey = prefs.getString("ocr_api_key", "") ?: "",
        ocrFormat = prefs.getString("ocr_format", "AUTO") ?: "AUTO",
        defaultAnchorOnBlockchain = prefs.getBoolean("default_anchor_chain", false),
        defaultAnchorProcess = prefs.getBoolean("default_anchor_process", false),
    )

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putString("supabase_url", s.supabaseUrl.trim().trimEnd('/'))
            .putString("supabase_anon_key", s.supabaseAnonKey.trim())
            .putString("ocr_mode", s.ocrMode)
            .putString("ocr_url", s.ocrUrl.trim())
            .putString("ocr_model", s.ocrModel.trim().ifBlank { "ocr-1" })
            .putString("ocr_api_key", s.ocrApiKey.trim())
            .putString("ocr_format", s.ocrFormat)
            .putBoolean("default_anchor_chain", s.defaultAnchorOnBlockchain)
            .putBoolean("default_anchor_process", s.defaultAnchorProcess)
            .apply()
    }

    fun loadSession(): AuthSession? {
        val token = prefs.getString("auth_access_token", null) ?: return null
        val userId = prefs.getString("auth_user_id", null) ?: return null
        if (token.isBlank() || userId.isBlank()) return null
        return AuthSession(
            accessToken = token,
            refreshToken = prefs.getString("auth_refresh_token", "") ?: "",
            userId = userId,
            email = prefs.getString("auth_email", "") ?: "",
        )
    }

    fun saveSession(session: AuthSession) {
        prefs.edit()
            .putString("auth_access_token", session.accessToken)
            .putString("auth_refresh_token", session.refreshToken)
            .putString("auth_user_id", session.userId)
            .putString("auth_email", session.email)
            .apply()
    }

    fun clearSession() {
        prefs.edit()
            .remove("auth_access_token")
            .remove("auth_refresh_token")
            .remove("auth_user_id")
            .remove("auth_email")
            .apply()
    }
}
