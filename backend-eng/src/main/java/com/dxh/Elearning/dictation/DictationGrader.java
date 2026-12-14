package com.dxh.Elearning.dictation;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Word alignment: case and punctuation do not affect this practice score. */
public final class DictationGrader {
    private DictationGrader() {}
    private static final Pattern WORD = Pattern.compile("[a-z0-9]+(?:'[a-z]+)?");
    private static final Map<String, String> CONTRACTIONS = Map.ofEntries(
            Map.entry("i'm", "i am"), Map.entry("it's", "it is"), Map.entry("that's", "that is"),
            Map.entry("we're", "we are"), Map.entry("you're", "you are"), Map.entry("they're", "they are"),
            Map.entry("don't", "do not"), Map.entry("doesn't", "does not"), Map.entry("didn't", "did not"),
            Map.entry("can't", "cannot"), Map.entry("won't", "will not"), Map.entry("isn't", "is not"),
            Map.entry("aren't", "are not"), Map.entry("i'll", "i will"), Map.entry("we'll", "we will"),
            Map.entry("you'll", "you will"), Map.entry("i've", "i have"), Map.entry("we've", "we have"));
    public record Token(String expected, String actual, String kind) {}
    public record Result(int accuracy, int correct, int expectedCount, List<Token> tokens) {}
    public static List<String> words(String input) {
        var result = new ArrayList<String>();
        var matcher = WORD.matcher(Normalizer.normalize(input == null ? "" : input, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\''));
        while (matcher.find()) result.addAll(List.of(CONTRACTIONS.getOrDefault(matcher.group(), matcher.group()).split(" ")));
        return result;
    }
    public static Result grade(String expected, String actual) {
        var a = words(expected); var b = words(actual);
        int[][] distance = new int[a.size() + 1][b.size() + 1];
        for (int i = 0; i <= a.size(); i++) distance[i][b.size()] = a.size() - i;
        for (int j = 0; j <= b.size(); j++) distance[a.size()][j] = b.size() - j;
        for (int i = a.size() - 1; i >= 0; i--) for (int j = b.size() - 1; j >= 0; j--) {
            distance[i][j] = Math.min(distance[i + 1][j] + 1, Math.min(distance[i][j + 1] + 1,
                    distance[i + 1][j + 1] + (a.get(i).equals(b.get(j)) ? 0 : 1)));
        }
        var tokens = new ArrayList<Token>(); int i = 0, j = 0, correct = 0;
        while (i < a.size() || j < b.size()) {
            if (i < a.size() && j < b.size() && distance[i][j] == distance[i + 1][j + 1] + (a.get(i).equals(b.get(j)) ? 0 : 1)) {
                boolean same = a.get(i).equals(b.get(j));
                if (same) correct++;
                tokens.add(new Token(a.get(i++), b.get(j++), same ? "CORRECT" : "WRONG"));
            } else if (i < a.size() && distance[i][j] == distance[i + 1][j] + 1) tokens.add(new Token(a.get(i++), "", "MISSING"));
            else tokens.add(new Token("", b.get(j++), "EXTRA"));
        }
        return new Result(a.isEmpty() && b.isEmpty() ? 100 : (int) Math.round(100.0 * correct / Math.max(a.size(), b.size())), correct, a.size(), tokens);
    }
}
