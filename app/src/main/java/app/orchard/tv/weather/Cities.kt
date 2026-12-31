package app.orchard.tv.weather

import android.content.Context
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * China's cities and counties by their Chinese names (assets/cities-cn.tsv, from GeoNames via
 * tools/make-cities.py). Open-Meteo's geocoder knows few Chinese names: 商丘 and 泉州 found nothing,
 * and 安庆 found a village in Jiangsu instead of the city in Anhui (issue #187).
 */
object Cities {
    /** Prefer population, then an administrative seat. Keep provider order on ties. */
    fun geocoded(results: org.json.JSONArray?, fallback: String): Triple<Double, Double, String>? {
        var best: Triple<Double, Double, String>? = null
        var bestPopulation = -1L
        var bestSeat = false
        for (i in 0 until (results?.length() ?: 0)) {
            val place = results?.optJSONObject(i) ?: continue
            val lat = place.optDouble("latitude")
            val lon = place.optDouble("longitude")
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
            val population = place.optLong("population").coerceAtLeast(0L)
            val code = place.optString("feature_code")
            val seat = code.startsWith("PPLA") || code == "PPLC"
            if (population > bestPopulation || (population == bestPopulation && seat && !bestSeat)) {
                best = Triple(lat, lon, place.optString("name").ifBlank { fallback })
                bestPopulation = population
                bestSeat = seat
            }
        }
        return best
    }

    class City(val name: String, val aliases: List<String>, val province: String, val lat: Double, val lon: Double, val rank: Int, val ascii: String)

    @Volatile private var all: List<City>? = null

    /** Off the main thread: the first call reads the asset. */
    fun load(context: Context): List<City> = all ?: synchronized(this) {
        all ?: context.assets.open("cities-cn.tsv").bufferedReader().useLines { lines ->
            lines.filter { !it.startsWith("#") && it.isNotBlank() }.mapNotNull { line ->
                val c = line.split('\t')
                if (c.size < 7 || c[0].isBlank()) return@mapNotNull null
                val lat = c[3].toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return@mapNotNull null
                val lon = c[4].toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return@mapNotNull null
                City(c[0], c[1].split(',').filter { it.isNotEmpty() }, c[2], lat, lon, c[5].toIntOrNull() ?: return@mapNotNull null, c[6])
            }.toList()
        }.also { all = it }
    }

    /**
     * The place typed on the phone page: "商丘", "商丘市", or with its province, "河南商丘" or "北京朝阳"
     * for one of several of that name. Of several, a city before a county; the table is in that order.
     */
    fun find(context: Context, typed: String): City? {
        val q = typed.filterNot { it.isWhitespace() }.removePrefix("中国")
        if (q.isEmpty() || q.any { it.code < 0x4e00 || it.code > 0x9fff }) return null
        val cities = load(context)
        val name = short(q)
        // 市 may belong to the name itself (山东省市北区), or to a municipality (北京市朝阳区).
        fun inProvince(city: City, alias: Boolean): Boolean {
            if (city.province.isEmpty() || !q.startsWith(city.province)) return false
            val rest = q.removePrefix(city.province)
            val district = short(regionPrefix.replaceFirst(rest, ""))
            val direct = if (alias) district in city.aliases else district == city.name
            if (direct || !rest.startsWith("市")) return direct
            val withoutCity = short(rest.substring(1))
            return if (alias) withoutCity in city.aliases else withoutCity == city.name
        }

        return cities.firstOrNull { it.name == name }
            ?: cities.firstOrNull { inProvince(it, false) }
            ?: cities.firstOrNull { name in it.aliases }
            ?: cities.firstOrNull { inProvince(it, true) }
    }

    /** The listed place called [name] nearest to a point, if one is within [km]. */
    fun near(context: Context, name: String, lat: Double, lon: Double, km: Double, ascii: Boolean = false): City? {
        val query = if (ascii) name else short(name)
        var best: City? = null
        var nearest = km
        for (city in load(context)) {
            if (if (ascii) !city.ascii.equals(query, ignoreCase = true) else city.name != query) continue
            val distance = distanceKm(city.lat, city.lon, lat, lon)
            if (distance <= km && (best == null || distance < nearest)) {
                best = city
                nearest = distance
            }
        }
        return best
    }

    /**
     * The most important listed place within [km] of a point (a province seat before a prefecture,
     * before a county), the nearest of those; null if none is that close.
     */
    fun mainNear(context: Context, lat: Double, lon: Double, km: Double): City? =
        load(context)
            .map { it to distanceKm(it.lat, it.lon, lat, lon) }
            .filter { it.second <= km }
            .minWithOrNull(compareBy<Pair<City, Double>>({ it.first.rank }, { it.second }))
            ?.first

    /** Same suffixes tools/make-cities.py takes off. */
    private val regionPrefix = Regex("^(省|壮族自治区|回族自治区|维吾尔自治区|自治区)")
    private val suffix = Regex("(壮族自治区|回族自治区|维吾尔自治区|特别行政区|自治区|自治州|自治县|地区|新区|省|市|县|区|盟|旗)$")

    private fun short(name: String): String = suffix.replace(name, "").takeIf { it.length >= 2 } ?: name

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val x = (lon2 - lon1) * cos(Math.toRadians((lat1 + lat2) / 2))
        val y = lat2 - lat1
        return sqrt(x * x + y * y) * 111.2
    }
}
