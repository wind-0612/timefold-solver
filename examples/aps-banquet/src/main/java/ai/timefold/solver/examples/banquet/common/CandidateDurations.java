package ai.timefold.solver.examples.banquet.common;

import java.util.Arrays;

/** Lookup and summary operations on candidate resources and their processing times. */
public final class CandidateDurations {

    private CandidateDurations() {
    }

    /**
     * @param resource the resource index
     * @param candidateResources the candidate resource indices
     * @param candidateDurations the duration per candidate resource
     * @return the duration on the resource
     * @throws IllegalArgumentException when the resource is not a candidate resource
     */
    public static int durationFor(int resource, int[] candidateResources, int[] candidateDurations) {
        for (var c = 0; c < candidateResources.length; c++) {
            if (candidateResources[c] == resource) {
                return candidateDurations[c];
            }
        }
        throw new IllegalArgumentException(
                "The resource (%d) is not one of its candidateResources (%s)."
                        .formatted(resource, Arrays.toString(candidateResources)));
    }

    /**
     * @param resource the resource index
     * @param candidateResources the candidate resource indices
     * @param candidateDurations the duration per candidate resource
     * @param fallback the value to return when the resource is not a candidate resource
     * @return the duration on the resource, or the fallback
     */
    public static int durationOrFallback(int resource, int[] candidateResources, int[] candidateDurations,
            int fallback) {
        for (var c = 0; c < candidateResources.length; c++) {
            if (candidateResources[c] == resource) {
                return candidateDurations[c];
            }
        }
        return fallback;
    }

    /**
     * @param candidateDurations the duration per candidate resource
     * @return the smallest duration
     */
    public static int minimumDuration(int[] candidateDurations) {
        var minimum = Integer.MAX_VALUE;
        for (var duration : candidateDurations) {
            minimum = Math.min(minimum, duration);
        }
        return minimum;
    }

    /**
     * @param candidateDurations the duration per candidate resource
     * @return the largest duration
     */
    public static int maximumDuration(int[] candidateDurations) {
        var maximum = 0;
        for (var duration : candidateDurations) {
            maximum = Math.max(maximum, duration);
        }
        return maximum;
    }
}
