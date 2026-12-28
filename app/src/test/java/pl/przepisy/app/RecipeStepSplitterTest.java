package pl.przepisy.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.List;

public class RecipeStepSplitterTest {
    @Test public void multilineParagraphsStillSplitAtEverySentence() {
        String text = "Rozgrzej piekarnik. Odważ mąkę. Przesiej ją. Przygotuj formę.\n"
                + "Ubij jajka. Dodaj cukier. Wlej mleko. Wymieszaj.\n"
                + "Przelej masę. Wyrównaj powierzchnię. Wstaw do piekarnika. Upiecz.\n"
                + "Wyjmij formę. Odstaw. Wystudź. Podawaj.";
        List<String> steps = RecipeStepSplitter.split(text);
        assertEquals(16, steps.size());
        assertEquals("Podawaj.", steps.get(15));
        assertEquals(steps, RecipeStepSplitter.split(String.join("\n", steps)));
    }

    @Test public void abbreviationsAndDecimalPointsStayInsideSteps() {
        assertEquals(Arrays.asList("Dodaj ok. 1.5 kg cukru, np. trzcinowego.",
                        "Piecz 20 min. w temp. 180°C.", "Odczekaj 10 min.", "Podawaj."),
                RecipeStepSplitter.split("Dodaj ok. 1.5 kg cukru, np. trzcinowego. Piecz 20 min. w temp. 180°C. Odczekaj 10 min. Podawaj."));
    }

    @Test public void preservesNumberedLinesAndPunctuation() {
        assertEquals(Arrays.asList("1. Ubij jajka!", "2. Dodaj mąkę.", "Czy masa jest gładka?", "3. Piecz"),
                RecipeStepSplitter.split("1. Ubij jajka!\r\n2. Dodaj mąkę. Czy masa jest gładka?\n3. Piecz"));
    }

    @Test public void handlesCapitalizedSentenceWithoutSpaceAndAbbreviation() {
        assertEquals(Arrays.asList("Dodaj np. Mascarpone.", "Wymieszaj.", "Piecz."),
                RecipeStepSplitter.split("Dodaj np. Mascarpone. Wymieszaj.Piecz."));
    }

    @Test public void keepsNewlinesWithoutPunctuationAndSkipsEmptyLines() {
        assertEquals(Arrays.asList("Ubij jajka", "Dodaj cukier", "Piecz"),
                RecipeStepSplitter.split("  Ubij jajka\n\nDodaj cukier\nPiecz "));
        assertTrue(RecipeStepSplitter.split(" \n\t ").isEmpty());
    }
}
