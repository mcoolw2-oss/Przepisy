package pl.przepisy.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared sentence/line splitter, independent of Android and of the source of a recipe. */
public final class RecipeStepSplitter {
    private RecipeStepSplitter() {}

    private static final Pattern END = Pattern.compile("[.!?…]+[\\p{Pe}\\p{Pf}\"']*");
    private static final Pattern LIST_NUMBER = Pattern.compile("[\\s•–—-]*[0-9]{1,3}");
    private static final Pattern WORD_END = Pattern.compile("[\\p{L}]+(?:\\.[\\p{L}]+)*$");
    private static final Set<String> PREFIXES = new HashSet<>(Arrays.asList(
            "np", "ok", "tj", "tzn", "m.in", "tzw", "wg", "pt", "por", "temp", "maks", "minim", "św"));
    private static final Set<String> ABBREVIATIONS = new HashSet<>(Arrays.asList(
            "min", "godz", "sek", "s", "szt", "g", "kg", "dag", "dkg", "mg", "l", "ml", "cl",
            "dl", "cm", "mm", "m", "łyż", "łyżecz", "szkl", "opak", "op", "itd", "itp", "etc", "r"));

    public static List<String> split(String text) {
        List<String> steps = new ArrayList<>();
        if (text == null || text.trim().isEmpty()) return steps;
        // A newline always starts a new step, but every line can contain several sentences.
        for (String line : text.split("\\r\\n|\\r|\\n")) {
            int start = 0;
            Matcher matcher = END.matcher(line);
            while (matcher.find()) {
                int punctuation = matcher.start();
                int end = matcher.end();
                int next = end;
                while (next < line.length() && space(line.charAt(next))) next++;
                if (next >= line.length()) break;
                if (shouldSplit(line, start, punctuation, end, next)) {
                    append(steps, line.substring(start, end));
                    start = next;
                }
            }
            append(steps, line.substring(start));
        }
        return steps;
    }

    private static boolean shouldSplit(String line, int start, int punctuation, int end, int next) {
        char mark = line.charAt(punctuation);
        char nextLetter = line.charAt(next);
        int content = next;
        // Allow a sentence to begin with a quote or opening bracket.
        while (content < line.length() && ("\"'„“«([{".indexOf(line.charAt(content)) >= 0
                || space(line.charAt(content)))) content++;
        if (content < line.length()) nextLetter = line.charAt(content);

        if (mark == '.') {
            // Inline numbering belongs to the instruction: "1. Wymieszaj składniki".
            if (LIST_NUMBER.matcher(line.substring(start, punctuation).trim()).matches()) return false;
            // Do not split decimals or dots within an ordinary word, URL or email address.
            // A missing space is accepted before an uppercase letter, e.g. "Wymieszaj.Piecz".
            if (next == end) {
                if (!Character.isUpperCase(nextLetter)) return false;
                int tokenStart = punctuation;
                while (tokenStart > start && !space(line.charAt(tokenStart - 1))) tokenStart--;
                String token = line.substring(tokenStart, punctuation).toLowerCase(Locale.ROOT);
                if (token.contains("://") || token.contains("@") || token.startsWith("www.")) return false;
            }
            Matcher word = WORD_END.matcher(line.substring(start, punctuation));
            if (word.find()) {
                String abbreviation = word.group().toLowerCase(Locale.ROOT);
                if (PREFIXES.contains(abbreviation)) return false;
                // "15 min. na małym ogniu" stays whole; "15 min. Odcedź" becomes two steps.
                if (ABBREVIATIONS.contains(abbreviation)
                        && (Character.isLowerCase(nextLetter) || Character.isDigit(nextLetter))) return false;
            }
        } else if (mark == '…' && Character.isLowerCase(nextLetter)) {
            return false;
        }
        // Avoid making a separate step for punctuation only.
        return !line.substring(start, punctuation).trim().isEmpty();
    }

    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    private static void append(List<String> steps, String candidate) {
        String step = candidate.trim();
        if (!step.isEmpty()) steps.add(step);
    }
}
