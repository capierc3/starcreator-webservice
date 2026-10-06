package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;

import java.util.List;

/**
 * "One body of {@link #targetType} must satisfy all of these constraints" — the unit the
 * request's tag list resolves to (design D5/D6). A plain tag yields one requirement; a stack
 * ({@code ["Hot Jupiter", "Ringed"]}) yields one requirement whose constraints are the union
 * of its tags'. Requirements are satisfied <em>existentially</em> and independently: two
 * requirements may be met by the same body or by different ones.
 *
 * <p>{@code targetType} is the tag's own object type, which under D6 is the request root or
 * a descendant of it; the engine walks from the root to bodies of that type.
 *
 * @param index       position in the request's {@code tags} array — used to report back
 * @param targetType  the body type that must satisfy the constraints
 * @param tags        the tag names that make up this requirement (one, or a stack)
 * @param constraints the merged constraint primitives (AND)
 */
public record BodyRequirement(int index, TagObjectType targetType,
                              List<String> tags, List<ConstraintSpec> constraints) {

    public BodyRequirement {
        if (targetType == null) {
            throw new IllegalArgumentException("targetType is required");
        }
        tags = List.copyOf(tags);
        constraints = List.copyOf(constraints);
        for (ConstraintSpec c : constraints) {
            if (!c.scope().isValidFor(targetType)) {
                throw new GenerationConstraintException(
                        GenerationConstraintException.Reason.INVALID_CONSTRAINT,
                        "scope " + c.scope() + " is not below a " + targetType + " tag (" + tags + ")");
            }
        }
    }

    /** True if this is a stack of several tags rather than a single tag. */
    public boolean isStack() {
        return tags.size() > 1;
    }

    /** Constraints declared with exactly this scope. */
    public List<ConstraintSpec> constraintsAt(ConstraintScope scope) {
        return constraints.stream().filter(c -> c.scope() == scope).toList();
    }

    /** Constraints of this key, any scope. */
    public List<ConstraintSpec> constraints(ConstraintKey key) {
        return constraints.stream().filter(c -> c.key() == key).toList();
    }

    /**
     * Constraints that are evaluated on bodies of {@code bodyType}: {@code SELF} rows when
     * {@code bodyType == targetType}, {@code CHILD_X} rows when {@code X == bodyType}, and
     * {@code ANY_BODY} rows always. This is what a creator asks at its bias seam.
     */
    public List<ConstraintSpec> constraintsOn(TagObjectType bodyType) {
        return constraints.stream()
                .filter(c -> c.scope() == ConstraintScope.ANY_BODY
                        || c.resolveTarget(targetType) == bodyType)
                .toList();
    }

    /** Human-readable label for reports / logs, e.g. {@code [Hot Jupiter + Ringed]}. */
    public String label() {
        return String.join(" + ", tags);
    }
}
