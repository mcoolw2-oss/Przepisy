package pl.przepisy.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.coroutineContext

private const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
internal const val MAX_WEB_PHOTOS = 4

internal fun recipeImageValues(node: Any?, depth: Int = 0): List<String> {
    if (depth > 8) return emptyList()
    return when (node) {
        is String -> listOf(node)
        is JSONArray -> (0 until node.length()).flatMap { recipeImageValues(node.opt(it), depth + 1) }
        is JSONObject -> listOf("contentUrl", "url", "@id").flatMap { recipeImageValues(node.opt(it), depth + 1) }
        else -> emptyList()
    }
}

internal fun resolveRecipeImage(source: String, raw: String): String? {
    val value = raw.trim()
    if (value.isBlank() || value.startsWith("data:", true) || value.startsWith("blob:", true) ||
        value.startsWith("#") || value.startsWith("javascript:", true)) return null
    return runCatching {
        val url = URL(URL(source), value)
        if (url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null) url.toExternalForm() else null
    }.getOrNull()
}

private fun jsonRecipeImages(value: Any?, depth: Int = 0): List<String> {
    if (depth > 25) return emptyList()
    return when (value) {
        is JSONObject -> {
            val type = value.opt("@type")
            val types = when (type) {
                is JSONArray -> (0 until type.length()).map { type.optString(it) }
                is String -> listOf(type)
                else -> emptyList()
            }
            if (types.any { it.substringAfterLast('/').substringAfterLast('#').substringAfterLast(':').equals("Recipe", true) })
                recipeImageValues(value.opt("image"))
            else value.keys().asSequence().flatMap { jsonRecipeImages(value.opt(it), depth + 1).asSequence() }.toList()
        }
        is JSONArray -> (0 until value.length()).flatMap { jsonRecipeImages(value.opt(it), depth + 1) }
        else -> emptyList()
    }
}

private fun imageFromSet(srcset: String): String? = srcset.split(",").mapNotNull {
    val words = it.trim().split(Regex("\\s+"))
    val url = words.firstOrNull()?.takeIf { w -> w.isNotBlank() } ?: return@mapNotNull null
    val descriptor = words.getOrNull(1).orEmpty()
    val size = when {
        descriptor.endsWith("w") -> descriptor.dropLast(1).toFloatOrNull() ?: 0f
        descriptor.endsWith("x") -> (descriptor.dropLast(1).toFloatOrNull() ?: 0f) * 400f
        else -> 0f
    }
    url to size
}.filter { it.second == 0f || it.second >= 280f }.minByOrNull {
    if (it.second in 500f..950f) 0f else kotlin.math.abs(it.second - 700f)
}?.first

private fun candidateImage(img: Element): String? {
    val set = listOf("data-srcset", "data-lazy-srcset", "srcset").firstNotNullOfOrNull {
        imageFromSet(img.attr(it))
    }
    return set ?: listOf("data-src", "data-lazy-src", "data-original", "data-original-src", "src", "content", "href")
        .map { img.attr(it) }.firstOrNull { it.isNotBlank() && !it.startsWith("data:", true) }
}

/** Priority: actual Recipe image metadata, social preview, then images in the recipe/article body. */
internal fun collectRecipeImageUrls(html: String, source: String, title: String): List<String> {
    val doc = Jsoup.parse(html, source)
    val raw = mutableListOf<String>()
    doc.select("script[type='application/ld+json']").take(30).forEach { script ->
        val json = runCatching { JSONTokener(script.data().trim().removePrefix("<!--").removeSuffix("-->")).nextValue() }.getOrNull()
        raw.addAll(jsonRecipeImages(json))
    }
    raw.addAll(doc.select("meta[property=og:image:secure_url], meta[property=og:image], meta[name=twitter:image], link[rel=image_src]")
        .map { it.attr("content").ifBlank { it.attr("href") } })
    val bad = Regex("logo|avatar|author|ads?[-_]|advert|banner|cookie|sprite|social|icon|pixel|tracking|related|comment|placeholder|newsletter|gravatar", RegexOption.IGNORE_CASE)
    fun allowed(img: Element): Boolean {
        val attrs = img.className() + " " + img.id() + " " + img.attr("alt")
        // A linked preview of a different recipe is not a photo of this recipe.
        val articleLink = img.parents().firstOrNull { it.tagName() == "a" }?.attr("href")
        val link = articleLink?.let { resolveRecipeImage(source, it) }?.let { URL(it) }
        val origin = URL(source)
        if (link != null && link.host.equals(origin.host, true) &&
            link.path.trimEnd('/') != origin.path.trimEnd('/') &&
            !Regex("""\.(jpe?g|png|webp|avif|gif)$""", RegexOption.IGNORE_CASE).containsMatchIn(link.path)) return false
        if (bad.containsMatchIn(attrs)) return false
        if (img.parents().any { p -> p.tagName() in listOf("nav", "aside", "footer", "header", "form") || bad.containsMatchIn(p.className() + " " + p.id()) }) return false
        val w = img.attr("width").toIntOrNull()
        val h = img.attr("height").toIntOrNull()
        if (w != null && w in 1..159 || h != null && h in 1..159) return false
        return true
    }
    // Prefer pictures with explicit image metadata or in the article. Don't harvest whole-page logos.
    val scoped = doc.select("[itemtype*=Recipe] img, [itemprop=image], .wprm-recipe-image img, .recipe-image img, .entry-content img, .post-content img, article img, main img")
        .toList().filter(::allowed)
    val titleTokens = title.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 5 }.take(8)
    raw.addAll(scoped.sortedByDescending { img ->
        val alt = img.attr("alt").lowercase()
        titleTokens.count { alt.contains(it) } * 10 + (if (img.hasAttr("itemprop")) 20 else 0)
    }.mapNotNull(::candidateImage))
    return raw.asSequence().mapNotNull { resolveRecipeImage(source, it) }
        .filterNot { url -> bad.containsMatchIn(URL(url).path) || URL(url).path.endsWith(".svg", true) }
        .distinct().take(12).toList()
}

private fun downloadPhoto(urlString: String, referer: String, target: File) {
    var url = URL(urlString)
    repeat(5) {
        require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null)
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            connection.setRequestProperty("Accept", "image/jpeg,image/webp,image/png,image/*;q=0.8")
            val origin = URL(referer)
            connection.setRequestProperty("Referer", if (origin.host.equals(url.host, true)) referer else "${origin.protocol}://${origin.host}/")
            val status = connection.responseCode
            if (status in setOf(301, 302, 303, 307, 308)) {
                url = URL(url, connection.getHeaderField("Location") ?: error("Brak adresu przekierowania."))
            } else {
                require(status in 200..299) { "HTTP $status" }
                require(connection.contentLengthLong <= MAX_IMAGE_BYTES) { "Fotografia jest zbyt duża." }
                connection.inputStream.use { input ->
                    target.outputStream().use { out ->
                        val buffer = ByteArray(8192)
                        var count = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            count += n
                            require(count <= MAX_IMAGE_BYTES) { "Fotografia jest zbyt duża." }
                            out.write(buffer, 0, n)
                        }
                    }
                }
                return
            }
        } finally { connection.disconnect() }
    }
    error("Za dużo przekierowań fotografii.")
}

private fun fingerprint(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
    "%02x".format(it.toInt() and 255)
}

/** Caller owns created paths, including on cancellation, until handing them to the editor. */
internal suspend fun importWebPhotos(
    context: Context, recipe: WebRecipe, existing: List<String>, created: MutableList<String>
): Int = withContext(Dispatchers.IO) {
    val seen = existing.mapNotNull { path -> runCatching {
        val file = File(path)
        if (file.isFile) fingerprint(PhotoNormalizer.normalize(file)) else null
    }.getOrNull() }.toMutableSet()
    val folder = File(context.filesDir, "recipe_photos").apply { mkdirs() }
    var failed = 0
    for (url in recipe.imageUrls.distinct().take(8)) {
        coroutineContext.ensureActive()
        if (created.size >= MAX_WEB_PHOTOS) break
        val temporary = File.createTempFile("web_photo_", ".tmp", context.cacheDir)
        try {
            downloadPhoto(url, recipe.source, temporary)
            coroutineContext.ensureActive()
            val normalized = PhotoNormalizer.normalize(temporary)
            if (seen.add(fingerprint(normalized))) {
                val photo = File(folder, "${UUID.randomUUID()}.jpg")
                created.add(photo.absolutePath)
                photo.writeBytes(normalized)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            // A missing or blocked image must never discard successfully recognized recipe data.
            failed++
            created.lastOrNull()?.let { file ->
                if (!File(file).isFile || File(file).length() != PhotoNormalizer.BYTES.toLong()) {
                    File(file).delete()
                    created.remove(file)
                }
            }
        } finally { temporary.delete() }
    }
    failed
}
