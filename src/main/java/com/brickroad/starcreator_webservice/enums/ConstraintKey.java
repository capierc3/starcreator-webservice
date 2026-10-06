package com.brickroad.starcreator_webservice.enums;

import java.util.EnumSet;
import java.util.Set;

/**
 * The fixed, code-known vocabulary of constraint primitives that compose a {@code Tag}
 * (design D1: primitive-composition). A new <em>tag</em> is data only; a new
 * <em>primitive kind</em> is code (a new value here plus its bias hook + validator).
 *
 * <p>All six are scope-parameterized (see {@link ConstraintScope}). Each primitive knows
 * how to interpret the scalar {@code value} operand carried on a constraint row, and which
 * {@link ConstraintOperator}s it accepts (the V2 migration header is the source of truth):
 * <ul>
 *   <li>{@link #REQUIRE_BODY_TYPE} — a body whose {@code *_type_ref} name/code is in a set
 *       ({@code IN}, comma-separated).</li>
 *   <li>{@link #REQUIRE_HABITABILITY} — habitability class in a set
 *       ({@code IN}, {@link HabitabilityClass} names).</li>
 *   <li>{@link #REQUIRE_COLONIZATION} — colonization suitability in a set
 *       ({@code IN}, {@link ColonizationSuitability} names).</li>
 *   <li>{@link #REQUIRE_WATER} — {@link LiquidInventory} at or above a threshold
 *       ({@code GTE}); the volatile must be water.</li>
 *   <li>{@link #REQUIRE_RINGS} — the body has rings ({@code REQUIRE_PRESENCE}, no value).</li>
 *   <li>{@link #REQUIRE_BODY_COUNT} — count of scoped bodies compared to an integer
 *       ({@code EQ}/{@code GTE}/{@code LTE}); a bounded range is two rows.</li>
 * </ul>
 */
public enum ConstraintKey {
    REQUIRE_BODY_TYPE(EnumSet.of(ConstraintOperator.IN)),
    REQUIRE_HABITABILITY(EnumSet.of(ConstraintOperator.IN)),
    REQUIRE_COLONIZATION(EnumSet.of(ConstraintOperator.IN)),
    REQUIRE_WATER(EnumSet.of(ConstraintOperator.GTE)),
    REQUIRE_RINGS(EnumSet.of(ConstraintOperator.REQUIRE_PRESENCE)),
    REQUIRE_BODY_COUNT(EnumSet.of(ConstraintOperator.EQ, ConstraintOperator.GTE, ConstraintOperator.LTE));

    private final Set<ConstraintOperator> allowedOperators;

    ConstraintKey(Set<ConstraintOperator> allowedOperators) {
        this.allowedOperators = allowedOperators;
    }

    /** The operators this primitive accepts on a constraint row. */
    public Set<ConstraintOperator> allowedOperators() {
        return allowedOperators;
    }

    public boolean accepts(ConstraintOperator operator) {
        return allowedOperators.contains(operator);
    }
}
