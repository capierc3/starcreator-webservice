package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.generation.GenerationConstraintException.Reason;
import com.brickroad.starcreator_webservice.repository.TagRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Step 1 of the generation pipeline (design §4, T2.2): turn a request's
 * {@code objectType} + {@code tags: [string | string[]]} into a {@link GenerationConstraints}.
 *
 * <p>Everything that can go wrong here is a client error and surfaces as a
 * {@link GenerationConstraintException} with a {@link Reason} (→ HTTP 400, design §8):
 * unknown object type, unknown or disabled tag, malformed {@code tags} shape, and — delegated to
 * the builder — D6 admissibility, D7 stack homogeneity. Finally the <b>R2 satisfiability
 * pre-check</b> rejects requirements that are contradictory <em>on their face</em>; physics is
 * never judged here (D3).
 *
 * <p>Tag names are matched case-insensitively against {@code ref.tag.name}; disabled tags are
 * invisible. Object types accept the enum names and the API aliases ({@code "SolarSystem"},
 * {@code "StarSystem"}, …).
 */
@Service
public class TagResolutionService {

    /** API spellings of the request {@code objectType}, lower-cased. */
    private static final Map<String, TagObjectType> OBJECT_TYPE_ALIASES = Map.ofEntries(
            Map.entry("solarsystem", TagObjectType.SYSTEM),
            Map.entry("starsystem", TagObjectType.SYSTEM),
            Map.entry("system", TagObjectType.SYSTEM),
            Map.entry("star", TagObjectType.STAR),
            Map.entry("planet", TagObjectType.PLANET),
            Map.entry("moon", TagObjectType.MOON),
            Map.entry("belt", TagObjectType.BELT),
            Map.entry("asteroid", TagObjectType.ASTEROID),
            Map.entry("sector", TagObjectType.SECTOR));

    /** Types the generator can actually produce as a request root in v1 (§8 matrix rows). */
    private static final Set<TagObjectType> GENERATABLE_ROOTS = Set.of(
            TagObjectType.SYSTEM, TagObjectType.STAR, TagObjectType.PLANET,
            TagObjectType.BELT, TagObjectType.MOON);

    private final TagRepository tagRepository;

    public TagResolutionService(TagRepository tagRepository) {
        this.tagRepository = tagRepository;
    }

    // -- public API ---------------------------------------------------------------------------

    /**
     * Resolve the raw request shape: {@code objectType} as sent, {@code tags} as Jackson
     * delivers {@code [string | string[]]} (a {@code List} whose elements are {@code String} or
     * {@code List<String>}). {@code null} / empty tags → unconstrained.
     */
    @Transactional(readOnly = true)
    public GenerationConstraints resolve(String objectType, List<?> tags) {
        return resolve(parseObjectType(objectType), normalize(tags));
    }

    /** Typed form: every inner list is one stack (a single-tag stack is a plain tag). */
    @Transactional(readOnly = true)
    public GenerationConstraints resolve(TagObjectType root, List<List<String>> stacks) {
        if (!GENERATABLE_ROOTS.contains(root)) {
            throw new GenerationConstraintException(Reason.UNKNOWN_OBJECT_TYPE,
                    root + " cannot be generated directly; use one of " + GENERATABLE_ROOTS);
        }
        if (stacks == null || stacks.isEmpty()) {
            return GenerationConstraints.unconstrained(root);
        }

        Map<String, Tag> catalogue = enabledTagsByLowerName();
        GenerationConstraints.Builder builder = GenerationConstraints.builder(root);
        for (int i = 0; i < stacks.size(); i++) {
            List<String> names = stacks.get(i);
            if (names == null || names.isEmpty()) {
                throw new GenerationConstraintException(Reason.EMPTY_STACK,
                        "tags[" + i + "] is an empty stack");
            }
            List<Tag> resolved = new ArrayList<>(names.size());
            for (String name : names) {
                resolved.add(lookup(name, i, catalogue, root));
            }
            builder.stack(resolved);
        }
        GenerationConstraints constraints = builder.build();
        constraints.requirements().forEach(TagResolutionService::requireSatisfiableOnItsFace);
        return constraints;
    }

    /** Parse the request's {@code objectType}; enum names and API aliases, case-insensitive. */
    public static TagObjectType parseObjectType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new GenerationConstraintException(Reason.UNKNOWN_OBJECT_TYPE,
                    "objectType is required; one of " + apiObjectTypeNames());
        }
        TagObjectType t = OBJECT_TYPE_ALIASES.get(raw.trim().toLowerCase(Locale.ROOT));
        if (t == null) {
            throw new GenerationConstraintException(Reason.UNKNOWN_OBJECT_TYPE,
                    "unknown objectType '" + raw + "'; one of " + apiObjectTypeNames());
        }
        return t;
    }

    /** The spellings a client may send — for 400 bodies and OpenAPI docs. */
    public static List<String> apiObjectTypeNames() {
        return List.of("SolarSystem", "Star", "Planet", "Moon", "Belt");
    }

    // -- request shape ------------------------------------------------------------------------

    /**
     * {@code [string | string[]]} → list of stacks. A bare string becomes a one-element stack;
     * anything else (null element, nested deeper than one level, non-string member) is
     * {@link Reason#MALFORMED_REQUEST}.
     */
    static List<List<String>> normalize(List<?> tags) {
        if (tags == null) {
            return List.of();
        }
        List<List<String>> stacks = new ArrayList<>(tags.size());
        for (int i = 0; i < tags.size(); i++) {
            Object element = tags.get(i);
            if (element instanceof String s) {
                stacks.add(List.of(s));
            } else if (element instanceof List<?> inner) {
                List<String> stack = new ArrayList<>(inner.size());
                for (Object member : inner) {
                    if (!(member instanceof String s)) {
                        throw new GenerationConstraintException(Reason.MALFORMED_REQUEST,
                                "tags[" + i + "] must contain only tag names (one level of nesting)");
                    }
                    stack.add(s);
                }
                stacks.add(stack);
            } else {
                throw new GenerationConstraintException(Reason.MALFORMED_REQUEST,
                        "tags[" + i + "] must be a tag name or an array of tag names");
            }
        }
        return stacks;
    }

    // -- lookup -------------------------------------------------------------------------------

    private Map<String, Tag> enabledTagsByLowerName() {
        Map<String, Tag> byName = new HashMap<>();
        for (Tag t : tagRepository.findByEnabledTrue()) {
            byName.put(t.getName().toLowerCase(Locale.ROOT), t);
        }
        return byName;
    }

    private static Tag lookup(String name, int position, Map<String, Tag> catalogue, TagObjectType root) {
        if (name == null || name.isBlank()) {
            throw new GenerationConstraintException(Reason.MALFORMED_REQUEST,
                    "tags[" + position + "] contains a blank tag name");
        }
        Tag tag = catalogue.get(name.trim().toLowerCase(Locale.ROOT));
        if (tag == null) {
            throw new GenerationConstraintException(Reason.UNKNOWN_TAG,
                    "unknown tag '" + name + "' at tags[" + position + "]; available for "
                            + root + ": " + admissibleNames(catalogue, root));
        }
        return tag;
    }

    /** Sorted names of the enabled tags a request rooted at {@code root} could use (D6). */
    private static List<String> admissibleNames(Map<String, Tag> catalogue, TagObjectType root) {
        return catalogue.values().stream()
                .filter(t -> t.getObjectType().isAdmissibleUnder(root))
                .map(Tag::getName)
                .collect(Collectors.toCollection(TreeSet::new))
                .stream().toList();
    }

    // -- R2: syntactic satisfiability pre-check -----------------------------------------------

    /**
     * Reject a requirement whose constraints contradict each other on their face. Only three
     * shapes are detected, all within one {@code (key, scope)} group of a single requirement
     * (design R2 scope-down, confirmed 2026-10-06):
     * <ol>
     *   <li>two {@code EQ} counts with different values;</li>
     *   <li>{@code IN} sets whose intersection is empty;</li>
     *   <li>a {@code GTE} bound above an {@code LTE} bound (counts and water thresholds).</li>
     * </ol>
     * Anything else — including every physics-level conflict — is left to best-effort
     * generation and the envelope report (D3).
     */
    static void requireSatisfiableOnItsFace(BodyRequirement req) {
        Map<GroupKey, List<ConstraintSpec>> groups = new LinkedHashMap<>();
        for (ConstraintSpec c : req.constraints()) {
            groups.computeIfAbsent(new GroupKey(c.key(), c.scope()), k -> new ArrayList<>()).add(c);
        }
        for (Map.Entry<GroupKey, List<ConstraintSpec>> e : groups.entrySet()) {
            List<ConstraintSpec> specs = e.getValue();
            if (specs.size() < 2) {
                continue;
            }
            String where = e.getKey().key() + "@" + e.getKey().scope() + " in " + req.label();
            checkEqualities(specs, where);
            checkSetIntersection(specs, where);
            checkBounds(specs, where);
        }
    }

    private record GroupKey(ConstraintKey key, ConstraintScope scope) {
    }

    private static void checkEqualities(List<ConstraintSpec> specs, String where) {
        Set<Integer> eqValues = specs.stream()
                .filter(c -> c.operator() == ConstraintOperator.EQ)
                .map(ConstraintSpec::intValue)
                .collect(Collectors.toSet());
        if (eqValues.size() > 1) {
            throw contradiction(where + " requires a count equal to each of " + eqValues);
        }
    }

    private static void checkSetIntersection(List<ConstraintSpec> specs, String where) {
        Optional<Set<String>> intersection = specs.stream()
                .filter(c -> c.operator() == ConstraintOperator.IN)
                .map(c -> c.values().stream().map(v -> v.toLowerCase(Locale.ROOT)).collect(Collectors.toSet()))
                .reduce((a, b) -> {
                    Set<String> both = new HashSet<>(a);
                    both.retainAll(b);
                    return both;
                });
        if (intersection.isPresent() && intersection.get().isEmpty()) {
            throw contradiction(where + " requires membership in disjoint sets");
        }
    }

    private static void checkBounds(List<ConstraintSpec> specs, String where) {
        ConstraintKey key = specs.get(0).key();
        Optional<Integer> lower = specs.stream()
                .filter(c -> c.operator() == ConstraintOperator.GTE)
                .map(c -> rank(key, c)).max(Integer::compare);
        Optional<Integer> upper = specs.stream()
                .filter(c -> c.operator() == ConstraintOperator.LTE)
                .map(c -> rank(key, c)).min(Integer::compare);
        Optional<Integer> exact = specs.stream()
                .filter(c -> c.operator() == ConstraintOperator.EQ)
                .map(c -> rank(key, c)).findFirst();
        if (lower.isPresent() && upper.isPresent() && lower.get() > upper.get()) {
            throw contradiction(where + " has lower bound above upper bound");
        }
        if (exact.isPresent() && ((lower.isPresent() && exact.get() < lower.get())
                || (upper.isPresent() && exact.get() > upper.get()))) {
            throw contradiction(where + " fixes a value outside its own bounds");
        }
    }

    /** A comparable rank for an ordered operand: counts are themselves, inventories their ordinal. */
    private static int rank(ConstraintKey key, ConstraintSpec c) {
        return key == ConstraintKey.REQUIRE_WATER
                ? com.brickroad.starcreator_webservice.enums.LiquidInventory.valueOf(c.value()).ordinal()
                : c.intValue();
    }

    private static GenerationConstraintException contradiction(String message) {
        return new GenerationConstraintException(Reason.CONTRADICTORY_TAGS, message);
    }
}
