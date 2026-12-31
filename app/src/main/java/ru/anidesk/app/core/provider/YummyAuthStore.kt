package ru.anidesk.app.core.provider

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class YummySession(
    val token: String,
    val profileId: Int,
    val login: String,
    val avatar: String,
)

class YummyAuthStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _session = MutableStateFlow<YummySession?>(null)
    val session: StateFlow<YummySession?> = _session.asStateFlow()

    init {
        publish()
    }

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().apply {
                if (value.isNullOrBlank()) remove(KEY_TOKEN) else putString(KEY_TOKEN, value)
                apply()
            }
            publish()
        }

    var profileId: Int
        get() = prefs.getInt(KEY_PROFILE_ID, 0)
        set(value) {
            prefs.edit().putInt(KEY_PROFILE_ID, value).apply()
            publish()
        }

    var login: String
        get() = prefs.getString(KEY_LOGIN, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_LOGIN, value).apply()
            publish()
        }

    var avatar: String
        get() = prefs.getString(KEY_AVATAR, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_AVATAR, value).apply()
            publish()
        }

    fun save(token: String, profileId: Int, login: String, avatar: String) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putInt(KEY_PROFILE_ID, profileId)
            .putString(KEY_LOGIN, login)
            .putString(KEY_AVATAR, avatar)
            .apply()
        publish()
    }

    fun clear() {
        prefs.edit().clear().apply()
        publish()
    }

    private fun publish() {
        val currentToken = token
        _session.value = if (currentToken == null) {
            null
        } else {
            YummySession(
                token = currentToken,
                profileId = profileId,
                login = login,
                avatar = avatar,
            )
        }
    }

    private companion object {
        const val PREFS_NAME = "anidesk_yummy_auth"
        const val KEY_TOKEN = "token"
        const val KEY_PROFILE_ID = "profile_id"
        const val KEY_LOGIN = "login"
        const val KEY_AVATAR = "avatar"
    }
}
