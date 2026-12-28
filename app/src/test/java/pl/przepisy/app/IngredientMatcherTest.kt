package pl.przepisy.app

import org.junit.Assert.assertEquals
import org.junit.Test

class IngredientMatcherTest {
    private val ingredients = listOf("100 g masła", "120 g mąki pszennej", "30 g mąki ziemniaczanej",
        "2 jajka", "10 g cukru pudru", "60 g cukru", "szczypta soli", "1 łyżeczka wanilii",
        "200 ml śmietanki kremówki", "100 g serka kremowego")

    @Test fun inflectionAndShortWords() {
        assertEquals(listOf(0, 3, 5, 6), IngredientMatcher.indices(ingredients, "Utrzyj masło z cukrem, dodaj jajka i sól."))
    }
    @Test fun noFalsePrefixFromPreparedMixture() {
        assertEquals(emptyList<Int>(), IngredientMatcher.indices(ingredients, "Przełóż masę serową do foremki."))
    }
    @Test fun distinguishCompoundIngredients() {
        assertEquals(listOf(2, 4), IngredientMatcher.indices(ingredients, "Dodaj mąkę ziemniaczaną i cukier puder."))
    }
    @Test fun explicitAll() {
        assertEquals(ingredients.indices.toList(), IngredientMatcher.indices(ingredients, "Wszystkie składniki powinny być w temperaturze pokojowej."))
    }
    @Test fun doNotGuessAmbiguousFlours() {
        assertEquals(emptyList<Int>(), IngredientMatcher.indices(ingredients, "Przesiej mąkę."))
    }
    @Test fun eggPartsAndSynonyms() {
        assertEquals(listOf(3, 8), IngredientMatcher.indices(ingredients, "Ubij białka, dodaj kremówkę."))
    }
    @Test fun avoidExplicitExclusion() {
        assertEquals(emptyList<Int>(), IngredientMatcher.indices(ingredients, "Zrób masę bez cukru."))
    }
    @Test fun onlyChooseSpecificChocolate() {
        val items = listOf("100 g białej czekolady", "100 g gorzkiej czekolady")
        assertEquals(listOf(0), IngredientMatcher.indices(items, "Rozpuść białą czekoladę."))
    }

    @Test fun bothExplicitFloursAndBakingPowder() {
        val items = listOf("100 g mąki pszennej", "30 g mąki ziemniaczanej", "1 łyżeczka proszku do pieczenia")
        assertEquals(listOf(0, 1, 2), IngredientMatcher.indices(items, "Mąki i proszek wymieszać."))
    }
    @Test fun distinguishRepeatedBaseNameAcrossConjunction() {
        assertEquals(listOf(4, 5), IngredientMatcher.indices(ingredients, "Dodaj cukier puder i cukier."))
    }
    @Test fun doNotMatchDifferentFlour() {
        assertEquals(emptyList<Int>(), IngredientMatcher.indices(listOf("100 g mąki pszennej"), "Dodaj mąkę ziemniaczaną."))
    }
}
