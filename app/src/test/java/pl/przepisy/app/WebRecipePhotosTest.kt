package pl.przepisy.app

import org.junit.Assert.*
import org.junit.Test

class WebRecipePhotosTest {
    private val source = "https://example.test/recipes/cake"

    @Test fun metadataAndRelativeImages() {
        val html = """
            <script type="application/ld+json">{"@type":"Recipe","name":"Ciasto",
            "recipeIngredient":["1 jajko"],"recipeInstructions":["Wymieszaj jajko."],
            "image":[{"@type":"ImageObject","url":"https://cdn.example.test/cake.jpg"},"/photo.jpg"]}</script>
            <meta property="og:image" content="https://cdn.example.test/cake.jpg">
            <article><img data-src="/step.jpg" alt="Ciasto" width="600" height="400">
            <img src="/logo.png" width="80" height="80"></article>
        """.trimIndent()
        val recipe = requireNotNull(parseWebRecipe(html, source))
        assertEquals("https://cdn.example.test/cake.jpg", recipe.imageUrls.first())
        assertTrue("https://example.test/photo.jpg" in recipe.imageUrls)
        assertTrue("https://example.test/step.jpg" in recipe.imageUrls)
        assertFalse(recipe.imageUrls.any { it.contains("logo") })
        assertEquals(recipe.imageUrls.distinct(), recipe.imageUrls)
    }

    @Test fun rejectUnusableSchemes() {
        assertNull(resolveRecipeImage(source, "file:///data/local/photo.jpg"))
        assertNull(resolveRecipeImage(source, "data:image/png;base64,abc"))
        assertNull(resolveRecipeImage(source, "http://example.test/insecure.jpg"))
        assertEquals("https://example.test/recipes/picture.jpg", resolveRecipeImage(source, "picture.jpg"))
    }
}
