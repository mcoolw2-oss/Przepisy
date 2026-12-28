package pl.przepisy.app

import org.junit.Assert.*
import org.junit.Test

class StarterPackPolicyTest {
    private val old = Recipe(
        id = "old-example", title = "Krem z dyni", category = "Zupy",
        ingredients = listOf("600 g dyni", "1 marchewka", "700 ml bulionu", "100 ml śmietanki"),
        steps = listOf("Pokrój warzywa w kostkę.", "Zalej bulionem i gotuj do miękkości.", "Zblenduj zupę i dodaj śmietankę.")
    )

    @Test fun onlyExactUntouchedOldExamplesAreRemoved() {
        assertTrue(isUntouchedLegacyExample(old))
        assertTrue(retainedRecipesForStarterPack(listOf(old), null).isEmpty())
        val changed = listOf(
            old.copy(title = "Moja zupa"),
            old.copy(ingredients = old.ingredients + "pieprz"),
            old.copy(steps = old.steps + "Podawaj."),
            old.copy(favorite = true),
            old.copy(source = "https://example.com"),
            old.copy(photo = "photo.jpg", photos = listOf("photo.jpg")),
            old.copy(calculationApplied = true, adjustedIngredients = listOf("900 g dyni"))
        )
        changed.forEach { assertFalse(isUntouchedLegacyExample(it)) }
        assertEquals(changed, retainedRecipesForStarterPack(listOf(old) + changed, null))
    }

    @Test fun protectDraftAndPreviouslySeededRecipes() {
        assertEquals(listOf(old), retainedRecipesForStarterPack(listOf(old), old.id))
        val starter = old.copy(id = "starter-v9-1")
        assertFalse(isUntouchedLegacyExample(starter))
        assertEquals(listOf(starter), retainedRecipesForStarterPack(listOf(starter), null))
    }

    @Test fun emptyLibraryIsEligibleForPack() {
        assertTrue(retainedRecipesForStarterPack(emptyList(), null).isEmpty())
    }
}
