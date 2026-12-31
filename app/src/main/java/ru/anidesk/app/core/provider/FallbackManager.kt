package ru.anidesk.app.core.provider

import android.util.Log
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import ru.anidesk.app.core.settings.SettingsStore
import java.io.IOException

class FallbackManager(
    private val primaryName: String = "Anixart",
    private val secondaryName: String = "YummyAnime",
    private val settingsStore: SettingsStore,
    private val circuitBreaker: CircuitBreaker = CircuitBreaker(),
) {
    private val _activeProvider = MutableStateFlow(ProviderKind.ANIXART)
    val activeProvider: StateFlow<ProviderKind> = _activeProvider

    private val _fallbackActive = MutableStateFlow(false)
    val fallbackActive: StateFlow<Boolean> = _fallbackActive

    suspend fun <T> execute(
        operation: String,
        primary: suspend () -> T,
        secondary: suspend () -> T,
        isEmpty: (T) -> Boolean = { false },
    ): T {
        val mode = mode()
        if (mode == ProviderMode.YUMMY_ONLY) {
            logSwitch(operation, "mode=YUMMY_ONLY", ProviderKind.YUMMY_ANIME)
            return callSecondary(operation, secondary)
        }
        if (mode == ProviderMode.ANIXART_ONLY) {
            _activeProvider.value = ProviderKind.ANIXART
            _fallbackActive.value = false
            return primary()
        }

        if (circuitBreaker.isOpen()) {
            logSwitch(operation, "circuit open", ProviderKind.YUMMY_ANIME)
            return callSecondary(operation, secondary)
        }
        if (circuitBreaker.isProbing()) {
            Log.i(TAG, "$operation: probing $primaryName after cooldown")
        }

        try {
            val result = primary()
            if (isEmpty(result)) {
                val failures = circuitBreaker.recordFailure()
                logFailure(operation, "$primaryName empty response", failures)
                return callSecondary(operation, secondary)
            }
            circuitBreaker.recordSuccess()
            _activeProvider.value = ProviderKind.ANIXART
            _fallbackActive.value = false
            return result
        } catch (e: TimeoutCancellationException) {
            return onPrimaryError(operation, secondary, e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isFallbackWorthy(e)) throw e
            return onPrimaryError(operation, secondary, e)
        }
    }

    suspend fun resetBreaker() {
        circuitBreaker.reset()
    }

    private suspend fun <T> onPrimaryError(
        operation: String,
        secondary: suspend () -> T,
        error: Exception,
    ): T {
        val failures = circuitBreaker.recordFailure()
        logFailure(operation, "${error.javaClass.simpleName}: ${error.message}", failures)
        return callSecondary(operation, secondary)
    }

    private suspend fun <T> callSecondary(
        operation: String,
        secondary: suspend () -> T,
    ): T = try {
        val result = secondary()
        _activeProvider.value = ProviderKind.YUMMY_ANIME
        _fallbackActive.value = true
        Log.i(TAG, "$operation: served by $secondaryName")
        result
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$operation: $secondaryName failed (${e.javaClass.simpleName}: ${e.message})")
        throw e
    }

    private suspend fun mode(): ProviderMode = when (settingsStore.providerMode.first()) {
        1 -> ProviderMode.ANIXART_ONLY
        2 -> ProviderMode.YUMMY_ONLY
        else -> ProviderMode.AUTO
    }

    private fun isFallbackWorthy(error: Exception): Boolean = when (error) {
        is IOException,
        is SerializationException,
        is IllegalStateException,
        is NoSuchElementException,
        -> true
        is ResponseException -> error.response.status.value in 500..599 ||
            error.response.status.value == 403 ||
            error.response.status.value == 429
        else -> false
    }

    private fun logFailure(operation: String, reason: String, failures: Int) {
        Log.w(TAG, "$operation: $primaryName failed ($reason), consecutive failures=$failures")
    }

    private fun logSwitch(operation: String, reason: String, target: ProviderKind) {
        Log.i(TAG, "$operation: switching to $target ($reason)")
    }

    companion object {
        private const val TAG = "AniDeskProvider"
    }
}
