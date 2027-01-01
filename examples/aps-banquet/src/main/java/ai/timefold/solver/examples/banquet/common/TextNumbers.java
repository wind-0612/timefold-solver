package ai.timefold.solver.examples.banquet.common;

import java.util.ArrayList;
import java.util.List;

/** Parses whitespace-separated integer lines used by job shop instance files. */
public final class TextNumbers {

    private TextNumbers() {
    }

    /**
     * @param line the input line
     * @return the integer tokens of the line, in order
     */
    public static List<Integer> parse(String line) {
        var result = new ArrayList<Integer>();
        for (var token : line.trim().split("\\s+")) {
            if (!token.isEmpty()) {
                result.add(Integer.parseInt(token));
            }
        }
        return result;
    }

    /**
     * @param line the input line
     * @return true when the line contains exactly a positive job count and machine count
     */
    public static boolean isDimensionLine(String line) {
        var trimmed = line.trim();
        if (!trimmed.matches("\\d+\\s+\\d+")) {
            return false;
        }
        var numbers = parse(trimmed);
        return numbers.get(0) > 0 && numbers.get(1) > 0;
    }
}
