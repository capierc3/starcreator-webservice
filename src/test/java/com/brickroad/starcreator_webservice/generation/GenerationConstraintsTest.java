package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.entity.ref.TagConstraint;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.generation.GenerationConstraintException.Reason;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_COUNT;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_TYPE;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_HABITABILITY;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_RINGS;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_WATER;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.EQ;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.GTE;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.IN;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.REQUIRE_PRESENCE;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.ANY_BODY;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_MOON;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_STAR;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.SELF;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.ASTEROID;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.BELT;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.MOON;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.PLANET;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.STAR;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.SYSTEM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T2.1 — pure unit tests (no Spring, no DB) for the constraint model: the generation tree
 * (D6), stack rules (D7), spec validation (V2 header rules) and the seam queries creators use.
 */
class GenerationConstraintsTest {

    // -- fixtures mirroring the V2 seed tags -------------------------------------------------

    private static Tag tag(String name, TagObjectType type, TagConstraint... rows) {
        Tag t = new Tag();
        t.setName(name);
        t.setObjectType(type);
        for (TagConstraint r : rows) {
            t.addConstraint(r);
        }
        return t;
    }

    private static TagConstraint row(ConstraintKey key, ConstraintScope scope,
                                     ConstraintOperator op, String value) {
        return new TagConstraint(key, scope, op, value);
    }

    private static final Tag HABITABLE_WORLD = tag("Habitable World", PLANET,
            row(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL"));
    private static final Tag RINGED = tag("Ringed", PLANET,
            row(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null));
    private static final Tag HOT_JUPITER = tag("Hot Jupiter", PLANET,
            row(REQUIRE_BODY_TYPE, SELF, IN, "Hot Jupiter"));
    private static final Tag SINGLE_STAR = tag("Single Star", SYSTEM,
            row(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "1"));
    private static final Tag SUBSURFACE_MOON = tag("Subsurface Ocean Moon", MOON,
            row(REQUIRE_HABITABILITY, SELF, IN, "SUBSURFACE_HABITABLE"));
    private static final Tag INNER_BELT = tag("Inner Belt", BELT,
            row(REQUIRE_BODY_TYPE, SELF, IN, "INNER_ROCKY"));

    // -- D6: generation tree + admissibility matrix (§8) --------------------------------------

    @Nested
    class GenerationTree {

        @Test
        void parentsFollowTheDesignTree() {
            assertEquals(SYSTEM, STAR.parent());
            assertEquals(SYSTEM, PLANET.parent());
            assertEquals(SYSTEM, BELT.parent());
            assertEquals(PLANET, MOON.parent());
            assertEquals(BELT, ASTEROID.parent());
            assertEquals(TagObjectType.SECTOR, SYSTEM.parent());
        }

        @ParameterizedTest(name = "request {0} / tag {1} → admissible={2}")
        @CsvSource({
                // request, tag, admissible   — the §8 matrix, row by row
                "SYSTEM, SYSTEM, true", "SYSTEM, STAR, true", "SYSTEM, PLANET, true",
                "SYSTEM, BELT, true", "SYSTEM, MOON, true", "SYSTEM, ASTEROID, true",
                "STAR, SYSTEM, false", "STAR, STAR, true", "STAR, PLANET, false",
                "STAR, BELT, false", "STAR, MOON, false", "STAR, ASTEROID, false",
                "PLANET, SYSTEM, false", "PLANET, STAR, false", "PLANET, PLANET, true",
                "PLANET, BELT, false", "PLANET, MOON, true", "PLANET, ASTEROID, false",
                "BELT, SYSTEM, false", "BELT, STAR, false", "BELT, PLANET, false",
                "BELT, BELT, true", "BELT, MOON, false", "BELT, ASTEROID, true",
                "MOON, SYSTEM, false", "MOON, STAR, false", "MOON, PLANET, false",
                "MOON, BELT, false", "MOON, MOON, true", "MOON, ASTEROID, false",
        })
        void admissibilityMatrix(TagObjectType request, TagObjectType tagType, boolean admissible) {
            assertEquals(admissible, tagType.isAdmissibleUnder(request));
        }

        @Test
        void depthBelowCountsLevels() {
            assertEquals(0, SYSTEM.depthBelow(SYSTEM));
            assertEquals(1, PLANET.depthBelow(SYSTEM));
            assertEquals(2, MOON.depthBelow(SYSTEM));
            assertEquals(1, MOON.depthBelow(PLANET));
            assertEquals(-1, SYSTEM.depthBelow(PLANET));
        }
    }

    // -- ConstraintScope resolution ------------------------------------------------------------

    @Nested
    class ScopeResolution {

        @Test
        void selfResolvesToTheBoundType() {
            assertEquals(PLANET, SELF.resolveTarget(PLANET));
            assertEquals(SYSTEM, SELF.resolveTarget(SYSTEM));
        }

        @Test
        void childScopesResolveToTheirFixedType() {
            assertEquals(STAR, CHILD_STAR.resolveTarget(SYSTEM));
            assertEquals(MOON, CHILD_MOON.resolveTarget(PLANET));
            assertEquals(MOON, CHILD_MOON.resolveTarget(SYSTEM)); // "child" = descendant
        }

        @Test
        void anyBodyResolvesToNull() {
            assertEquals(null, ANY_BODY.resolveTarget(SYSTEM));
        }

        @Test
        void childScopeMustSitBelowTheBoundType() {
            assertTrue(CHILD_MOON.isValidFor(SYSTEM));
            assertTrue(CHILD_MOON.isValidFor(PLANET));
            assertFalse(CHILD_MOON.isValidFor(MOON));
            assertFalse(CHILD_STAR.isValidFor(PLANET));
            assertTrue(SELF.isValidFor(MOON));
            assertTrue(ANY_BODY.isValidFor(MOON));
        }
    }

    // -- ConstraintSpec validation (V2 header rules) -------------------------------------------

    @Nested
    class SpecValidation {

        @Test
        void acceptsEverySeedShape() {
            new ConstraintSpec(REQUIRE_BODY_TYPE, SELF, IN, "White Dwarf,Neutron Star");
            new ConstraintSpec(REQUIRE_HABITABILITY, SELF, IN, "SUBSURFACE_HABITABLE");
            new ConstraintSpec(REQUIRE_WATER, SELF, GTE, "MODERATE");
            new ConstraintSpec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null);
            new ConstraintSpec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "2");
        }

        @Test
        void rejectsOperatorTheKeyDoesNotAccept() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> new ConstraintSpec(REQUIRE_BODY_TYPE, SELF, GTE, "Gas Giant"));
            assertEquals(Reason.INVALID_CONSTRAINT, e.getReason());
        }

        @Test
        void requirePresenceMustNotCarryAValue() {
            assertThrows(GenerationConstraintException.class,
                    () -> new ConstraintSpec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, "true"));
        }

        @Test
        void valuedOperatorsRequireAValue() {
            assertThrows(GenerationConstraintException.class,
                    () -> new ConstraintSpec(REQUIRE_HABITABILITY, SELF, IN, " "));
        }

        @Test
        void bodyCountMustBeANonNegativeInteger() {
            assertThrows(GenerationConstraintException.class,
                    () -> new ConstraintSpec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "two"));
            assertThrows(GenerationConstraintException.class,
                    () -> new ConstraintSpec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "-1"));
            assertEquals(3, new ConstraintSpec(REQUIRE_BODY_COUNT, CHILD_STAR, GTE, " 3 ").intValue());
        }

        @Test
        void valuesSplitsAndTrimsTheSet() {
            ConstraintSpec c = new ConstraintSpec(REQUIRE_BODY_TYPE, SELF, IN, " Ocean Planet , Terrestrial Planet,,");
            assertEquals(List.of("Ocean Planet", "Terrestrial Planet"), c.values());
            assertEquals(List.of(), new ConstraintSpec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null).values());
        }

        @Test
        void fromEntityCopiesEveryField() {
            ConstraintSpec c = ConstraintSpec.from(row(REQUIRE_WATER, SELF, GTE, "MODERATE"));
            assertEquals(new ConstraintSpec(REQUIRE_WATER, SELF, GTE, "MODERATE"), c);
        }
    }

    // -- Builder: D6 / D7 / request shape ------------------------------------------------------

    @Nested
    class BuilderRules {

        @Test
        void theDesignExampleRequestResolves() {
            // { "objectType": "SolarSystem",
            //   "tags": [ "Habitable World", ["Hot Jupiter","Ringed"], "Inner Belt", "Single Star" ] }
            GenerationConstraints gc = GenerationConstraints.builder(SYSTEM)
                    .tag(HABITABLE_WORLD)
                    .stack(List.of(HOT_JUPITER, RINGED))
                    .tag(INNER_BELT)
                    .tag(SINGLE_STAR)
                    .build();

            assertEquals(4, gc.requirements().size());
            assertEquals(List.of(0, 1, 2, 3), gc.requirements().stream().map(BodyRequirement::index).toList());

            BodyRequirement stack = gc.requirements().get(1);
            assertTrue(stack.isStack());
            assertEquals(PLANET, stack.targetType());
            assertEquals(List.of("Hot Jupiter", "Ringed"), stack.tags());
            assertEquals(2, stack.constraints().size());
            assertEquals("Hot Jupiter + Ringed", stack.label());

            assertEquals(2, gc.requirementsTargeting(PLANET).size());
            assertEquals(1, gc.requirementsTargeting(SYSTEM).size());
            assertFalse(gc.isEmpty());
        }

        @Test
        void liftedTagsAreAdmittedBelowTheRoot() {
            GenerationConstraints gc = GenerationConstraints.builder(SYSTEM)
                    .tag(SUBSURFACE_MOON)   // depth 2
                    .build();
            assertEquals(MOON, gc.requirements().get(0).targetType());
            assertTrue(gc.touches(MOON));
            assertTrue(gc.touches(PLANET), "a moon requirement touches its host planet level");
            assertTrue(gc.touches(SYSTEM));
            assertFalse(gc.touches(BELT), "belts are not on the path to a moon");
            assertFalse(gc.touches(STAR));
        }

        @Test
        void tagAboveTheRootIsInadmissible() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> GenerationConstraints.builder(PLANET).tag(SINGLE_STAR));
            assertEquals(Reason.INADMISSIBLE_TAG, e.getReason());
            assertTrue(e.getMessage().contains("SYSTEM"), e.getMessage());
            assertTrue(e.getMessage().contains("PLANET"), e.getMessage());
        }

        @Test
        void siblingTypeIsInadmissible() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> GenerationConstraints.builder(PLANET).tag(INNER_BELT));
            assertEquals(Reason.INADMISSIBLE_TAG, e.getReason());
        }

        @Test
        void heterogeneousStackIsRejected() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> GenerationConstraints.builder(SYSTEM).stack(List.of(HOT_JUPITER, SUBSURFACE_MOON)));
            assertEquals(Reason.HETEROGENEOUS_STACK, e.getReason());
        }

        @Test
        void emptyStackIsRejected() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> GenerationConstraints.builder(SYSTEM).stack(List.of()));
            assertEquals(Reason.EMPTY_STACK, e.getReason());
        }

        @Test
        void scopeThatIsNotBelowTheTargetIsRejected() {
            // a MOON-bound tag cannot constrain CHILD_STAR
            Tag bad = tag("Bad", MOON, row(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "1"));
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> GenerationConstraints.builder(MOON).tag(bad));
            assertEquals(Reason.INVALID_CONSTRAINT, e.getReason());
        }

        @Test
        void unconstrainedIsEmptyAndNullSafe() {
            GenerationConstraints none = GenerationConstraints.unconstrained(SYSTEM);
            assertTrue(none.isEmpty());
            assertTrue(GenerationConstraints.isEmpty(none));
            assertTrue(GenerationConstraints.isEmpty(null));
            assertFalse(none.touches(PLANET));
            assertEquals(List.of(), none.constraintsOn(PLANET));
        }
    }

    // -- Seam queries (what Phase 3 creators call) ---------------------------------------------

    @Nested
    class SeamQueries {

        private final GenerationConstraints gc = GenerationConstraints.builder(SYSTEM)
                .tag(HABITABLE_WORLD)
                .stack(List.of(HOT_JUPITER, RINGED))
                .tag(SINGLE_STAR)
                .tag(SUBSURFACE_MOON)
                .build();

        @Test
        void constraintsOnPlanetCollectsSelfRowsOfPlanetRequirements() {
            List<ConstraintSpec> onPlanet = gc.constraintsOn(PLANET);
            assertEquals(3, onPlanet.size()); // habitability + body type + rings
            assertTrue(onPlanet.stream().anyMatch(c -> c.key() == REQUIRE_RINGS));
            assertTrue(onPlanet.stream().noneMatch(c -> c.key() == REQUIRE_BODY_COUNT));
        }

        @Test
        void constraintsOnStarPicksUpTheSystemTagsChildStarRow() {
            List<ConstraintSpec> onStar = gc.constraintsOn(STAR, REQUIRE_BODY_COUNT);
            assertEquals(1, onStar.size());
            assertEquals(1, onStar.get(0).intValue());
            assertEquals(CHILD_STAR, onStar.get(0).scope());
        }

        @Test
        void constraintsOnMoonSeesTheLiftedMoonTag() {
            List<ConstraintSpec> onMoon = gc.constraintsOn(MOON);
            assertEquals(1, onMoon.size());
            assertEquals(List.of("SUBSURFACE_HABITABLE"), onMoon.get(0).values());
        }

        @Test
        void anyBodyRowsApplyEverywhere() {
            Tag anywhere = tag("Somewhere Ringed", SYSTEM, row(REQUIRE_RINGS, ANY_BODY, REQUIRE_PRESENCE, null));
            GenerationConstraints g = GenerationConstraints.builder(SYSTEM).tag(anywhere).build();
            assertEquals(1, g.constraintsOn(PLANET).size());
            assertEquals(1, g.constraintsOn(MOON).size());
            assertEquals(1, g.constraintsOn(STAR).size());
        }

        @Test
        void nothingIsEvaluatedOnTheSystemRootItselfHere() {
            // SINGLE_STAR's row is CHILD_STAR, so the SYSTEM body carries no SELF constraints
            assertEquals(List.of(), gc.constraintsOn(SYSTEM));
            assertEquals(1, gc.constraints(REQUIRE_BODY_COUNT).count());
        }
    }
}
