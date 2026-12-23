package com.magickamy.liquid.data.repository

import android.util.Log
import com.magickamy.liquid.BuildConfig
import com.magickamy.liquid.data.model.Movie
import com.magickamy.liquid.data.model.Poster
import com.magickamy.liquid.utils.containsPersian

/** One permanent rule for promotional *movie* entries in API-loaded lists. */
fun isPromotional(movie: Movie): Boolean = movie.title.containsPersian()

/** Country and search feeds also contain series: never suppress those here. */
fun isPromotional(poster: Poster): Boolean = poster.isMovie() && poster.title.containsPersian()

internal fun logSkippedPromotionalTitle(title: String) {
    if (BuildConfig.DEBUG) Log.d("AdFilter", "Skipping '$title': movie title contains Persian characters")
}
