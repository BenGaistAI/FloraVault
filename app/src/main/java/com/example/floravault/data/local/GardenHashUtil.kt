package com.example.floravault.data.local

object GardenHashUtil {
    fun computeHash(plants: List<Plant>): String {
        val str = plants
            .sortedBy { it.id }
            .joinToString("|") {
                "${it.id}_${it.species}_${it.name}"
            }
        return str.hashCode().toString()
    }
}
