package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.TagConstraint;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.ColonizationSuitability;
import com.brickroad.starcreator_webservice.enums.HabitabilityClass;
import com.brickroad.starcreator_webservice.enums.LiquidInventory;
import com.brickroad.starcreator_webservice.enums.TagObjectType;

import java.util.Arrays;
import java.util.List;

/**
 * One validated, immutable constraint primitive — the in-memory twin of a
 * {@link TagConstraint} row, decoupled from JPA so the creators and validator never touch
 * entities. Construction enforces the key ↔ operator ↔ operand rules recorded in the V2
 * migration header; a malformed row fails fast as a
 * {@link GenerationConstraintException.Reason#INVALID_CONSTRAINT}.
 *
 * @param key      the code-known primitive
 * @param scope    which body (relative to the owning requirement's target) it is checked on
 * @param operator how {@code value} is compared
 * @param value    the raw scalar operand ({@code null} only for {@code REQUIRE_PRESENCE})
 */
public record ConstraintSpec(ConstraintKey key, ConstraintScope scope,
                             ConstraintOperator operator, String value) {

    public ConstraintSpec {
        if (key == null || scope == null || operator == null) {
            throw invalid("key, scope and operator are required");
        }
        if (!key.accepts(operator)) {
            throw invalid(key + " does not accept operator " + operator
                    + " (allowed: " + key.allowedOperators() + ")");
        }
        boolean hasValue = value != null && !value.isBlank();
        if (operator == ConstraintOperator.REQUIRE_PRESENCE) {
            if (hasValue) {
                throw invalid(key + " with REQUIRE_PRESENCE must not carry a value, got '" + value + "'");
            }
        } else if (!hasValue) {
            throw invalid(key + " with " + operator + " requires a value");
        }
        switch (key) {
            case REQUIRE_BODY_COUNT -> {
                try {
                    if (Integer.parseInt(value.trim()) < 0) {
                        throw invalid("REQUIRE_BODY_COUNT value must be >= 0, got " + value);
                    }
                } catch (NumberFormatException e) {
                    throw invalid("REQUIRE_BODY_COUNT value must be an integer, got '" + value + "'");
                }
            }
            case REQUIRE_HABITABILITY -> requireEnumNames(key, value, HabitabilityClass.class);
            case REQUIRE_COLONIZATION -> requireEnumNames(key, value, ColonizationSuitability.class);
            case REQUIRE_WATER -> requireEnumNames(key, value, LiquidInventory.class);
            default -> { }
        }
        value = hasValue ? value.trim() : null;
    }

    /** Every comma-separated member must be a constant of {@code enumType} (exact name). */
    private static <E extends Enum<E>> void requireEnumNames(ConstraintKey key, String raw, Class<E> enumType) {
        for (String member : raw.split(",")) {
            String name = member.trim();
            if (name.isEmpty()) {
                continue;
            }
            try {
                Enum.valueOf(enumType, name);
            } catch (IllegalArgumentException e) {
                throw invalid(key + " value '" + name + "' is not a " + enumType.getSimpleName());
            }
        }
    }

    /** Build from a persisted row. */
    public static ConstraintSpec from(TagConstraint row) {
        return new ConstraintSpec(row.getConstraintKey(), row.getScope(), row.getOperator(), row.getValue());
    }

    /** The {@code IN} set members (comma-split, trimmed); empty for value-less constraints. */
    public List<String> values() {
        if (value == null) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    /** The integer operand; only meaningful for {@code REQUIRE_BODY_COUNT}. */
    public int intValue() {
        return Integer.parseInt(value);
    }

    /**
     * The body type this constraint is evaluated against when its requirement targets
     * {@code targetType}; {@code null} means "any body at any depth" ({@code ANY_BODY}).
     */
    public TagObjectType resolveTarget(TagObjectType targetType) {
        return scope.resolveTarget(targetType);
    }

    private static GenerationConstraintException invalid(String message) {
        return new GenerationConstraintException(
                GenerationConstraintException.Reason.INVALID_CONSTRAINT, message);
    }
}
