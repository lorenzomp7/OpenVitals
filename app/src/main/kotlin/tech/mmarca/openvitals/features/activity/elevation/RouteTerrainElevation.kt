package tech.mmarca.openvitals.features.activity.elevation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.data.repository.PreferencesRepository
import tech.mmarca.openvitals.domain.model.ExerciseRoutePoint
import tech.mmarca.openvitals.features.activity.maps.MapboxTokenStore

/**
 * Where a session's height profile came from. [GPS_MAPBOX_FAILED]: Mapbox is signed in but its
 * terrain could not be read (offline, a refused tile), so the GPS drew it; the footnote says so.
 * [TERRAIN_LOADING]: the read has not ended yet. [TERRARIUM_MAPBOX_FAILED]: Mapbox is signed in
 * but did not answer, so the open model drew it alone.
 * [TERRARIUM_TERRAIN]: the open Terrarium model alone. [COMBINED_TERRAIN]: Mapbox and Terrarium
 * read side by side, each correcting the other ([reconcileTerrain]). [GPS_TERRAIN_FAILED]: no
 * terrain model could be read (no connection), so the GPS drew it.
 */
enum class RouteElevationSource {
    TERRAIN_TILES, MAPBOX_TERRAIN, TERRARIUM_TERRAIN, COMBINED_TERRAIN, GPS, GPS_MAPBOX_FAILED, GPS_TERRAIN_FAILED,

    /** The terrain is still being read: the GPS draws meanwhile, and the footnote says so. */
    TERRAIN_LOADING,

    /** Mapbox is signed in but its tiles did not come this time; the Terrarium model drew it. */
    TERRARIUM_MAPBOX_FAILED,
}

/**
 * A route's height profile from a terrain model rather than the GPS. A watch's GPS
 * altitude drifts tens of metres over a ride (one dropped 25 m over a flat hour), so its own
 * app shows a calibrated height and the raw one disagrees with it. The terrain comes from the
 * imported elevation tiles when they cover the route, else from Mapbox's terrain tiles when
 * Mapbox is signed in: requested by tile, as the map's own tiles are, never with the route.
 */
@Singleton
class RouteTerrainElevation @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tiles: ElevationTileRepository,
    private val preferences: PreferencesRepository,
    private val dispatchers: DispatcherProvider,
) {
    private val cache = File(context.cacheDir, "terrain-dem")

    /**
     * The altitude at each point, or null when no terrain covers the whole route: then the
     * source says whether Mapbox was signed in and failed, so the footnote can tell.
     *
     * Two terrain models are read side by side when they can be: Mapbox's (when signed in)
     * and the open Terrarium model (AWS Open Data, no account). Where they agree their mean is
     * drawn; where one leaps away from the other (a bridge, a building, a hole in a model) the
     * one that keeps to the route's run is kept. Either alone still beats the GPS.
     */
    suspend fun altitudes(points: List<ExerciseRoutePoint>): Pair<RouteElevationSource, List<Double>?> =
        withContext(dispatchers.io) {
            if (points.isEmpty()) return@withContext RouteElevationSource.GPS to null
            if (preferences.elevationCorrectionEnabled && tiles.hasTiles) {
                val dem = points.map { tiles.elevationAt(it.latitude, it.longitude) }
                if (dem.all { it != null }) {
                    return@withContext RouteElevationSource.TERRAIN_TILES to smoothTerrainAlong(dem.map { it!! }, alongTrackMeters(points))
                }
            }
            val token = MapboxTokenStore.read(context).takeIf { it.isNotBlank() }
            val (mapbox, terrarium) = coroutineScope {
                val mapboxRead = async {
                    token?.let { runCatching { providerHeights(points, TerrainProvider.mapbox(it)) }.getOrNull() }
                }
                val terrariumRead = async { runCatching { providerHeights(points, TerrainProvider.Terrarium) }.getOrNull() }
                mapboxRead.await() to terrariumRead.await()
            }
            val along = alongTrackMeters(points)
            when {
                mapbox != null && terrarium != null ->
                    RouteElevationSource.COMBINED_TERRAIN to smoothTerrainAlong(reconcileTerrain(mapbox, terrarium), along)
                mapbox != null -> RouteElevationSource.MAPBOX_TERRAIN to smoothTerrainAlong(fillGaps(mapbox), along)
                // The open model is coarser (thirty-metre cells in much of the world): a wider
                // smoothing keeps its cell steps out of the profile.
                terrarium != null -> (if (token != null) RouteElevationSource.TERRARIUM_MAPBOX_FAILED else RouteElevationSource.TERRARIUM_TERRAIN) to
                    smoothTerrainAlong(fillGaps(terrarium), along, CoarseModelRadiusMeters)
                token != null -> RouteElevationSource.GPS_MAPBOX_FAILED to null
                else -> RouteElevationSource.GPS_TERRAIN_FAILED to null
            }
        }

    /** Each point's height from [provider], null where its tile did not come; null when too few did. */
    private suspend fun providerHeights(points: List<ExerciseRoutePoint>, provider: TerrainProvider): List<Double?>? {
        // A long ride crosses more tiles than is reasonable at the finest zoom; a coarser
        // one still beats the GPS, so step out until the route fits rather than giving up.
        val (zoom, positions) = (TileZoom downTo MinTileZoom).asSequence()
            .map { z -> z to points.map { tilePosition(it.latitude, it.longitude, z) } }
            .firstOrNull { (_, positions) -> positions.flatMap { it.neighbours() }.distinct().size <= MaxTiles }
            ?: return null
        val keys = positions.flatMap { it.neighbours() }.distinct()
        // Each tile is read for the few pixels the route needs and let go at once: holding
        // every decoded tile of both models at the same time can need far more memory than
        // a phone gives one app.
        val corners = ConcurrentHashMap<Pair<Int, Int>, Double>()
        val read = ConcurrentHashMap.newKeySet<TileKey>()
        fun readTile(key: TileKey, fetch: (TileKey) -> Bitmap?): Boolean {
            val bitmap = fetch(key) ?: return false
            try {
                readCorners(key, zoom, positions, bitmap, provider, corners)
                read += key
            } finally {
                bitmap.recycle()
            }
            return true
        }
        // A few at a time; more at once on a slow connection ran each past its timeout.
        val gate = kotlinx.coroutines.sync.Semaphore(ParallelTiles)
        coroutineScope {
            keys.map { key -> async { gate.withPermit { readTile(key) { tile(it, provider) } } } }.awaitAll()
        }
        // Whatever did not come gets one more, quieter try, one tile at a time; the first
        // that fails again ends it, since the connection is then most likely gone.
        for (key in keys.filterNot { it in read }) {
            if (!readTile(key) { runCatching { fetchTile(it, provider) }.getOrNull() }) break
        }
        // One tile that will not come is no reason to drop the others: the points on it are
        // filled between their neighbours, as long as most of the route was read.
        val heights = positions.mapIndexed { index, position ->
            val (fx, fy) = position.cornerFractions(tileSize[provider.cacheName] ?: return null)
            bilinearFromCorners(fx, fy, List(4) { corner -> corners[index to corner] })
                ?.takeIf { it > LowestLandMeters }
        }
        if (heights.count { it != null } < heights.size * MinCoveredShare) return null
        return heights
    }

    /** The tile width each provider serves, learnt from its first decoded tile. */
    private val tileSize = ConcurrentHashMap<String, Int>()

    /**
     * The heights of the four pixels around every point that fall in [key]'s tile, into
     * [corners] keyed by point and corner (top left, top right, bottom left, bottom right).
     * Pixel centres sit at half a pixel; the world's pixel grid lets a corner across a tile
     * edge be read from the next tile, not the nearest pixel of this one.
     */
    private fun readCorners(
        key: TileKey,
        zoom: Int,
        positions: List<TilePosition>,
        bitmap: Bitmap,
        provider: TerrainProvider,
        corners: MutableMap<Pair<Int, Int>, Double>,
    ) {
        val size = bitmap.width
        tileSize[provider.cacheName] = size
        val tiles = 1 shl zoom
        positions.forEachIndexed { index, position ->
            val (x0, y0) = position.cornerOrigin(size)
            for (corner in 0 until 4) {
                val px = x0 + corner % 2
                val py = y0 + corner / 2
                val tx = Math.floorDiv(px, size)
                val ty = Math.floorDiv(py, size)
                if (tx !in 0 until tiles || ty !in 0 until tiles) continue
                if (tx != key.x || ty != key.y) continue
                corners[index to corner] = provider.decode(bitmap.getPixel(px - tx * size, py - ty * size))
            }
        }
    }

    private fun tile(key: TileKey, provider: TerrainProvider): Bitmap? {
        // One retry: a dropped connection is not a reason to draw the drifting GPS.
        repeat(2) { attempt ->
            runCatching { fetchTile(key, provider) }.getOrNull()?.let { return it }
            if (attempt == 0) Thread.sleep(RetryDelayMillis)
        }
        return null
    }

    private fun fetchTile(key: TileKey, provider: TerrainProvider): Bitmap? {
        val file = File(cache, "${provider.cacheName}/${key.z}/${key.x}/${key.y}.png")
        if (!file.isFile) {
            val connection = URL(provider.url(key.z, key.x, key.y)).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TimeoutMillis
                connection.readTimeout = TimeoutMillis
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
                file.parentFile?.mkdirs()
                val partial = File(file.path + ".part")
                connection.inputStream.use { input -> partial.outputStream().use { input.copyTo(it) } }
                if (!partial.renameTo(file)) return null
            } finally {
                connection.disconnect()
            }
        }
        // The colours are numbers: no premultiplying and no colour-space conversion.
        val bitmap = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inPremultiplied = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPreferredColorSpace = android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
            },
        )
        if (bitmap == null) file.delete()
        return bitmap
    }

    /** A terrain model served as RGB-encoded PNG tiles in the Web Mercator grid. */
    private class TerrainProvider(
        val cacheName: String,
        val url: (z: Int, x: Int, y: Int) -> String,
        val decode: (pixel: Int) -> Double,
    ) {
        companion object {
            /** Mapbox Terrain-DEM v1: height = -10000 + (R * 65536 + G * 256 + B) * 0.1. */
            fun mapbox(token: String) = TerrainProvider(
                cacheName = "mapbox",
                url = { z, x, y -> "https://api.mapbox.com/v4/mapbox.mapbox-terrain-dem-v1/$z/$x/$y.pngraw?access_token=$token" },
                decode = { pixel -> terrainHeightMapbox(pixel) },
            )

            /**
             * The Terrarium tiles of the AWS Open Data terrain set (SRTM, EU-DEM and national
             * models merged by Mapzen): free, no account, requested by tile like Mapbox's.
             * height = R * 256 + G + B / 256 - 32768.
             */
            val Terrarium = TerrainProvider(
                cacheName = "terrarium",
                url = { z, x, y -> "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$z/$x/$y.png" },
                decode = { pixel -> terrainHeightTerrarium(pixel) },
            )
        }
    }

    private data class TileKey(val z: Int, val x: Int, val y: Int)

    private data class TilePosition(val key: TileKey, val x: Double, val y: Double) {
        /** The world pixel of the top-left of the four around this point, in tiles [size] wide. */
        fun cornerOrigin(size: Int): Pair<Int, Int> {
            val worldX = (key.x + x) * size - 0.5
            val worldY = (key.y + y) * size - 0.5
            return floor(worldX).toInt() to floor(worldY).toInt()
        }

        /** How far the point lies between its four pixels, across and down. */
        fun cornerFractions(size: Int): Pair<Double, Double> {
            val worldX = (key.x + x) * size - 0.5
            val worldY = (key.y + y) * size - 0.5
            return worldX - floor(worldX) to worldY - floor(worldY)
        }

        /** The tile and the ones a bilinear read near its right and bottom edges reaches into. */
        fun neighbours(): List<TileKey> {
            val max = (1 shl key.z) - 1
            val nx = (key.x + 1).coerceAtMost(max)
            val ny = (key.y + 1).coerceAtMost(max)
            return listOf(key, key.copy(x = nx), key.copy(y = ny), key.copy(x = nx, y = ny)).distinct()
        }
    }

    /** Where a coordinate falls in the Web Mercator tile grid at [zoom], and within its tile. */
    private fun tilePosition(latitude: Double, longitude: Double, zoom: Int): TilePosition {
        val scale = (1 shl zoom).toDouble()
        val worldX = (longitude + 180.0) / 360.0 * scale
        val radians = latitude * PI / 180.0
        val worldY = (1.0 - ln(tan(radians) + 1.0 / kotlin.math.cos(radians)) / PI) / 2.0 * scale
        val tileX = floor(worldX)
        val tileY = floor(worldY)
        return TilePosition(TileKey(zoom, tileX.toInt(), tileY.toInt()), worldX - tileX, worldY - tileY)
    }

    private companion object {
        /** About ten metres a pixel: the model's own resolution. */
        const val TileZoom = 14
        /** The coarsest zoom tried: about eighty metres a pixel, still finer than a GPS drift. */
        const val MinTileZoom = 11
        /** A long day's ride crosses a few dozen at the finest zoom; more steps out a zoom. */
        const val MaxTiles = 120
        const val TimeoutMillis = 15_000
        /** Tiles downloaded at once from one provider. */
        const val ParallelTiles = 3
        const val RetryDelayMillis = 500L
        /** The share of the route whose own tile must have been read. */
        const val MinCoveredShare = 0.8
        /** Below the Dead Sea shore: a model's no-data pixel, not ground. */
        const val LowestLandMeters = -450.0
    }
}

/**
 * A light running mean over the terrain heights. The model's own grid and the GPS track's
 * wander across it leave a metre or two of jitter that the chart drew as noise.
 */
internal fun smoothTerrain(heights: List<Double>, window: Int = 5): List<Double> {
    if (heights.size <= 2 || window <= 1) return heights
    val half = window / 2
    return heights.indices.map { index ->
        val from = (index - half).coerceAtLeast(0)
        val to = (index + half).coerceAtMost(heights.lastIndex)
        var sum = 0.0
        for (i in from..to) sum += heights[i]
        sum / (to - from + 1)
    }
}

/** How far along the route each point lies, from its start. */
internal fun alongTrackMeters(points: List<ExerciseRoutePoint>): List<Double> {
    var total = 0.0
    return points.mapIndexed { index, point ->
        if (index > 0) {
            val previous = points[index - 1]
            total += tech.mmarca.openvitals.core.geo.haversineMeters(
                previous.latitude, previous.longitude, point.latitude, point.longitude,
            )
        }
        total
    }
}

/** The smoothing radius for Mapbox, the imported tiles or both models together. */
internal const val FineModelRadiusMeters = 40.0

/** The smoothing radius for the open Terrarium model alone, whose cells are coarser. */
internal const val CoarseModelRadiusMeters = 90.0

/**
 * The heights smoothed by distance along the route, not by point count: a bell-shaped mean
 * over [radiusMeters] either side. A count-based window was a few metres at a walk and far
 * too short to take out a model's cell steps, which drew the profile as a staircase.
 */
internal fun smoothTerrainAlong(
    heights: List<Double>,
    alongMeters: List<Double>,
    radiusMeters: Double = FineModelRadiusMeters,
): List<Double> {
    if (heights.size <= 2 || alongMeters.size != heights.size || radiusMeters <= 0.0) return smoothTerrain(heights)
    val sigma = radiusMeters / 2.0
    var from = 0
    var to = 0
    return heights.indices.map { index ->
        val at = alongMeters[index]
        while (alongMeters[from] < at - radiusMeters) from++
        while (to + 1 < heights.size && alongMeters[to + 1] <= at + radiusMeters) to++
        var weighted = 0.0
        var weights = 0.0
        for (i in from..to) {
            val offset = (alongMeters[i] - at) / sigma
            val weight = kotlin.math.exp(-0.5 * offset * offset)
            weighted += heights[i] * weight
            weights += weight
        }
        if (weights > 0.0) weighted / weights else heights[index]
    }
}

/** The heights a missing tile left out, drawn straight between the ones either side. */
internal fun fillGaps(heights: List<Double?>): List<Double> {
    val known = heights.indices.filter { heights[it] != null }
    if (known.isEmpty()) return emptyList()
    return heights.indices.map { index ->
        heights[index] ?: run {
            val insertion = -known.binarySearch(index) - 1
            val before = known.getOrNull(insertion - 1)
            val after = known.getOrNull(insertion)
            when {
                before == null -> heights[after!!]!!
                after == null -> heights[before]!!
                else -> heights[before]!! + (heights[after]!! - heights[before]!!) * (index - before) / (after - before)
            }
        }
    }
}

internal fun terrainHeightMapbox(pixel: Int): Double {
    val red = (pixel shr 16) and 0xFF
    val green = (pixel shr 8) and 0xFF
    val blue = pixel and 0xFF
    return -10_000.0 + (red * 65_536 + green * 256 + blue) * 0.1
}

internal fun terrainHeightTerrarium(pixel: Int): Double {
    val red = (pixel shr 16) and 0xFF
    val green = (pixel shr 8) and 0xFF
    val blue = pixel and 0xFF
    return red * 256.0 + green + blue / 256.0 - 32_768.0
}

/** Two models closer than this read the same ground; their mean is drawn. */
internal const val TerrainAgreementMeters = 8.0

/**
 * One profile from two terrain models read at the same points. Where they agree, their
 * mean. Where they disagree, one has hit something that is not the route's ground (a bridge
 * deck, a roof, a model's hole), so the one nearer the height just drawn is kept; before any
 * height is drawn, the nearer to the first place they agree. Where one is missing, the other.
 */
internal fun reconcileTerrain(
    first: List<Double?>,
    second: List<Double?>,
    agreementMeters: Double = TerrainAgreementMeters,
): List<Double> {
    val size = minOf(first.size, second.size)
    fun agreed(index: Int): Double? {
        val a = first[index] ?: return null
        val b = second[index] ?: return null
        return if (kotlin.math.abs(a - b) <= agreementMeters) (a + b) / 2.0 else null
    }
    val firstAgreement = (0 until size).firstNotNullOfOrNull { agreed(it) }
    var previous: Double? = null
    val heights = (0 until size).map { index ->
        val a = first[index]
        val b = second[index]
        val height = when {
            a != null && b != null -> agreed(index) ?: run {
                val reference = previous ?: firstAgreement
                when {
                    reference == null -> (a + b) / 2.0
                    kotlin.math.abs(a - reference) <= kotlin.math.abs(b - reference) -> a
                    else -> b
                }
            }
            else -> a ?: b
        }
        if (height != null) previous = height
        height
    }
    return fillGaps(heights)
}

/**
 * The height between four pixels (top left, top right, bottom left, bottom right) at
 * [fx], [fy] across and down. A pixel a missing tile left out is skipped and the others
 * weighted again; null when none came.
 */
internal fun bilinearFromCorners(fx: Double, fy: Double, corners: List<Double?>): Double? {
    val weights = listOf((1 - fx) * (1 - fy), fx * (1 - fy), (1 - fx) * fy, fx * fy)
    var total = 0.0
    var weight = 0.0
    corners.forEachIndexed { index, value ->
        if (value != null) {
            total += value * weights[index]
            weight += weights[index]
        }
    }
    return if (weight > 1e-9) total / weight else corners.firstOrNull { it != null }
}
