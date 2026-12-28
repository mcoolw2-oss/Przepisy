package pl.przepisy.app

private val legacyExamples = listOf(
    Recipe(title = "Sernik waniliowy", category = "Ciasta i desery", ingredients = listOf("1 kg twarogu", "200 g cukru", "4 jajka", "200 ml śmietanki", "1 łyżeczka wanilii"), steps = listOf("Rozgrzej piekarnik do 160°C.", "Wymieszaj twaróg z cukrem i wanilią.", "Dodawaj jajka, a następnie śmietankę.", "Przelej masę do formy i piecz około 60 minut.", "Wystudź sernik przed podaniem.")),
    Recipe(title = "Tort czekoladowy", category = "Torty", ingredients = listOf("6 jajek", "180 g cukru", "150 g mąki", "40 g kakao"), steps = listOf("Ubij jajka z cukrem na jasną puszystą masę.", "Przesiej mąkę z kakao i delikatnie połącz.", "Piecz biszkopt w 170°C przez około 35 minut.")),
    Recipe(title = "Makaron z pomidorami", category = "Dania główne", ingredients = listOf("250 g makaronu", "400 g pomidorów", "2 ząbki czosnku", "oliwa"), steps = listOf("Ugotuj makaron al dente.", "Podsmaż czosnek na oliwie.", "Dodaj pomidory i duś kilka minut.", "Połącz sos z makaronem.")),
    Recipe(title = "Krem z dyni", category = "Zupy", ingredients = listOf("600 g dyni", "1 marchewka", "700 ml bulionu", "100 ml śmietanki"), steps = listOf("Pokrój warzywa w kostkę.", "Zalej bulionem i gotuj do miękkości.", "Zblenduj zupę i dodaj śmietankę.")),
    Recipe(title = "Sałatka grecka", category = "Sałatki", ingredients = listOf("2 pomidory", "1 ogórek", "100 g fety", "oliwki", "oliwa"), steps = listOf("Pokrój warzywa i fetę.", "Dodaj oliwki.", "Skrop oliwą i delikatnie wymieszaj."))
)

/** Old versions did not mark example IDs. Match every saved field except the random ID;
 *  a changed recipe, favorite, attached photo, link or calculation must be retained. */
internal fun isUntouchedLegacyExample(recipe: Recipe): Boolean =
    !recipe.id.startsWith("starter-v9-") &&
        legacyExamples.any { sample -> recipe.copy(id = sample.id) == sample }

/** The pack is added only if there are no retained recipes. Protect a paused or active edit. */
internal fun retainedRecipesForStarterPack(current: List<Recipe>, protectedId: String?): List<Recipe> =
    current.filterNot { it.id != protectedId && isUntouchedLegacyExample(it) }
