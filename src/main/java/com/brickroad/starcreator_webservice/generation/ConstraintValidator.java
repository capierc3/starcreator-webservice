package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.LiquidInventory;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.enums.VolatileType;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The validation faculty of {@link GenerationConstraints} (design §4 step 3, T2.3): given a
 * finished entity graph, decide per {@link BodyRequirement} whether <em>some</em> body of its
 * target type satisfies every constraint, and which one.
 *
 * <p>Purely observational — it never mutates the graph, never fabricates a value, and never
 * throws on physics (D3). It is generic over body kind via {@link BodyView} (E3), so the same
 * engine serves a SYSTEM root, a PLANET root or a MOON root, and will serve the E3 custom
 * builder's hard overrides unchanged.
 *
 * <p>Semantics (design D5/D6, §5):
 * <ul>
 *   <li>A requirement's <b>candidates</b> are the root itself if the root is the target type,
 *       otherwise every descendant of that type. The first candidate that meets all
 *       constraints is bound; requirements are independent (overlap allowed).</li>
 *   <li>{@code SELF} constraints are checked on the candidate.</li>
 *   <li>{@code CHILD_X} constraints are checked on the candidate's descendants of type X:
 *       {@code REQUIRE_BODY_COUNT} counts them; every other key requires <em>at least one</em>
 *       of them to pass.</li>
 *   <li>{@code ANY_BODY} is the same over the candidate <em>and</em> all its descendants.</li>
 * </ul>
 */
@Component
public class ConstraintValidator {

    /** Validate the whole graph under {@code root} (a StarSystem, Planet, Moon, …). */
    public ValidationReport validate(Object root, GenerationConstraints constraints) {
        return validate(BodyView.of(root), constraints);
    }

    public ValidationReport validate(BodyView root, GenerationConstraints constraints) {
        if (GenerationConstraints.isEmpty(constraints)) {
            return new ValidationReport(List.of());
        }
        List<ValidationReport.RequirementResult> results = new ArrayList<>();
        for (BodyRequirement req : constraints.requirements()) {
            Optional<BodyView> bound = candidates(root, req.targetType())
                    .filter(body -> satisfies(body, req))
                    .findFirst();
            results.add(new ValidationReport.RequirementResult(
                    req, bound.isPresent(), bound.map(BodyView::ref).orElse(null)));
        }
        return new ValidationReport(results);
    }

    /** True if this one body meets every constraint of the requirement. */
    public boolean satisfies(BodyView body, BodyRequirement req) {
        return req.constraints().stream().allMatch(c -> check(body, c));
    }

    /**
     * Evaluate one constraint against a body of the requirement's target type. Exposed so a
     * creator can ask "would this candidate pass?" mid-build (§9b), without a full report.
     */
    public boolean check(BodyView body, ConstraintSpec c) {
        boolean isCount = c.key() == ConstraintKey.REQUIRE_BODY_COUNT;
        if (c.scope() == ConstraintScope.SELF) {
            // "count of SELF" is degenerate — there is exactly one body
            return isCount ? compareCount(1, c) : test(body, c);
        }
        TagObjectType wanted = c.scope().childType(); // null for ANY_BODY
        Stream<BodyView> pool = c.scope() == ConstraintScope.ANY_BODY
                ? Stream.concat(Stream.of(body), body.descendants())
                : body.descendants(wanted);
        return isCount ? compareCount(pool.count(), c) : pool.anyMatch(b -> test(b, c));
    }

    // ---------------------------------------------------------------------------------------

    private static Stream<BodyView> candidates(BodyView root, TagObjectType target) {
        return root.type() == target ? Stream.of(root) : root.descendants(target);
    }

    /** The per-primitive predicate on a single body (no scope logic here). */
    private static boolean test(BodyView b, ConstraintSpec c) {
        return switch (c.key()) {
            case REQUIRE_BODY_TYPE -> {
                Set<String> wanted = lower(c.values());
                yield b.typeNames().stream().map(ConstraintValidator::lower).anyMatch(wanted::contains);
            }
            case REQUIRE_HABITABILITY -> b.habitabilityClass() != null
                    && c.values().contains(b.habitabilityClass().name());
            case REQUIRE_COLONIZATION -> b.colonizationSuitability() != null
                    && c.values().contains(b.colonizationSuitability().name());
            case REQUIRE_WATER -> isWater(b.volatileType())
                    && inventoryAtLeast(b.liquidInventory(), c.value());
            case REQUIRE_RINGS -> b.hasRings();
            case REQUIRE_BODY_COUNT -> throw new IllegalStateException("counts are handled in check()");
        };
    }

    private static boolean compareCount(long actual, ConstraintSpec c) {
        int wanted = c.intValue();
        return switch (c.operator()) {
            case EQ -> actual == wanted;
            case GTE -> actual >= wanted;
            case LTE -> actual <= wanted;
            default -> throw new IllegalStateException(c.operator() + " is not a count operator");
        };
    }

    private static boolean isWater(String volatileType) {
        return volatileType != null && VolatileType.WATER.name().equalsIgnoreCase(volatileType.trim());
    }

    /** {@link LiquidInventory} is declared in ascending order, so ordinal compare is the threshold. */
    private static boolean inventoryAtLeast(String actual, String threshold) {
        if (actual == null) {
            return false;
        }
        try {
            LiquidInventory have = LiquidInventory.valueOf(actual.trim().toUpperCase(Locale.ROOT));
            LiquidInventory min = LiquidInventory.valueOf(threshold.trim().toUpperCase(Locale.ROOT));
            return have.ordinal() >= min.ordinal();
        } catch (IllegalArgumentException unknownName) {
            return false;
        }
    }

    private static Set<String> lower(List<String> values) {
        return values.stream().map(ConstraintValidator::lower).collect(Collectors.toSet());
    }

    private static String lower(String s) {
        return s.trim().toLowerCase(Locale.ROOT);
    }
}
