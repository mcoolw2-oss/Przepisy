package pl.przepisy.app

import java.text.Normalizer
import java.util.Locale

/**
 * Conservative, offline matcher. Matches named ingredients, not arbitrary 3–5 character
 * prefixes. Resolve Polish inflection, disambiguate compound names and omit uncertain
 * matches rather than guessing that a prepared mixture means its original ingredients.
 */
internal object IngredientMatcher {
    private fun fold(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l')
    private fun tokens(value: String): List<String> = Regex("[a-z]+").findAll(
        fold(value.replace(Regex("\\bmąk\\b", RegexOption.IGNORE_CASE), "mąki"))
    ).map { it.value }.toList()

    private val foodForms = mapOf(
        "egg" to "jajko jajka jajek jajku jajkiem jajkami jajkom jajo jaja jaj jajem",
        "white" to "bialko bialka bialek bialku bialkiem bialkami",
        "yolk" to "zoltko zoltka zoltek zoltku zoltkiem zoltkami",
        "flour" to "maka maki make maka mące mace makami",
        "sugar" to "cukier cukru cukrem cukrze cukry cukrow",
        "butter" to "maslo masla maslu maslem masle",
        "salt" to "sol soli sola",
        "pepper" to "pieprz pieprzu pieprzem",
        "cheese" to "ser sera serem serze sery serow serami serek serka serkiem serku serki serkow serkami",
        "cream" to "smietanka smietanki smietanke smietanka smietance smietanek kremowka kremowki kremowke kremowek",
        "sourcream" to "smietana smietany smietane smietana smietanie",
        "milk" to "mleko mleka mlekiem mleku",
        "oil" to "olej oleju olejem oleje olejow",
        "oliveoil" to "oliwa oliwy oliwe oliwa oliwie",
        "water" to "woda wody wode woda wodzie wod",
        "rice" to "ryz ryzu ryzem ryze",
        "pasta" to "makaron makaronu makaronem makarony",
        "vanilla" to "wanilia wanilii wanilie wanilia wanilinq wanilina",
        "powder" to "proszek proszku proszkiem proszki",
        "soda" to "soda sody sode soda sodzie",
        "cocoa" to "kakao kakaem",
        "poppy" to "mak maku makiem",
        "chocolate" to "czekolada czekolady czekolade czekolada czekoladzie czekolad",
        "gelatin" to "zelatyna zelatyny zelatyne zelatyna zelatynie",
        "oreo" to "oreo",
        "cookie" to "ciastko ciastka ciastek ciastkiem ciastkami ciasteczko ciasteczka ciasteczek ciasteczkami",
        "mascarpone" to "mascarpone",
        "honey" to "miod miodu miodem miodzie",
        "jam" to "powidla powidel powidlami dzem dzemu dzemem",
        "cinnamon" to "cynamon cynamonu cynamonem",
        "spice" to "przyprawa przyprawy przyprawe przyprawa przypraw przyprawami",
        "coffee" to "kawa kawy kawe kawa kawie",
        "yeast" to "drozdze drozdzy drozdzami",
        "lemon" to "cytryna cytryny cytryne cytryna cytrynie cytryn",
        "lime" to "limonka limonki limonke limonek",
        "juice" to "sok soku sokiem soki",
        "orange" to "pomarancza pomaranczy pomarancze pomarancz",
        "apple" to "jablko jablka jablek jablkiem jablkami",
        "banana" to "banan banana bananem banany bananow",
        "strawberry" to "truskawka truskawki truskawek truskawkami truskawke",
        "raspberry" to "malina maliny malin malinami maline",
        "berry" to "borowka borowki borowek jagoda jagody jagod",
        "potato" to "ziemniak ziemniaki ziemniakow ziemniaka ziemniakami",
        "carrot" to "marchew marchewka marchewki marchewke marchwi",
        "onion" to "cebula cebuli cebule cebula cebul",
        "garlic" to "czosnek czosnku czosnkiem",
        "tomato" to "pomidor pomidory pomidora pomidorow pomidorami",
        "cucumber" to "ogorek ogorki ogorka ogorkow ogorkami",
        "paprika" to "papryka papryki papryke papryka papryce papryk",
        "parsley" to "pietruszka pietruszki pietruszke pietruszka pietruszce",
        "dill" to "koperek koperku koperkiem koper kopru",
        "basil" to "bazylia bazylii bazylie",
        "chicken" to "kurczak kurczaka kurczakiem kurczaki",
        "meat" to "mieso miesa miesem miesie",
        "pork" to "wieprzowina wieprzowiny wieprzowine",
        "beef" to "wolowina wolowiny wolowine",
        "salmon" to "losos lososia lososiem",
        "fish" to "ryba ryby rybe ryb",
        "nut" to "orzech orzechy orzechow orzechami orzecha",
        "almond" to "migdal migdaly migdalow migdalami",
        "coconut" to "kokos kokosa kokosem",
        "bread" to "chleb chleba chlebem",
        "bun" to "bulka bulki bulke bulek bulkami",
        "broth" to "bulion bulionu bulionem rosol rosolu",
        "vinegar" to "ocet octu octem",
        "mustard" to "musztarda musztardy musztarde",
        "yogurt" to "jogurt jogurtu jogurtem",
        "quark" to "twarog twarogu twarogiem",
        "starch" to "skrobia skrobi skrobie",
        "margarine" to "margaryna margaryny margaryne",
        "ketchup" to "ketchup keczup keczupu",
        "creamcheese" to "philadelphia"
    ).flatMap { (key, forms) -> tokens(forms).map { it to key } }.toMap()

    private val qualifiers = mapOf(
        "wheat" to "pszenna pszenne pszennej pszennego pszennym pszennej pszenna pszenna pszenne pszenny",
        "potatoflour" to "ziemniaczana ziemniaczanej ziemniaczane ziemniaczanego ziemniaczany ziemniaczanemu",
        "corn" to "kukurydziana kukurydzianej kukurydziane kukurydziany kukurydzianego",
        "glutenfree" to "bezglutenowa bezglutenowej bezglutenowe bezglutenowy bezglutenowego",
        "almondflour" to "migdalowa migdalowej migdalowy migdalowe migdalowego",
        "coconutflour" to "kokosowa kokosowej kokosowy kokosowe kokosowego",
        "powdered" to "puder pudru pudrem pudrowy pudrowego",
        "vanillasugar" to "waniliowy waniliowego waniliowym waniliowa waniliowej waniliowe wanilinowy wanilinowego wanilinowym",
        "cane" to "trzcinowy trzcinowego trzcinowym trzcinowa trzcinowej",
        "whitecolor" to "bialy biala biale bialego bialej bialym bialych",
        "dark" to "ciemna ciemnej ciemne ciemny ciemnego gorzka gorzkiej gorzkie gorzki gorzkiego",
        "milkcolor" to "mleczna mlecznej mleczne mleczny mlecznego",
        "creamcheese" to "kremowy kremowego kremowym kremowa kremowej philadelphia",
        "baking" to "pieczenia",
        "piernik" to "piernikowa piernikowej piernikowe piernikowy piernikowego",
        "plum" to "sliwkowe sliwkowych sliwkowa sliwkowej sliwkowy",
        "grain" to "zbozowa zbozowej zbozowy zbozowego",
        "instant" to "rozpuszczalna rozpuszczalnej rozpuszczalny rozpuszczalnego",
        "sunflower" to "slonecznikowy slonecznikowego slonecznikowym",
        "rapeseed" to "rzepakowy rzepakowego rzepakowym",
        "fine" to "drobny drobnego drobna drobnej drobne"
    ).flatMap { (key, forms) -> tokens(forms).map { it to key } }.toMap()

    private val ignore = tokens("""
        g kg dag mg ml l dl cl szt sztuka sztuki sztuk szkl szklanka szklanki szklanek szklance
        lyzka lyzki lyzek lyzeczka lyzeczki lyzeczek lyzeczke lyzke plaster plastry plastrow
        opak opakowanie opakowania opakowan paczka paczki paczek garsc garsci szczypta szczypty
        laska laski lasek ziarenka ziaren ziarna zabek zabki zabkow glowka glowki kostka kostki
        kawalek kawalki kawalkow kromka kromki kromek filet filety porcja porcje porcji gram gramy gramow
        z ze na w we i lub albo oraz do od po ok okolo dla chetnych opcjonalnie smaku bez typu
        duzy duze duzych duza duzej maly male malych mala malej sredni srednie srednich
        schlodzony schlodzonej schlodzona zimny zimna zimnej cieply ciepla cieplej swiezy swieza swiezej
        mielony mielone mielonych mielonego zmielone zmielonych pokrojone pokrojonych posiekane
        roztopione roztopionego roztopionym gotowy gotowe gotowej gotowego tarty tarte startego
        drobno grubo pelna pelne niepelna plaska plaskie czubata czubate odrobina wiecej mniej
        temperatura pokojowa pokojowej procent naturalny naturalnego naturalna naturalnej
        cienki cienkie cienkich cienkiego gesty gesta gestego geste
    """).toSet()

    private data class Signature(val index: Int, val primary: String, val specifics: Set<String>, val aliases: Set<String>)

    // For unknown foods, match exact words and very conservative long inflection roots only.
    private fun unknownKey(word: String): String? {
        if (word.length < 3 || word in ignore || word in qualifiers) return null
        val root = listOf("owego", "owej", "owymi", "ami", "ach", "owi", "iem", "em", "om", "ow", "ie", "ej", "ego", "a", "y", "u", "e", "i")
            .firstNotNullOfOrNull { suffix -> word.removeSuffix(suffix).takeIf { word.endsWith(suffix) && it.length >= 5 } } ?: word
        return "word:$root"
    }
    private fun foodKey(word: String): String? = foodForms[word] ?: unknownKey(word)

    private fun signatures(ingredients: List<String>): List<Signature> = ingredients.flatMapIndexed { index, line ->
        // Parenthetical notes often describe processing rather than a different ingredient.
        val simplified = fold(line.replace(Regex("\\bmąk\\b", RegexOption.IGNORE_CASE), "mąki")).replace(Regex("\\([^)]*\\)"), " ")
        if (simplified.trim().trimEnd(':') in setOf("skladniki", "ciasto", "polewa", "przelozenie", "dekoracja", "masa", "krem",
            "na ciasto", "na polewe", "do dekoracji", "na krem", "masa serowa", "biszkopt")) return@flatMapIndexed emptyList()
        simplified.split(Regex("\\b(?:lub|albo|badz)\\b")).mapNotNull { alternative ->
            val w = tokens(alternative).filterNot { it in ignore }
            val named = w.mapNotNull { foodForms[it] }
            val primary = named.firstOrNull() ?: w.firstNotNullOfOrNull(::unknownKey) ?: return@mapNotNull null
            // A qualifying noun (e.g. Oreo in ciasteczka Oreo or mascarpone in serek mascarpone)
            // may also be the name used in the step.
            val secondary = named.drop(1).filterNot { it == primary }.toSet()
            val special = w.mapNotNull { qualifiers[it] }.toSet() + secondary
            val aliases = setOf(primary) + secondary
            Signature(index, primary, special, aliases)
        }
    }

    private fun excluded(step: List<String>, position: Int): Boolean {
        val before = step.subList(maxOf(0, position - 3), position)
        if (before.lastOrNull() in setOf("bez", "oprocz", "zamiast", "poza")) return true
        return before.any { it == "nie" } && before.any { it.startsWith("dodaw") || it.startsWith("dodaj") || it.startsWith("dodac") || it.startsWith("uzyw") || it.startsWith("wsyp") }
    }

    fun indices(ingredients: List<String>, step: String): List<Int> {
        val w = tokens(step)
        if (w.isEmpty()) return emptyList()
        val signatures = signatures(ingredients)
        val results = linkedSetOf<Int>()
        // "Wszystkie składniki" means all only when not scoped to a group or excluded items.
        val all = w.zipWithNext().indexOfFirst { (a, b) ->
            a in setOf("wszystkie", "wszystkich") && b in setOf("skladniki", "skladnikow")
        }
        if (all >= 0 && w.drop(all + 2).take(8).none { it in setOf("oprocz", "bez", "poza", "masy", "kremu", "ciasta", "polewy", "na", "suche", "mokre") }) {
            return signatures.map { it.index }.distinct().sorted()
        }

        for (i in w.indices) {
            if (excluded(w, i)) continue
            val token = w[i]
            val key = foodKey(token) ?: continue
            var candidates = signatures.filter { key in it.aliases }
            // Egg whites/yolks belong to an egg only when the recipe doesn't list them separately.
            if (candidates.isEmpty() && key in setOf("white", "yolk")) candidates = signatures.filter { it.primary == "egg" }
            if (candidates.isEmpty()) continue

            val boundaries = setOf("i", "oraz", "a", "lub", "albo", "nastepnie", "potem", "z", "ze", "do")
            val before = w.subList(maxOf(0, i - 2), i).asReversed().takeWhile { it !in boundaries }
            val after = w.subList(i + 1, minOf(w.size, i + 3)).takeWhile { it !in boundaries }
            val nearby = before + after
            val localQualifiers = nearby.mapNotNull { qualifiers[it] ?: foodForms[it]?.takeIf { v -> v != key } }.toSet()
            val explicitGroup = w.subList(maxOf(0, i - 2), minOf(w.size, i + 3)).any {
                it in setOf("obie", "obydwie", "oba", "obydwa", "wszystkie", "wszystkich")
            } || (key == "flour" && token == "maki" && w.getOrNull(i + 1) in setOf("i", "oraz"))
            val qualifierFamily = when (key) {
                "flour" -> setOf("wheat", "potatoflour", "corn", "glutenfree", "almondflour", "coconutflour")
                "sugar" -> setOf("powdered", "vanillasugar", "cane", "whitecolor", "fine")
                "chocolate" -> setOf("whitecolor", "dark", "milkcolor")
                "cheese" -> setOf("creamcheese", "mascarpone")
                "oil" -> setOf("sunflower", "rapeseed")
                else -> emptySet()
            }
            val explicitlyQualified = candidates.filter { it.specifics.any(localQualifiers::contains) }
            val unique = candidates.map { it.index }.distinct()
            val selected = when {
                explicitlyQualified.isNotEmpty() -> {
                    val best = explicitlyQualified.maxOf { it.specifics.count(localQualifiers::contains) }
                    explicitlyQualified.filter { it.specifics.count(localQualifiers::contains) == best }
                        .map { it.index }.distinct().takeIf { it.size == 1 }.orEmpty()
                }
                localQualifiers.any { it in qualifierFamily } -> emptyList()
                explicitGroup -> unique
                unique.size == 1 -> unique
                // A plain ingredient can be used without its optional qualifier, while a typed
                // ingredient requires explicit evidence if the same base noun appears twice.
                candidates.any { it.specifics.isEmpty() } -> candidates.filter { it.specifics.isEmpty() }
                    .map { it.index }.distinct().takeIf { it.size == 1 }.orEmpty()
                else -> emptyList()
            }
            results.addAll(selected)
        }
        return results.sorted()
    }
}
