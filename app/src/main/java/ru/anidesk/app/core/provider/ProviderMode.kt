package ru.anidesk.app.core.provider

import kotlinx.coroutines.flow.MutableStateFlow

object FallbackState {
    val Inactive = MutableStateFlow(false)
}

enum class ProviderKind {
    ANIXART,
    YUMMY_ANIME,
}

enum class ProviderMode {
    AUTO,
    ANIXART_ONLY,
    YUMMY_ONLY,
}
