package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.TagObjectType;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The resolved constraint tree for one generation request (design §4, T2.1): a root object
 * type plus the list of {@link BodyRequirement}s the generated graph must satisfy.
 *
 * <p>Two faculties, both read-only views over the same data:
 * <ul>
 *   <li><b>Bias hints</b> — creators call {@link #constraintsOn(TagObjectType)} /
 *       {@link #constraintsOn(TagObjectType, ConstraintKey)} at their seams to nudge rolls.</li>
 *   <li><b>Validation</b> — the validator walks {@link #requirements()} against the finished
 *       entity graph.</li>
 * </ul>
 *
 * <p>{@link #unconstrained(TagObjectType)} (or a {@code null} reference) means today's pure-random
 * behaviour; every creator must treat it as a no-op (T3.5).
 *
 * <p>Build via {@link #builder(TagObjectType)}. The builder enforces D6 (admissibility) and D7
 * (homogeneous stacks); physics is never checked here (D3).
 */
public final class GenerationConstraints {

    private final TagObjectType rootType;
    private final List<BodyRequirement> requirements;

    private GenerationConstraints(TagObjectType rootType, List<BodyRequirement> requirements) {
        this.rootType = rootType;
        this.requirements = List.copyOf(requirements);
    }

    /** No requirements — the generator behaves exactly as it does with no tags at all. */
    public static GenerationConstraints unconstrained(TagObjectType rootType) {
        return new GenerationConstraints(rootType, List.of());
    }

    public static Builder builder(TagObjectType rootType) {
        return new Builder(rootType);
    }

    /** Null-safe check creators can use at their seams: {@code if (isEmpty(c)) return;}. */
    public static boolean isEmpty(GenerationConstraints constraints) {
        return constraints == null || constraints.requirements.isEmpty();
    }

    public TagObjectType rootType() {
        return rootType;
    }

    public List<BodyRequirement> requirements() {
        return requirements;
    }

    public boolean isEmpty() {
        return requirements.isEmpty();
    }

    /** Requirements whose target is exactly {@code type}. */
    public List<BodyRequirement> requirementsTargeting(TagObjectType type) {
        return requirements.stream().filter(r -> r.targetType() == type).toList();
    }

    /**
     * True if the search has to care about bodies of {@code type}: some requirement targets
     * that type, or targets something generated <em>beneath</em> it (a MOON requirement
     * touches PLANET, because the host must be chosen with the moon in mind — §9b/T4).
     */
    public boolean touches(TagObjectType type) {
        return requirements.stream().anyMatch(r ->
                r.targetType() == type || r.targetType().isDescendantOf(type));
    }

    /**
     * Every constraint, across all requirements, that is evaluated on bodies of
     * {@code bodyType} — the flat view a creator wants at a bias seam
     * (see {@link BodyRequirement#constraintsOn(TagObjectType)}).
     */
    public List<ConstraintSpec> constraintsOn(TagObjectType bodyType) {
        return requirements.stream()
                .flatMap(r -> r.constraintsOn(bodyType).stream())
                .toList();
    }

    /** {@link #constraintsOn(TagObjectType)} narrowed to one key. */
    public List<ConstraintSpec> constraintsOn(TagObjectType bodyType, ConstraintKey key) {
        return constraintsOn(bodyType).stream().filter(c -> c.key() == key).toList();
    }

    /** All constraints of a key, regardless of body. */
    public Stream<ConstraintSpec> constraints(ConstraintKey key) {
        return requirements.stream()
                .flatMap(r -> r.constraints().stream())
                .filter(c -> c.key() == key);
    }

    @Override
    public String toString() {
        return "GenerationConstraints{root=" + rootType + ", requirements="
                + requirements.stream().map(BodyRequirement::label).toList() + "}";
    }

    // ---------------------------------------------------------------------------------------

    /**
     * Assembles requirements from resolved {@link Tag} entities (or raw specs), applying the
     * request-shape rules:
     * <ul>
     *   <li><b>D6</b> — each tag's object type must be the root or below it, else
     *       {@link GenerationConstraintException.Reason#INADMISSIBLE_TAG}.</li>
     *   <li><b>D7</b> — all tags in one stack must share an object type, else
     *       {@link GenerationConstraintException.Reason#HETEROGENEOUS_STACK}.</li>
     *   <li>An empty stack is {@link GenerationConstraintException.Reason#EMPTY_STACK}.</li>
     * </ul>
     * Requirements are indexed in the order they are added, mirroring the request's
     * {@code tags} array so the response envelope can report per position.
     */
    public static final class Builder {

        private final TagObjectType rootType;
        private final List<BodyRequirement> requirements = new ArrayList<>();

        private Builder(TagObjectType rootType) {
            if (rootType == null) {
                throw new IllegalArgumentException("rootType is required");
            }
            this.rootType = rootType;
        }

        /** One plain tag → one requirement. */
        public Builder tag(Tag tag) {
            return stack(List.of(tag));
        }

        /** A stack of tags → one requirement that a single body must satisfy in full (D5/D7). */
        public Builder stack(List<Tag> tags) {
            if (tags == null || tags.isEmpty()) {
                throw new GenerationConstraintException(
                        GenerationConstraintException.Reason.EMPTY_STACK,
                        "stack at position " + requirements.size() + " has no tags");
            }
            TagObjectType target = tags.get(0).getObjectType();
            for (Tag t : tags) {
                if (t.getObjectType() != target) {
                    throw new GenerationConstraintException(
                            GenerationConstraintException.Reason.HETEROGENEOUS_STACK,
                            "stack " + names(tags) + " mixes " + target + " and " + t.getObjectType()
                                    + " tags; all tags in a stack must share an object type");
                }
            }
            List<ConstraintSpec> specs = tags.stream()
                    .flatMap(t -> t.getConstraints().stream())
                    .map(ConstraintSpec::from)
                    .toList();
            return requirement(target, names(tags), specs);
        }

        /** Raw form, for tests and for callers that already hold specs (e.g. E3 overrides). */
        public Builder requirement(TagObjectType targetType, List<String> tagNames,
                                   List<ConstraintSpec> constraints) {
            if (!targetType.isAdmissibleUnder(rootType)) {
                throw new GenerationConstraintException(
                        GenerationConstraintException.Reason.INADMISSIBLE_TAG,
                        "tag " + tagNames + " applies to " + targetType + ", request is " + rootType);
            }
            requirements.add(new BodyRequirement(requirements.size(), targetType, tagNames, constraints));
            return this;
        }

        public GenerationConstraints build() {
            return new GenerationConstraints(rootType, requirements);
        }

        private static List<String> names(List<Tag> tags) {
            return tags.stream().map(Tag::getName).toList();
        }
    }
}
