package il.deni.tracker.news

/** Where the banner goes. Pure so it can be unit tested without Android. */
object BannerGeometry {
    data class Box(val top: Float, val height: Float)

    fun box(imageHeight: Int, style: ImageStyle): Box {
        val h = imageHeight * style.heightPct.coerceIn(5, 30) / 100f
        return Box(if (style.position == BannerPosition.TOP) 0f else imageHeight - h, h)
    }

    /** Largest text size (<= [maxSize]) whose width fits [maxWidth], given a width-per-size-unit measure. */
    fun fitTextSize(maxSize: Float, maxWidth: Float, widthAtSize: (Float) -> Float): Float {
        var size = maxSize
        while (size > 8f && widthAtSize(size) > maxWidth) size -= 2f
        return size
    }
}
