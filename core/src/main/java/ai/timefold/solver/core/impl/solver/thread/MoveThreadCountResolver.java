/*
 * Copyright 2026 the original author or authors.
 *
 * Adapted from OptaPlanner (Apache License 2.0), originally licensed under the same terms,
 * modified for ai.timefold.solver package structure.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ai.timefold.solver.core.impl.solver.thread;

import org.jspecify.annotations.Nullable;

/**
 * Resolves the phase-level {@code moveThreadCount} configuration string
 * (as configured on {@link ai.timefold.solver.core.config.localsearch.LocalSearchPhaseConfig}
 * or {@link ai.timefold.solver.core.config.constructionheuristic.ConstructionHeuristicPhaseConfig})
 * into a concrete number of move evaluation threads.
 * <p>
 * Mirrors the historical OptaPlanner behavior of the solver-level {@code moveThreadCount} resolution:
 * {@code null} or {@code "NONE"} resolve to 1, meaning single-threaded solving with unchanged behavior.
 */
public final class MoveThreadCountResolver {

    private static final String MOVE_THREAD_COUNT_NONE = "NONE";
    private static final String MOVE_THREAD_COUNT_AUTO = "AUTO";

    private MoveThreadCountResolver() {
        // No instantiation.
    }

    /**
     * @param moveThreadCountConfig null, "NONE", "AUTO" or a positive integer string
     * @return at least 1; 1 means single-threaded solving (behavior identical to no configuration)
     * @throws IllegalArgumentException if the value is neither null, "NONE", "AUTO"
     *         nor a parseable integer greater than 0
     */
    public static int resolveThreadCount(@Nullable String moveThreadCountConfig) {
        if (moveThreadCountConfig == null || moveThreadCountConfig.isBlank()
                || MOVE_THREAD_COUNT_NONE.equals(moveThreadCountConfig)) {
            return 1;
        } else if (MOVE_THREAD_COUNT_AUTO.equals(moveThreadCountConfig)) {
            // Reserve one processor for the solver thread (and the JVM).
            return Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        }
        int resolvedThreadCount;
        try {
            resolvedThreadCount = Integer.parseInt(moveThreadCountConfig);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "The moveThreadCount (%s) is neither %s, %s nor a number."
                            .formatted(moveThreadCountConfig, MOVE_THREAD_COUNT_NONE, MOVE_THREAD_COUNT_AUTO));
        }
        if (resolvedThreadCount <= 0) {
            throw new IllegalArgumentException(
                    "The moveThreadCount (%s) resolved to (%d), which is lower than 1."
                            .formatted(moveThreadCountConfig, resolvedThreadCount));
        }
        return resolvedThreadCount;
    }

}
