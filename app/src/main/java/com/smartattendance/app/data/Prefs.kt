package com.smartattendance.app.data

import android.content.Context

/**
 * Tiny synchronous preferences (language + last org). Kept in
 * SharedPreferences on purpose: MainActivity needs the language
 * synchronously in attachBaseContext, before any coroutine can run.
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("smart_attendance", Context.MODE_PRIVATE)

    var language: String
        get() = sp.getString(KEY_LANGUAGE, "en") ?: "en"
        set(value) = sp.edit().putString(KEY_LANGUAGE, value).apply()

    var lastOrgId: String?
        get() = sp.getString(KEY_ORG_ID, null)
        set(value) = sp.edit().putString(KEY_ORG_ID, value).apply()

    companion object {
        private const val KEY_LANGUAGE = "language"
        private const val KEY_ORG_ID = "last_org_id"
    }
}
