package com.example.floravault.data.remote

import com.google.gson.annotations.SerializedName
import java.io.Serializable

data class PlantNetResponse(
    @SerializedName("results") val results: List<PlantResult> = emptyList()
) : Serializable

data class PlantResult(
    @SerializedName("score") val score: Double = 0.0,
    @SerializedName("species") val species: PlantSpecies = PlantSpecies()
) : Serializable

data class PlantSpecies(
    @SerializedName("scientificNameWithoutAuthor") val scientificName: String = "",
    @SerializedName("commonNames") val commonNames: List<String> = emptyList(),
    @SerializedName("family") val family: TaxonName = TaxonName(),
    @SerializedName("genus") val genus: TaxonName = TaxonName()
) : Serializable

data class TaxonName(
    @SerializedName("scientificNameWithoutAuthor") val name: String = ""
) : Serializable