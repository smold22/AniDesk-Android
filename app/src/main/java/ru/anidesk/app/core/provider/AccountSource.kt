package ru.anidesk.app.core.provider

enum class AccountSource(val value: Int) {
    ANIXART(0),
    YUMMY(1);

    companion object {
        fun from(value: Int): AccountSource = entries.firstOrNull { it.value == value } ?: ANIXART
    }
}
