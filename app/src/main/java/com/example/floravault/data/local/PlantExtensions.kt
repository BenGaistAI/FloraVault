package com.example.floravault.data.local

fun Plant.displayName(): String = when {
    !nickname.isNullOrBlank() -> nickname!!
    !name.isNullOrBlank() -> name
    else -> species.ifBlank { "Unknown Plant" }
}

fun Plant.displaySubtitle(): String = when {
    !nickname.isNullOrBlank() -> name
    else -> species.ifBlank { "" }
}
