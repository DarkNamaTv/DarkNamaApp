package com.magickamy.liquid.data.model

/** Links for one quality in one season, ordered by episode (and source within an episode). */
data class EpisodeQualityLinks(val quality: String, val links: List<String>)
