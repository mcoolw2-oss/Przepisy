package pl.przepisy.app

import android.content.Context
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset

internal data class WebRecipe(
    val title: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val source: String,
    val detection: String = "Dane strukturalne",
    val variantLabel: String = "",
    val variants: List<WebRecipe> = emptyList(),
    val imageUrls: List<String> = emptyList()
)

private const val MAX_PAGE_BYTES = 8 * 1024 * 1024

/**
 * Reads the public Schema.org Recipe data embedded by many recipe sites.
 * No external AI service, API key, account or WebView/JavaScript is required.
 */
internal suspend fun fetchWebRecipe(context: Context, input: String, includeImages: Boolean = true): WebRecipe {
    val normalized = input.trim().let { if (it.contains("://")) it else "https://$it" }
    val startUrl = try { URL(normalized) } catch (_: Exception) {
        throw IllegalArgumentException("Wklej prawidłowy adres strony z przepisem.")
    }
    require(startUrl.protocol == "https" && startUrl.host.isNotBlank() && startUrl.userInfo == null) {
        "Wklej bezpieczny adres HTTPS strony z przepisem."
    }
    val page = withContext(Dispatchers.IO) { downloadPage(startUrl) }
    val first = withContext(Dispatchers.IO) { parseWebRecipe(page.first, page.second) }
    val firstComplete = first != null && first.ingredients.isNotEmpty() && first.steps.isNotEmpty()
    if (first != null && firstComplete && (!includeImages || first.imageUrls.isNotEmpty())) return first
    // A standard WebView renders pages that publish their recipe only after JavaScript loads it.
    val rendered = try { renderRecipePage(context, page.second) }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }
    val second = rendered?.let { result ->
        withContext(Dispatchers.IO) { parseWebRecipe(result.first, result.second) }
    }
    if (first != null && firstComplete) {
        // Keep the already recognized text and use the rendered page only to supplement image candidates.
        val visualOnly = rendered?.let { (html, url) ->
            withContext(Dispatchers.IO) { runCatching { collectRecipeImageUrls(html, url, first.title) }.getOrDefault(emptyList()) }
        }.orEmpty()
        val images = (first.imageUrls + second?.imageUrls.orEmpty() + visualOnly).distinct().take(12)
        return first.copy(imageUrls = images, variants = first.variants.map { variant ->
            variant.copy(imageUrls = (variant.imageUrls + images).distinct().take(12))
        })
    }
    return listOfNotNull(first, second).maxByOrNull {
        (if (it.title.isNotBlank()) 1 else 0) +
            (if (it.ingredients.isNotEmpty()) 100 else 0) + (if (it.steps.isNotEmpty()) 100 else 0) +
            (if (includeImages) it.imageUrls.size.coerceAtMost(12) else 0)
    } ?: throw IllegalArgumentException("Nie udało się rozpoznać składników ani przygotowania. Możesz wkleić tekst przepisu w formularzu.")
}

private fun downloadPage(initial: URL): Pair<String, String> {
    var url = initial
    repeat(6) {
        require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null) {
            "Strona przekierowała na niezabezpieczony adres."
        }
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/ld+json,application/json")
            connection.setRequestProperty("Accept-Language", "pl-PL,pl;q=0.9,en;q=0.8")
            val status = connection.responseCode
            if (status in setOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location") ?: error("Nieprawidłowe przekierowanie strony.")
                url = URL(url, location)
            } else {
                require(status in 200..299) { "Strona odmówiła dostępu lub jest niedostępna (HTTP $status)." }
                val bytes = connection.inputStream.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_PAGE_BYTES) { "Strona jest zbyt duża do automatycznego pobrania." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
                val charset = Regex("""(?i)charset\s*=\s*["']?([^\s;"']+)""")
                    .find(connection.contentType.orEmpty())?.groupValues?.get(1)
                    ?.let { runCatching { Charset.forName(it) }.getOrNull() }
                    ?: Charsets.UTF_8
                return bytes.toString(charset) to url.toExternalForm()
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Za dużo przekierowań strony.")
}

private val scriptPattern = Regex("""<script\b([^>]*)>(.*?)</script\s*>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val ldJsonType = Regex("""\btype\s*=\s*(?:"application/ld\+json(?:[^"]*)"|'application/ld\+json(?:[^']*)'|application/ld\+json(?=\s|$))""",
    RegexOption.IGNORE_CASE)

internal fun parseWebRecipe(html: String, source: String): WebRecipe? {
    val result = parseRecipeText(html, source) ?: return null
    val candidates = runCatching { collectRecipeImageUrls(html, source, result.title) }.getOrDefault(emptyList())
    fun enrich(recipe: WebRecipe): WebRecipe {
        val urls = (recipe.imageUrls + candidates).mapNotNull { resolveRecipeImage(source, it) }.distinct().take(12)
        return recipe.copy(imageUrls = urls, variants = recipe.variants.map { enrich(it) })
    }
    return enrich(result)
}

private fun parseRecipeText(html: String, source: String): WebRecipe? {
    // These sites often place the preparation directly after ingredient lists,
    // instead of publishing a separate "Przygotowanie" heading.
    val host = runCatching { URL(source).host.lowercase(Locale.ROOT) }.getOrDefault("")
    if (host == "mojewypieki.com" || host.endsWith(".mojewypieki.com") ||
        host == "slodkipomysl.pl" || host.endsWith(".slodkipomysl.pl")) {
        parseSequentialRecipe(html, source)?.let { return it }
    }
    val documents = mutableListOf<Any>()
    val trimmed = html.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
        runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()?.let(documents::add)
    }
    for (script in scriptPattern.findAll(html)) {
        if (!ldJsonType.containsMatchIn(script.groupValues[1])) continue
        val body = script.groupValues[2].trim().trimStart('\uFEFF').removePrefix("<!--").removeSuffix("-->").trim()
        runCatching { JSONTokener(body).nextValue() }.getOrNull()?.let(documents::add)
    }
    for (doc in documents) {
        val recipe = findCompleteRecipe(doc, source, 0)
        if (recipe != null) return recipe
    }
    return parseHtmlRecipe(html, source)
}

private fun findCompleteRecipe(node: Any?, source: String, depth: Int): WebRecipe? {
    if (depth > 40) return null
    when (node) {
        is JSONObject -> {
            if (hasType(node, "Recipe")) {
                val title = cleanText(node.opt("name") as? String ?: "")
                val ingredients = ingredientLines(node.opt("recipeIngredient") ?: node.opt("ingredients"))
                val steps = instructionLines(node.opt("recipeInstructions"), 0)
                if (title.isNotBlank() && ingredients.isNotEmpty() && steps.isNotEmpty()) {
                    return WebRecipe(title, ingredients, steps, source,
                        imageUrls = recipeImageValues(node.opt("image")))
                }
            }
            val keys = node.keys()
            while (keys.hasNext()) {
                findCompleteRecipe(node.opt(keys.next()), source, depth + 1)?.let { return it }
            }
        }
        is JSONArray -> {
            for (i in 0 until node.length()) {
                findCompleteRecipe(node.opt(i), source, depth + 1)?.let { return it }
            }
        }
    }
    return null
}

private fun hasType(node: JSONObject, expected: String): Boolean {
    fun matches(value: String) = value.trim().substringAfterLast('/').substringAfterLast('#')
        .substringAfterLast(':').equals(expected, ignoreCase = true)
    return when (val type = node.opt("@type")) {
        is String -> matches(type)
        is JSONArray -> (0 until type.length()).any { (type.opt(it) as? String)?.let(::matches) == true }
        else -> false
    }
}

private fun cleanText(raw: String): String = Jsoup.parseBodyFragment(raw).body().wholeText()
    .replace('\u00A0', ' ').trim()

private fun linesOf(raw: String): List<String> {
    val hasMarkup = Regex("""<[A-Za-z/][^>]*>""").containsMatchIn(raw)
    val lines = if (hasMarkup) {
        val body = Jsoup.parseBodyFragment(raw).body()
        val blocks = body.select("p,li").toList().filter { it.select("p,li").none { inner -> inner !== it } }
        if (blocks.isNotEmpty()) blocks.flatMap { it.wholeText().lines() } else cleanText(raw).lines()
    } else raw.lines().map { cleanText(it) }
    return lines.map { it.trim().trimStart('•', ' ').trim() }.filter { it.isNotBlank() }
}

private fun ingredientLines(node: Any?): List<String> = when (node) {
    is String -> linesOf(node)
    is JSONArray -> (0 until node.length()).flatMap { ingredientLines(node.opt(it)) }
    is JSONObject -> linesOf(node.opt("text") as? String ?: node.opt("name") as? String ?: "")
    else -> emptyList()
}

private fun instructionLines(node: Any?, depth: Int): List<String> {
    if (depth > 30) return emptyList()
    return when (node) {
        is String -> linesOf(node)
        is JSONArray -> (0 until node.length()).flatMap { instructionLines(node.opt(it), depth + 1) }
        is JSONObject -> {
            // HowToSection / ItemList / ListItem can nest HowToStep records.
            val nested = node.opt("itemListElement") ?: node.opt("steps") ?: node.opt("item")
            val children = instructionLines(nested, depth + 1)
            if (children.isNotEmpty()) children
            else {
                val text = node.opt("text") as? String
                    ?: (node.opt("name") as? String)?.takeUnless { hasType(node, "HowToSection") }
                    ?: ""
                linesOf(text)
            }
        }
        else -> emptyList()
    }
}

private fun normalizedText(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace('ł', 'l').trim()

private fun headingKind(text: String): Int {
    val v = normalizedText(text).trim(':', ' ', '.', '-')
    if (v.length > 100) return 0
    return when {
        Regex("""^(skladniki|lista skladnikow|potrzebne skladniki|co potrzebujemy|ingredients|ingredient list)(?:\s*[:(].*|\s+na\b.*|\s+do\b.*|\s+potrzebne\b.*)?$""").matches(v) -> 1
        Regex("""^(przygotowanie|sposob przygotowania|wykonanie|instrukcja|instrukcje|instructions|directions|method|krok po kroku|jak (?:zrobic|przygotowac|ugotowac|upiec).*)(?:\s*[:(].*|\s+przepisu)?$""").matches(v) -> 2
        Regex("""^(komentarze|comments|opinie|wartosci odzywcze|nutrition|powiazane przepisy|zobacz tez|inne przepisy|polecane przepisy|podobne przepisy|reklama|udostepnij|zapisz przepis|ocena|ocen przepis).*""").matches(v) -> 3
        else -> 0
    }
}

private fun visibleText(e: Element): String = e.wholeText().replace('\u00a0', ' ').trim()

private fun meaningful(line: String): Boolean {
    val t = normalizedText(line)
    return t.length >= 2 && headingKind(line) == 0 &&
        !Regex("""^(drukuj|print|zapisz|udostepnij|kliknij|reklama|czytaj wiecej|krok\s*\d+\s*[:.]?$)""").containsMatchIn(t) &&
        !Regex("""^[\d\s.,:;()]+$""").matches(t)
}

private fun blockLines(e: Element): List<String> {
    val leaves = e.select("li, p, dd").toList().filter { node -> node.select("li, p, dd").none { it !== node } }
    val raw = if (leaves.isNotEmpty()) leaves.flatMap { visibleText(it).lines() }
    else visibleText(e).lines()
    return raw.map { it.trim().trimStart('•', '–', ' ').trim() }.filter(::meaningful)
}

private fun sectionByHeading(root: Element, kind: Int): List<String> {
    val signs = root.select("h1,h2,h3,h4,h5,h6,strong,b,p,div,span").toList().filter {
        it.text().length <= 100 && headingKind(it.text()) == kind
    }
    val candidates = mutableListOf<List<String>>()
    for (heading in signs.take(30)) {
        // If a heading is wrapped alone in a div or paragraph, take that entire heading node.
        var anchor = heading
        while (anchor.parent() != null && anchor.parent() !== root &&
            anchor.parent()!!.text().trim() == anchor.text().trim()) anchor = anchor.parent()!!
        val lines = mutableListOf<String>()
        var current: Element? = anchor
        var stopped = false
        var depth = 0
        while (current != null && current !== root && !stopped && depth++ < 10) {
            var next = current.nextElementSibling()
            while (next != null && lines.size < 180) {
                val ownKind = headingKind(next.text())
                if (ownKind != 0 && ownKind != kind) { stopped = true; break }
                val nestedHeading = next.select("h1,h2,h3,h4,h5,h6,strong,b").firstOrNull {
                    headingKind(it.text()) in listOf(if (kind == 1) 2 else 1, 3)
                }
                if (nestedHeading != null) {
                    // There may be useful text before the next heading, but never read its section.
                    for (child in next.children()) {
                        if (child === nestedHeading || child.getAllElements().any { it === nestedHeading }) break
                        lines.addAll(blockLines(child))
                    }
                    stopped = true; break
                }
                if (ownKind == 0) lines.addAll(blockLines(next))
                next = next.nextElementSibling()
            }
            // Avoid pulling unrelated content after a complete section.
            if (lines.isNotEmpty()) break
            current = current.parent()
        }
        if (lines.isNotEmpty()) candidates.add(lines.distinct())
    }
    return candidates.maxByOrNull { sectionScore(it, kind) }.orEmpty()
}

private fun sectionScore(lines: List<String>, kind: Int): Int {
    if (lines.isEmpty()) return 0
    val usable = lines.filter { if (kind == 1) it.length <= 180 else it.length >= 8 }
    val quantitative = usable.count {
        Regex("""\d|\b(garść|szczypta|łyżeczka|łyżka|sól|pieprz|do smaku)\b""", RegexOption.IGNORE_CASE).containsMatchIn(it)
    }
    val verbs = usable.count { Regex("""\b(dodaj|wymieszaj|wlej|pokroj|ubij|piecz|rozgrzej|gotuj|wloz|przeloz|wsyp|odstaw|smaz|nagrzej|mieszamy|dodajemy|piec|mix|add|cook|bake|stir)""").containsMatchIn(normalizedText(it)) }
    return usable.size.coerceAtMost(35) * 2 + if (kind == 1) quantitative * 3 else verbs * 5
}

private fun knownBlocks(root: Element, selectors: List<String>, kind: Int): List<String> {
    val candidates = mutableListOf<List<String>>()
    for (selector in selectors) {
        val found = root.select(selector).take(100)
        if (found.isEmpty()) continue
        val leaves = found.filter { e -> found.none { other -> other !== e && other.parents().any { it === e } } }
        val lines = leaves.flatMap { blockLines(it) }.distinct()
        if (lines.isNotEmpty()) candidates.add(lines)
    }
    return candidates.maxByOrNull { sectionScore(it, kind) }.orEmpty()
}

internal fun parseHtmlRecipe(html: String, source: String): WebRecipe? {
    val doc = Jsoup.parse(html, source)
    doc.select("script,style,noscript,svg,nav,footer,aside,form,iframe,[hidden],[aria-hidden=true],.comments,#comments,.advertisement,.cookie-banner,.related-posts,.related-recipes").remove()
    val roots = doc.select("[itemtype*=Recipe], .wprm-recipe-container, .tasty-recipes, article, main, [role=main]").toList() + listOf(doc.body())
    val title = doc.selectFirst("[itemprop=name][class*=recipe], .wprm-recipe-name, .tasty-recipes-title, h1")
        ?.text()?.trim()?.takeIf { it.isNotBlank() }
        ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.takeIf { it.isNotBlank() }
        ?: doc.title().substringBefore(" | ").trim()
    if (title.isBlank()) return null
    val ingredientSelectors = listOf(
        "[itemprop=recipeIngredient], [itemprop=ingredients]",
        ".wprm-recipe-ingredient, .tasty-recipes-ingredients li, .wpurp-recipe-ingredient",
        ".recipe-ingredients li, .recipe-ingredient, .ingredients li, .skladniki li, .skladniki-lista li",
        "[class*=ingredient-list] li, [class*=ingredients-list] li, [class*=recipe-ingredient] li",
        "#ingredients, #skladniki, .recipe-ingredients, .ingredients, .skladniki, .field-name-field-skladniki, .field-name-field-ingredients"
    )
    val stepSelectors = listOf(
        "[itemprop=recipeInstructions], [itemprop=recipeInstructions] [itemprop=text]",
        ".wprm-recipe-instruction-text, .tasty-recipes-instructions li, .tasty-recipes-instructions p",
        ".recipe-instructions li, .recipe-directions li, .instructions li, .preparation li, .przygotowanie li",
        "[class*=instruction-list] li, [class*=recipe-steps] li, [class*=recipe-step] p",
        "#instructions, #przygotowanie, .recipe-instructions, .recipe-directions, .instructions, .preparation, .przygotowanie, .field-name-field-przygotowanie"
    )
    val candidates = roots.take(29).plus(doc.body()).distinct().mapNotNull { root ->
        val directIngredients = knownBlocks(root, ingredientSelectors, 1)
        val directSteps = knownBlocks(root, stepSelectors, 2)
        val ingredients = directIngredients.ifEmpty { sectionByHeading(root, 1) }.filter { it.length <= 200 }.take(100)
        val steps = directSteps.ifEmpty { sectionByHeading(root, 2) }.filter { it.length >= 8 }.take(100)
        if (ingredients.isEmpty() && steps.isEmpty()) null else WebRecipe(title, ingredients, steps, source, "Treść strony (lokalna analiza HTML)")
    }
    return candidates.maxByOrNull {
        (if (it.ingredients.isNotEmpty()) 1000 else 0) + (if (it.steps.isNotEmpty()) 1000 else 0) +
            sectionScore(it.ingredients, 1) + sectionScore(it.steps, 2)
    }
}

/** Finds the ingredient-list → preparation pattern used by recipe blogs, also with several variants. */
internal fun parseSequentialRecipe(html: String, source: String): WebRecipe? {
    val doc = Jsoup.parse(html, source)
    doc.select("script,style,noscript,svg,nav,footer,aside,form,iframe,[hidden],[aria-hidden=true],#comments,.comments,.comment-list,.related-posts,.related-recipes,.advertisement,.cookie-banner").remove()
    val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val isMojewypieki = source.contains("mojewypieki.com", true)
    val roots = doc.select("article, .entry-content, .post-content, .recipe-content, main, [role=main]").toList() + doc.body()
    val versionMarker = Regex("""^przepis\s*\d+(?:\s*[:.–-].*)?$""", RegexOption.IGNORE_CASE)
    val measure = Regex("""(?:\d|\b(?:szczypta|garść|garstek|łyżka|łyżeczka|do smaku)\b)""", RegexOption.IGNORE_CASE)
    val instruction = Regex("""\b(?:wymiesz|umiesc|dodac|dodaj|przel|ubic|ubij|piec|piecz|wyloz|wysmar|pokro|zmiks|miks|schlod|rozgrz|nagrz|przesia|odstaw|upiec|przestudz|ostudz|gotuj|gotow|smaz|wstaw|zalej|rozpusc|przykry|posyp|wysyp|przeloz|utrze|wystudz|wyjac|wlac|wlej|wsyp|form[eay]|temperatur)""")
    fun isHead(el: Element): Boolean = el.tagName().matches(Regex("h[1-6]")) ||
        (el.tagName() == "p" && el.children().any { it.tagName() in listOf("strong", "b") } && el.text().length <= 180)
    fun looksLikeIngredientList(el: Element): Boolean {
        if (el.tagName() != "ul") return false
        val rows = blockLines(el)
        return rows.size >= 2 && rows.size <= 45 && rows.count { measure.containsMatchIn(it) } >= minOf(2, rows.size) &&
            rows.all { it.length <= 200 } && rows.count { instruction.containsMatchIn(normalizedText(it)) && it.length > 120 } == 0
    }

    val candidates = roots.distinct().take(35).mapNotNull { root ->
        val blocks = root.select("h1,h2,h3,h4,h5,h6,p,ul,ol").toList().filter { element ->
            element.parents().none { it !== root && it.tagName() in listOf("ul", "ol") } &&
                element.text().isNotBlank()
        }
        val starting = blocks.indices.filter { i ->
            if (!looksLikeIngredientList(blocks[i])) false
            else {
                val near = blocks.subList(maxOf(0, i - 4), i)
                val label = near.lastOrNull { isHead(it) || headingKind(it.text()) == 1 }?.text().orEmpty()
                val folded = normalizedText(label)
                headingKind(label) == 1 || folded.startsWith("proporcje") ||
                    (!isMojewypieki && folded.contains("krem") && label.length < 200)
            }
        }
        val variants = starting.mapIndexedNotNull { variantIndex, i ->
            val past = blocks.subList(0, i)
            val heading = past.takeLast(5).lastOrNull { isHead(it) || headingKind(it.text()) == 1 }?.text().orEmpty().trimEnd(':')
            val explicitVersion = past.lastOrNull { versionMarker.matches(normalizedText(it.text())) }?.text()
            val label = explicitVersion ?: heading.ifBlank { "Wariant ${variantIndex+1}" }
            val stopAt = starting.getOrNull(variantIndex+1) ?: blocks.size
            val rows = mutableListOf<String>()
            var started = false
            for (j in i+1 until stopAt) {
                val b = blocks[j]
                val text = b.text().trim()
                val folded = normalizedText(text)
                val kind = headingKind(text)
                if (kind == 1 || kind == 3 || versionMarker.matches(folded) ||
                    folded.startsWith("smacznego") || folded.startsWith("zobacz takze") ||
                    folded.startsWith("podobne przepisy") || folded.startsWith("dodaj komentarz") ||
                    (text.startsWith("*") && started)) break
                if (isHead(b)) {
                    // A header immediately after the ingredient list may name the preparation variant.
                    // Once instructions have started, a new header signals a different section.
                    if (started && kind != 2) break
                    if (b.tagName().matches(Regex("h[1-6]"))) continue
                }
                if (b.tagName() == "ol") {
                    rows.addAll(blockLines(b)); started = true
                } else if (b.tagName() == "p") {
                    val isCooking = instruction.containsMatchIn(folded) ||
                        folded.startsWith("wszystkie skladniki") || folded.startsWith("gotowy") || folded.startsWith("gotowa")
                    if (isCooking || (started && text.length > 30 && b.select("a").size <= 2)) {
                        rows.addAll(blockLines(b))
                        started = true
                    }
                } else if (b.tagName() == "ul" && started) {
                    // Another unordered list normally begins a different section.
                    break
                }
            }
            val ingredients = blockLines(blocks[i])
            val steps = rows.distinct().take(70)
            if (ingredients.isNotEmpty() && steps.isNotEmpty()) WebRecipe(title, ingredients, steps, source,
                "Treść strony (wykrywanie sekcji)", label) else null
        }
        variants.takeIf { it.isNotEmpty() }
    }
    val best = candidates.maxByOrNull { variants ->
        variants.size.coerceAtMost(10) * 200 + variants.sumOf { sectionScore(it.ingredients, 1) + sectionScore(it.steps, 2) }
    }?.distinctBy { it.ingredients to it.steps } ?: return null
    return if (best.size == 1) best.first() else {
        val choices = best.mapIndexed { i, recipe ->
            val label = recipe.variantLabel.ifBlank { "Wariant ${i+1}" }
            recipe.copy(title = "$title – ${label.take(90)}", variantLabel = label)
        }
        choices.first().copy(variants = choices)
    }
}
