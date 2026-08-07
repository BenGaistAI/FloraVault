package com.example.floravault.data.local

enum class CatalogSortOrder(val key: String, val label: String) {
    RECENT_FIRST("RECENT_FIRST", "Most Recent"),
    NAME_ASC("NAME_ASC", "Name A-Z"),
    NAME_DESC("NAME_DESC", "Name Z-A"),
    COMMON_NAME_ASC("COMMON_NAME_ASC", "Common Name A-Z");

    companion object {
        fun fromKey(key: String?) = entries.find { it.key == key } ?: RECENT_FIRST
    }
}
