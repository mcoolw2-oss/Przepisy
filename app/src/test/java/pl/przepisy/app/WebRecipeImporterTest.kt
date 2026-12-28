package pl.przepisy.app

import org.junit.Assert.*
import org.junit.Test

class WebRecipeImporterTest {
    private val source = "https://example.test/przepis"

    @Test fun headingsWithoutJsonLd() {
        val html = """
            <html><body><article><h1>Placuszki testowe</h1>
            <p>Wstęp niezwiązany z instrukcją.</p>
            <h2>Składniki</h2><ul><li>2 jajka</li><li>150 g mąki</li><li>100 ml mleka</li></ul>
            <h2>Przygotowanie</h2><ol><li>Wymieszaj jajka z mąką i mlekiem.</li><li>Rozgrzej patelnię i smaż placuszki.</li></ol>
            <h2>Komentarze</h2><p>To nie jest instrukcja.</p></article></body></html>
        """.trimIndent()
        val result = requireNotNull(parseWebRecipe(html, source))
        assertEquals("Placuszki testowe", result.title)
        assertEquals(listOf("2 jajka", "150 g mąki", "100 ml mleka"), result.ingredients)
        assertEquals(2, result.steps.size)
        assertFalse(result.steps.any { it.contains("komentarz", true) })
    }

    @Test fun commonRecipePlugin() {
        val result = requireNotNull(parseWebRecipe("""
            <div class="wprm-recipe-container"><h1>Sałatka testowa</h1>
            <ul><li class="wprm-recipe-ingredient">2 pomidory</li><li class="wprm-recipe-ingredient">1 ogórek</li></ul>
            <div class="wprm-recipe-instruction-text">Pokrój warzywa w kostkę.</div>
            <div class="wprm-recipe-instruction-text">Wymieszaj wszystkie warzywa.</div></div>
        """, source))
        assertEquals(2, result.ingredients.size)
        assertEquals(2, result.steps.size)
    }

    @Test fun structuredRecipeStillWorks() {
        val result = requireNotNull(parseWebRecipe("""
            <script type="application/ld+json">
            {"@type":"Recipe","name":"Przepis testowy","recipeIngredient":["1 jajko","2 g soli"],
            "recipeInstructions":[{"@type":"HowToStep","text":"Wymieszaj składniki."}]}
            </script>
        """, source))
        assertEquals("Przepis testowy", result.title)
        assertEquals(listOf("1 jajko", "2 g soli"), result.ingredients)
        assertEquals(listOf("Wymieszaj składniki."), result.steps)
    }

    @Test fun unrelatedPageIsNotRecipe() {
        assertNull(parseWebRecipe("<h1>Strona kontaktowa</h1><p>Napisz do nas.</p>", source))
    }

    @Test fun mojewypiekiParagraphsAndVariants() {
        val result = requireNotNull(parseWebRecipe("""
            <article><h1>Ciasto testowe</h1>
            <p><strong>Przepis 1</strong></p><p><strong>Składniki na ciasto:</strong></p>
            <ul><li>100 g mąki</li><li>2 jajka</li></ul>
            <p>Wymieszać składniki.</p><p>Upiec w piekarniku.</p>
            <p><strong>Przepis 2</strong></p><p><strong>Składniki na ciasto:</strong></p>
            <ul><li>120 g mąki</li><li>3 jajka</li></ul>
            <p>Ubić jajka i dodać mąkę.</p><p>Piec do zrumienienia.</p>
            <p>Smacznego!</p></article>
        """, "https://mojewypieki.com/przepis/test"))
        assertEquals(2, result.variants.size)
        assertEquals(listOf("100 g mąki", "2 jajka"), result.variants[0].ingredients)
        assertEquals(listOf("120 g mąki", "3 jajka"), result.variants[1].ingredients)
    }

    @Test fun slodkipomyslOrderedVariants() {
        val result = requireNotNull(parseWebRecipe("""
            <article><h1>Krem testowy</h1>
            <h3>Składniki na krem:</h3><ul><li>100 g sera</li><li>200 g śmietanki</li></ul>
            <h3>Krem - pierwszy wariant</h3><ol><li>Zmiksuj składniki.</li><li>Schłodź krem.</li></ol>
            <h3>Proporcje na krem z dodatkiem:</h3><ul><li>80 g sera</li><li>100 g śmietanki</li><li>10 g dodatku</li></ul>
            <ol><li>Ubij śmietankę.</li><li>Dodaj pozostałe składniki.</li></ol></article>
        """, "https://slodkipomysl.pl/test/"))
        assertEquals(2, result.variants.size)
        assertEquals(3, result.variants[1].ingredients.size)
        assertEquals(2, result.variants[0].steps.size)
    }
}
