package com.example.floravault.data.local

/** One AI-generated shopping suggestion tied to the user's current garden. */
data class GardenSuggestion(
    val category: String = "",
    val productName: String = "",
    val reason: String = "",
    val emoji: String = "🌿",
    val relatedPlants: List<String> = emptyList(),
    val searchQuery: String = ""
)

/** Which kinds of stores carry a given product — cached permanently per search term. */
data class StoreMappingResult(
    val storeTypes: List<String> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val likelyAlsoCarries: List<String> = emptyList(),
    val cachedAt: Long = System.currentTimeMillis()
)

/** A single nearby store, merged from Google Places + AI-guessed likely products. */
data class CachedStore(
    val placeId: String = "",
    val name: String = "",
    val address: String = "",
    val rating: Float = 0f,
    val userRatingsTotal: Int = 0,
    val isOpen: Boolean? = null,
    val phoneNumber: String? = null,
    val website: String? = null,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val storeType: String = "",
    val likelyProducts: List<String> = emptyList()
)

/** Wrapper cached under "store_results_cache" — expires after 24h. */
data class StoreSearchCacheEntry(
    val stores: List<CachedStore> = emptyList(),
    val cachedAt: Long = System.currentTimeMillis()
)

/** Result of a garden-suggestions fetch, annotated with where the data came from. */
data class SuggestionsResult(
    val suggestions: List<GardenSuggestion>,
    val isFromCache: Boolean,
    val isStale: Boolean = false
)
