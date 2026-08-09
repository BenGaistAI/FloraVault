package com.example.floravault.data.remote

import com.google.gson.annotations.SerializedName

data class PlacesNearbySearchResponse(
    @SerializedName("results") val results: List<PlaceResult> = emptyList(),
    @SerializedName("status") val status: String = ""
)

data class PlaceResult(
    @SerializedName("place_id") val placeId: String = "",
    @SerializedName("name") val name: String = "",
    @SerializedName("vicinity") val vicinity: String = "",
    @SerializedName("rating") val rating: Float = 0f,
    @SerializedName("user_ratings_total") val userRatingsTotal: Int = 0,
    @SerializedName("geometry") val geometry: PlaceGeometry = PlaceGeometry(),
    @SerializedName("opening_hours") val openingHours: PlaceOpeningHours? = null
)

data class PlaceGeometry(
    @SerializedName("location") val location: PlaceLatLng = PlaceLatLng()
)

data class PlaceLatLng(
    @SerializedName("lat") val lat: Double = 0.0,
    @SerializedName("lng") val lng: Double = 0.0
)

data class PlaceOpeningHours(
    @SerializedName("open_now") val openNow: Boolean? = null
)

data class PlaceDetailsResponse(
    @SerializedName("result") val result: PlaceDetailsResult? = null,
    @SerializedName("status") val status: String = ""
)

data class PlaceDetailsResult(
    @SerializedName("name") val name: String = "",
    @SerializedName("formatted_phone_number") val formattedPhoneNumber: String? = null,
    @SerializedName("website") val website: String? = null,
    @SerializedName("opening_hours") val openingHours: PlaceOpeningHours? = null
)
