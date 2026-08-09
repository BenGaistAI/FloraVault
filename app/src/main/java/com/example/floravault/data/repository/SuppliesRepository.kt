package com.example.floravault.data.repository

import android.content.Context
import com.example.floravault.BuildConfig
import com.example.floravault.data.local.CachedStore
import com.example.floravault.data.local.GardenHashUtil
import com.example.floravault.data.local.GardenSuggestion
import com.example.floravault.data.local.Plant
import com.example.floravault.data.local.StoreMappingResult
import com.example.floravault.data.local.StoreSearchCacheEntry
import com.example.floravault.data.local.SuggestionsResult
import com.example.floravault.data.local.SuppliesCache
import com.example.floravault.data.local.SuppliesCacheDao
import com.example.floravault.data.remote.AiService
import com.example.floravault.data.remote.PlacesService
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class SuppliesRepository(
    context: Context,
    private val suppliesCacheDao: SuppliesCacheDao
) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val prefs = appContext.getSharedPreferences("floravault_prefs", Context.MODE_PRIVATE)

    private val placesService: PlacesService by lazy {
        Retrofit.Builder()
            .baseUrl("https://maps.googleapis.com/maps/api/")
            .client(
                OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(PlacesService::class.java)
    }

    // ───────────────────────── Garden suggestions ─────────────────────────

    suspend fun getGardenSuggestions(
        userId: String,
        plants: List<Plant>,
        forceRefresh: Boolean = false
    ): SuggestionsResult = withContext(Dispatchers.IO) {
        val currentHash = GardenHashUtil.computeHash(plants)
        val cached = suppliesCacheDao.getSuggestionsForUser(userId)

        if (!forceRefresh && cached != null && cached.gardenHash == currentHash) {
            parseSuggestions(cached.suggestionsJson)?.let {
                return@withContext SuggestionsResult(it, isFromCache = true)
            }
        }

        try {
            val response = AiService.generateContent(buildGardenSuggestionsPrompt(plants))
            val suggestions = parseSuggestions(response)
                ?: throw IllegalStateException("Could not parse AI response")
            suppliesCacheDao.insertOrUpdate(
                SuppliesCache(
                    userId = userId,
                    gardenHash = currentHash,
                    suggestionsJson = gson.toJson(suggestions),
                    lastUpdated = System.currentTimeMillis()
                )
            )
            SuggestionsResult(suggestions, isFromCache = false)
        } catch (e: Exception) {
            val staleSuggestions = cached?.let { parseSuggestions(it.suggestionsJson) }
            if (staleSuggestions != null) {
                SuggestionsResult(staleSuggestions, isFromCache = true, isStale = true)
            } else {
                SuggestionsResult(FALLBACK_SUGGESTIONS, isFromCache = false, isStale = true)
            }
        }
    }

    private fun buildGardenSuggestionsPrompt(plants: List<Plant>): String = """
You are a plant care expert. Analyze this plant collection and suggest specific supplies the owner needs.

Plants: ${plants.joinToString(", ") { "${it.name} (${it.species.ifBlank { "unknown species" }})" }}

For each suggestion respond ONLY in this exact JSON format (no markdown, no code fences, raw JSON array):
[
  {
    "category": "Water & Watering",
    "productName": "Distilled water",
    "reason": "Essential for carnivorous plants like Sarracenia",
    "emoji": "💧",
    "relatedPlants": ["Harold"],
    "searchQuery": "distilled water"
  }
]

Generate 6-10 suggestions total. Be specific to the actual plants listed. Categories must be one of:
Water & Watering, Soil & Substrate, Feeding & Fertilizers, Pots & Planters, Tools & Equipment, Lighting, Pest Control, Temperature & Humidity
""".trimIndent()

    private fun parseSuggestions(text: String): List<GardenSuggestion>? = try {
        val cleaned = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr = JSONArray(cleaned)
        val list = mutableListOf<GardenSuggestion>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val relatedPlants = mutableListOf<String>()
            o.optJSONArray("relatedPlants")?.let { rp -> for (j in 0 until rp.length()) relatedPlants += rp.optString(j) }
            list += GardenSuggestion(
                category = o.optString("category"),
                productName = o.optString("productName"),
                reason = o.optString("reason"),
                emoji = o.optString("emoji", "🌿"),
                relatedPlants = relatedPlants,
                searchQuery = o.optString("searchQuery", o.optString("productName"))
            )
        }
        list.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    }

    // ───────────────────────── Product → store mapping ─────────────────────────

    suspend fun getStoreMapping(searchTerm: String): StoreMappingResult = withContext(Dispatchers.IO) {
        val key = searchTerm.lowercase().trim()
        val cache = loadProductStoreMappings()
        cache[key]?.let { return@withContext it }

        val result = try {
            parseStoreMapping(AiService.generateContent(buildStoreMappingPrompt(searchTerm)))
        } catch (_: Exception) {
            null
        } ?: StoreMappingResult(
            storeTypes = listOf("garden center"),
            searchQueries = listOf("garden center near me")
        )

        val updated = cache.toMutableMap().apply { put(key, result) }
        saveProductStoreMappings(updated)
        result
    }

    private fun buildStoreMappingPrompt(searchTerm: String): String = """
You are a retail expert. For the plant supply product "$searchTerm", determine which types of stores would carry it.

Respond ONLY in this exact JSON format (raw JSON, no markdown):
{
  "storeTypes": ["pet store", "garden center"],
  "searchQueries": ["pet store near me", "garden center near me"],
  "likelyAlsoCarries": ["fish food", "aquarium supplies", "live plants"]
}

Store types must be real Google Places searchable terms.
Common store types: garden center, pet store, hardware store, supermarket, pharmacy, plant nursery, aquarium store, home improvement store, florist, farmers market
""".trimIndent()

    private fun parseStoreMapping(text: String): StoreMappingResult? = try {
        val cleaned = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val o = JSONObject(cleaned)
        fun stringList(name: String): List<String> {
            val out = mutableListOf<String>()
            o.optJSONArray(name)?.let { a -> for (i in 0 until a.length()) out += a.optString(i) }
            return out
        }
        val storeTypes = stringList("storeTypes")
        storeTypes.takeIf { it.isNotEmpty() }?.let {
            StoreMappingResult(
                storeTypes = it,
                searchQueries = stringList("searchQueries"),
                likelyAlsoCarries = stringList("likelyAlsoCarries")
            )
        }
    } catch (_: Exception) {
        null
    }

    // ───────────────────────── Nearby store search ─────────────────────────

    suspend fun searchNearbyStores(
        searchQuery: String,
        latitude: Double,
        longitude: Double,
        storeType: String
    ): List<CachedStore> = withContext(Dispatchers.IO) {
        val cacheKey = "${searchQuery}_${"%.2f".format(latitude)}_${"%.2f".format(longitude)}"
        val cacheMap = loadStoreResultsCache()
        val cachedEntry = cacheMap[cacheKey]
        if (cachedEntry != null && System.currentTimeMillis() - cachedEntry.cachedAt < STORE_CACHE_TTL_MS) {
            return@withContext cachedEntry.stores
        }

        val stores = try {
            val response = placesService.nearbySearch(
                location = "$latitude,$longitude",
                radius = 10000,
                keyword = searchQuery,
                apiKey = BuildConfig.MAPS_API_KEY
            )
            val likelyProducts = getStoreProducts(storeType)
            response.results.map { place ->
                CachedStore(
                    placeId = place.placeId,
                    name = place.name,
                    address = place.vicinity,
                    rating = place.rating,
                    userRatingsTotal = place.userRatingsTotal,
                    isOpen = place.openingHours?.openNow,
                    latitude = place.geometry.location.lat,
                    longitude = place.geometry.location.lng,
                    storeType = storeType,
                    likelyProducts = likelyProducts
                )
            }
        } catch (_: Exception) {
            emptyList()
        }

        if (stores.isNotEmpty()) {
            val updated = cacheMap.toMutableMap().apply {
                put(cacheKey, StoreSearchCacheEntry(stores, System.currentTimeMillis()))
            }
            saveStoreResultsCache(updated)
        }
        stores
    }

    private suspend fun getStoreProducts(storeType: String): List<String> {
        val key = "store_products_${storeType.lowercase().trim()}"
        prefs.getString(key, null)?.let { cached ->
            return runCatching { parseStringArray(cached) }.getOrNull() ?: emptyList()
        }
        return try {
            val products = parseStringArray(AiService.generateContent(buildStoreProductsPrompt(storeType)))
            prefs.edit().putString(key, gson.toJson(products)).apply()
            products
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun buildStoreProductsPrompt(storeType: String): String = """
List 6-8 plant-related products commonly found at a $storeType.
Respond ONLY as a JSON array of strings (raw JSON, no markdown):
["product1", "product2", ...]
Keep each item under 4 words.
""".trimIndent()

    private fun parseStringArray(text: String): List<String> {
        val cleaned = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val arr = JSONArray(cleaned)
        return (0 until arr.length()).map { arr.optString(it) }
    }

    // ───────────────────────── Store details ─────────────────────────

    suspend fun getStoreDetails(placeId: String): CachedStore? = withContext(Dispatchers.IO) {
        val key = "store_details_$placeId"
        prefs.getString(key, null)?.let { cached ->
            return@withContext runCatching { gson.fromJson(cached, CachedStore::class.java) }.getOrNull()
        }
        try {
            val response = placesService.placeDetails(
                placeId = placeId,
                fields = "name,formatted_phone_number,website,opening_hours",
                apiKey = BuildConfig.MAPS_API_KEY
            )
            val result = response.result ?: return@withContext null
            val details = CachedStore(
                placeId = placeId,
                name = result.name,
                phoneNumber = result.formattedPhoneNumber,
                website = result.website,
                isOpen = result.openingHours?.openNow
            )
            prefs.edit().putString(key, gson.toJson(details)).apply()
            details
        } catch (_: Exception) {
            null
        }
    }

    // ───────────────────────── SharedPreferences helpers ─────────────────────────

    private fun loadProductStoreMappings(): Map<String, StoreMappingResult> {
        val json = prefs.getString(PRODUCT_STORE_MAPPINGS_KEY, null) ?: return emptyMap()
        val type = object : TypeToken<Map<String, StoreMappingResult>>() {}.type
        return runCatching { gson.fromJson<Map<String, StoreMappingResult>>(json, type) }.getOrNull() ?: emptyMap()
    }

    private fun saveProductStoreMappings(map: Map<String, StoreMappingResult>) {
        prefs.edit().putString(PRODUCT_STORE_MAPPINGS_KEY, gson.toJson(map)).apply()
    }

    private fun loadStoreResultsCache(): Map<String, StoreSearchCacheEntry> {
        val json = prefs.getString(STORE_RESULTS_CACHE_KEY, null) ?: return emptyMap()
        val type = object : TypeToken<Map<String, StoreSearchCacheEntry>>() {}.type
        return runCatching { gson.fromJson<Map<String, StoreSearchCacheEntry>>(json, type) }.getOrNull() ?: emptyMap()
    }

    private fun saveStoreResultsCache(map: Map<String, StoreSearchCacheEntry>) {
        prefs.edit().putString(STORE_RESULTS_CACHE_KEY, gson.toJson(map)).apply()
    }

    companion object {
        private const val PRODUCT_STORE_MAPPINGS_KEY = "product_store_mappings"
        private const val STORE_RESULTS_CACHE_KEY = "store_results_cache"
        private const val STORE_CACHE_TTL_MS = 86_400_000L // 24 hours

        val FALLBACK_SUGGESTIONS = listOf(
            GardenSuggestion("Water & Watering", "Watering can", "Essential for all plants", "🪣", emptyList(), "watering can"),
            GardenSuggestion("Soil & Substrate", "Potting mix", "General purpose soil", "🌱", emptyList(), "potting soil"),
            GardenSuggestion("Tools & Equipment", "Pruning scissors", "For trimming and maintenance", "✂️", emptyList(), "pruning scissors"),
            GardenSuggestion("Pest Control", "Neem oil spray", "Natural pest deterrent", "🌿", emptyList(), "neem oil"),
            GardenSuggestion("Feeding & Fertilizers", "Liquid fertilizer", "Balanced plant nutrition", "💧", emptyList(), "liquid fertilizer"),
            GardenSuggestion("Pots & Planters", "Drainage pots", "Proper drainage prevents root rot", "🪴", emptyList(), "plant pots")
        )
    }
}
