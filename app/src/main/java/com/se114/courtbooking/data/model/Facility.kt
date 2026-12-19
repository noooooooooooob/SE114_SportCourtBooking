package com.se114.courtbooking.data.model

data class Facility(
    var id: String = "",
    val name: String = "",
    val address: String = "",
    val district: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val openTime: String = "",
    val closeTime: String = "",
    val minPrice: Double? = null,
    val ratingAvg: Double = 0.0,
    val ratingCount: Int = 0,
    val description: String = "",
    val images: List<String> = emptyList(),
    val amenities: List<String> = emptyList(),
    val status: String = "ACTIVE",
    val amenityImages: Map<String, List<String>> = emptyMap(),
    val discounts: Map<Int, Double> = emptyMap()
) {
    fun discountPercent(sessionCount: Int): Double =
        discounts.entries.filter { it.key > 0 && it.key <= sessionCount && it.value in 0.0..100.0 }
            .maxByOrNull { it.key }?.value ?: 0.0
    // Firestore stores amenities as a map of names to image URLs.
    // Older documents may contain a list and a separate amenityImages field.
    companion object {
        fun fromDocument(documentId: String, data: Map<String, Any>): Facility {
            fun strings(value: Any?): List<String> =
                (value as? List<*>)?.filterIsInstance<String>()?.filter { it.isNotBlank() }.orEmpty()
            fun imageMap(value: Any?): Map<String, List<String>> =
                (value as? Map<*, *>)?.entries?.mapNotNull { (key, images) ->
                    (key as? String)?.takeIf { it.isNotBlank() }?.let { it to strings(images) }
                }?.toMap().orEmpty()

            val rawAmenities = data["amenities"]
            val images = if (rawAmenities is Map<*, *>) imageMap(rawAmenities) else imageMap(data["amenityImages"])
            val discounts = (data["discounts"] as? Map<*, *>)?.entries?.mapNotNull { (key, value) ->
                val count = key?.toString()?.toIntOrNull() ?: return@mapNotNull null
                val percent = (value as? Number)?.toDouble() ?: return@mapNotNull null
                if (count > 0 && percent in 0.0..100.0) count to percent else null
            }?.toMap().orEmpty()
            return Facility(
                id = (data["id"] as? String)?.ifBlank { documentId } ?: documentId,
                name = data["name"] as? String ?: "",
                address = data["address"] as? String ?: "",
                district = data["district"] as? String ?: "",
                latitude = (data["latitude"] as? Number)?.toDouble() ?: 0.0,
                longitude = (data["longitude"] as? Number)?.toDouble() ?: 0.0,
                openTime = data["openTime"] as? String ?: "",
                closeTime = data["closeTime"] as? String ?: "",
                minPrice = (data["minPrice"] as? Number)?.toDouble(),
                ratingAvg = (data["ratingAvg"] as? Number)?.toDouble() ?: 0.0,
                ratingCount = (data["ratingCount"] as? Number)?.toInt() ?: 0,
                description = data["description"] as? String ?: "",
                images = strings(data["images"]),
                amenities = if (rawAmenities is Map<*, *>) images.keys.toList() else strings(rawAmenities),
                amenityImages = images,
                status = data["status"] as? String ?: "ACTIVE",
                discounts = discounts
            )
        }
    }

    fun toFirestore(): Map<String, Any?> = mapOf(
        "id" to id, "name" to name, "address" to address, "district" to district,
        "latitude" to latitude, "longitude" to longitude, "openTime" to openTime,
        "closeTime" to closeTime, "minPrice" to minPrice, "ratingAvg" to ratingAvg,
        "ratingCount" to ratingCount, "description" to description, "images" to images,
        "amenities" to amenities.associateWith { amenityImages[it].orEmpty() },
        "discounts" to discounts.mapKeys { it.key.toString() }, "status" to status
    )
}
