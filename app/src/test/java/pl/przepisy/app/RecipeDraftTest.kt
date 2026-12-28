package pl.przepisy.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecipeDraftTest {
    @Test fun incompleteDraftRoundTripsAllFieldsWithoutTrimming() {
        val draft = RecipeDraft.create(null, "Śniadania").copy(
            title = "Długi tytuł\njeszcze niegotowy ", ingredients = " 2 jajka\n\n",
            method = "Wymieszaj.\n", source = "https://example.com/przepis",
            photos = listOf("/app/one.jpg", "/app/two.jpg"),
            fetchedSteps = listOf("Wymieszaj."), autoPhotos = false, open = false
        )
        assertEquals(draft, RecipeDraft.fromJson(JSONObject(draft.toJson().toString())))
        assertNull(draft.originalId)
    }

    @Test fun editsKeepStableIdentityAndExistingPhotos() {
        val recipe = Recipe(id = "test", title = "Tosty", category = "Śniadania",
            ingredients = listOf("2 jajka"), steps = listOf("Usmaż."),
            photo = "/app/old.jpg")
        val draft = RecipeDraft.create(recipe, "Torty")
        assertEquals("test", draft.id)
        assertEquals("test", draft.originalId)
        assertEquals("Śniadania", draft.category)
        assertEquals(listOf("/app/old.jpg"), draft.photos)
        val restored = RecipeDraft.fromJson(JSONObject(draft.copy(title = "Tosty z jajkiem").toJson().toString()))
        assertEquals(recipe.id, restored.id)
        assertEquals("Tosty z jajkiem", restored.title)
        assertNull(restored.fetchedSteps)
    }

    @Test fun blankNewRecipeCanBeRestoredBeforeCompletingAnyField() {
        val draft = RecipeDraft.create(null, "Torty")
        assertTrue(draft.open)
        assertTrue(draft.title.isEmpty())
        assertEquals(draft, RecipeDraft.fromJson(JSONObject(draft.toJson().toString())))
    }
}
