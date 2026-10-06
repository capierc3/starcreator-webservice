package com.brickroad.starcreator_webservice.enums;

/**
 * How a {@link ConstraintKey} primitive compares its scalar {@code value} operand against the
 * generated body (design §5).
 *
 * <ul>
 *   <li>{@link #EQ} / {@link #GTE} / {@link #LTE} — scalar comparison (counts, thresholds).
 *       A bounded numeric range is expressed as two rows ({@code GTE} + {@code LTE}).</li>
 *   <li>{@link #IN} — membership in a comma-separated set carried in {@code value}.</li>
 *   <li>{@link #REQUIRE_PRESENCE} — the only value-less operator; the feature must simply be
 *       present (e.g. rings).</li>
 * </ul>
 */
public enum ConstraintOperator {
    EQ,
    GTE,
    LTE,
    IN,
    REQUIRE_PRESENCE
}
