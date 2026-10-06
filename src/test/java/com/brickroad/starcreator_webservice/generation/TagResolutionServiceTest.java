package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.entity.ref.TagConstraint;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.generation.GenerationConstraintException.Reason;
import com.brickroad.starcreator_webservice.repository.TagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.List;

import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_COUNT;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_TYPE;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_HABITABILITY;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_RINGS;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_WATER;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.EQ;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.GTE;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.IN;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.LTE;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.REQUIRE_PRESENCE;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_MOON;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_STAR;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.SELF;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.BELT;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.MOON;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.PLANET;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.STAR;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.SYSTEM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * T2.2 — unit tests for {@link TagResolutionService} with a mocked {@link TagRepository}
 * holding the 14 V2 seed tags (plus a disabled one). The DB-backed path is covered by
 * {@code tag/TagResolutionIntegrationTest}.
 */
class TagResolutionServiceTest {

    private TagRepository repo;
    private TagResolutionService service;

    // -- the V2 seed catalogue, in memory ----------------------------------------------------

    private static Tag tag(String name, TagObjectType type, boolean enabled, TagConstraint... rows) {
        Tag t = new Tag();
        t.setName(name);
        t.setObjectType(type);
        t.setEnabled(enabled);
        for (TagConstraint r : rows) {
            t.addConstraint(r);
        }
        return t;
    }

    private static TagConstraint row(ConstraintKey k, ConstraintScope s, ConstraintOperator o, String v) {
        return new TagConstraint(k, s, o, v);
    }

    private static List<Tag> seedCatalogue() {
        return Arrays.asList(
                tag("Lava Planet", PLANET, true, row(REQUIRE_BODY_TYPE, SELF, IN, "Lava Planet")),
                tag("Ocean Planet", PLANET, true, row(REQUIRE_BODY_TYPE, SELF, IN, "Ocean Planet")),
                tag("Gas Giant", PLANET, true, row(REQUIRE_BODY_TYPE, SELF, IN, "Gas Giant")),
                tag("Hot Jupiter", PLANET, true, row(REQUIRE_BODY_TYPE, SELF, IN, "Hot Jupiter")),
                tag("Water World", PLANET, true, row(REQUIRE_WATER, SELF, GTE, "MODERATE")),
                tag("Habitable World", PLANET, true, row(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL")),
                tag("Shirt-Sleeve", PLANET, true, row(ConstraintKey.REQUIRE_COLONIZATION, SELF, IN, "SHIRT_SLEEVE")),
                tag("Ringed", PLANET, true, row(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)),
                tag("Ringed Habitable", PLANET, true,
                        row(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null),
                        row(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL")),
                tag("Inner Belt", BELT, true, row(REQUIRE_BODY_TYPE, SELF, IN, "INNER_ROCKY")),
                tag("Dead Star", STAR, true, row(REQUIRE_BODY_TYPE, SELF, IN, "White Dwarf,Neutron Star")),
                tag("Subsurface Ocean Moon", MOON, true, row(REQUIRE_HABITABILITY, SELF, IN, "SUBSURFACE_HABITABLE")),
                tag("Binary System", SYSTEM, true, row(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "2")),
                tag("Single Star", SYSTEM, true, row(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "1")),
                // not part of the seed: exercises the enabled filter
                tag("Retired Tag", PLANET, false, row(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)));
    }

    @BeforeEach
    void setUp() {
        repo = Mockito.mock(TagRepository.class);
        List<Tag> enabled = seedCatalogue().stream().filter(Tag::getEnabled).toList();
        when(repo.findByEnabledTrue()).thenReturn(enabled);
        when(repo.findByName(anyString())).thenAnswer(inv ->
                seedCatalogue().stream().filter(t -> t.getName().equals(inv.getArgument(0))).findFirst());
        service = new TagResolutionService(repo);
    }

    private static GenerationConstraintException expect(Reason reason, Runnable call) {
        GenerationConstraintException e = assertThrows(GenerationConstraintException.class, call::run);
        assertEquals(reason, e.getReason(), e.getMessage());
        return e;
    }

    // -- objectType parsing -------------------------------------------------------------------

    @Nested
    class ObjectType {

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
                "SolarSystem, SYSTEM", "solarsystem, SYSTEM", "StarSystem, SYSTEM", "SYSTEM, SYSTEM",
                "Planet, PLANET", "planet, PLANET", "PLANET, PLANET",
                "Moon, MOON", "Star, STAR", "Belt, BELT", "Asteroid, ASTEROID", " Planet , PLANET",
        })
        void acceptsEnumNamesAndApiAliases(String raw, TagObjectType expected) {
            assertEquals(expected, TagResolutionService.parseObjectType(raw));
        }

        @Test
        void rejectsUnknownBlankAndNull() {
            expect(Reason.UNKNOWN_OBJECT_TYPE, () -> TagResolutionService.parseObjectType("Galaxy"));
            expect(Reason.UNKNOWN_OBJECT_TYPE, () -> TagResolutionService.parseObjectType(" "));
            GenerationConstraintException e = expect(Reason.UNKNOWN_OBJECT_TYPE,
                    () -> TagResolutionService.parseObjectType(null));
            assertTrue(e.getMessage().contains("SolarSystem"), e.getMessage());
        }

        @Test
        void sectorAndAsteroidParseButCannotBeGenerated() {
            expect(Reason.UNKNOWN_OBJECT_TYPE, () -> service.resolve("Sector", List.of()));
            expect(Reason.UNKNOWN_OBJECT_TYPE, () -> service.resolve("Asteroid", List.of("Inner Belt")));
        }
    }

    // -- request shape ------------------------------------------------------------------------

    @Nested
    class RequestShape {

        @Test
        void nullOrEmptyTagsIsUnconstrained() {
            assertTrue(service.resolve("SolarSystem", null).isEmpty());
            assertTrue(service.resolve("SolarSystem", List.of()).isEmpty());
            assertEquals(SYSTEM, service.resolve("SolarSystem", null).rootType());
        }

        @Test
        void bareStringsAndNestedArraysNormalize() {
            List<Object> tags = List.of("Habitable World", List.of("Hot Jupiter", "Ringed"), "Inner Belt", "Single Star");
            assertEquals(List.of(List.of("Habitable World"), List.of("Hot Jupiter", "Ringed"),
                    List.of("Inner Belt"), List.of("Single Star")), TagResolutionService.normalize(tags));
        }

        @Test
        void rejectsNonStringElementsAndDeeperNesting() {
            expect(Reason.MALFORMED_REQUEST, () -> service.resolve("SolarSystem", List.of(42)));
            expect(Reason.MALFORMED_REQUEST, () -> service.resolve("SolarSystem", List.of(List.of(List.of("Ringed")))));
            expect(Reason.MALFORMED_REQUEST, () -> service.resolve("SolarSystem", Arrays.asList((Object) null)));
            expect(Reason.MALFORMED_REQUEST, () -> service.resolve("SolarSystem", List.of("  ")));
        }

        @Test
        void emptyStackIsRejectedWithItsPosition() {
            GenerationConstraintException e = expect(Reason.EMPTY_STACK,
                    () -> service.resolve("SolarSystem", List.of("Ringed", List.of())));
            assertTrue(e.getMessage().contains("tags[1]"), e.getMessage());
        }
    }

    // -- lookup -------------------------------------------------------------------------------

    @Nested
    class Lookup {

        @Test
        void theDesignExampleResolves() {
            GenerationConstraints gc = service.resolve("SolarSystem",
                    List.of("Habitable World", List.of("Hot Jupiter", "Ringed"), "Inner Belt", "Single Star"));

            assertEquals(SYSTEM, gc.rootType());
            assertEquals(4, gc.requirements().size());
            assertEquals(List.of("Habitable World"), gc.requirements().get(0).tags());
            assertEquals(PLANET, gc.requirements().get(1).targetType());
            assertEquals(2, gc.requirements().get(1).constraints().size());
            assertEquals(BELT, gc.requirements().get(2).targetType());
            assertEquals(SYSTEM, gc.requirements().get(3).targetType());
            assertEquals(CHILD_STAR, gc.requirements().get(3).constraints().get(0).scope());
        }

        @Test
        void namesMatchCaseInsensitivelyButReportTheCanonicalName() {
            GenerationConstraints gc = service.resolve("Planet", List.of("habitable world", " RINGED "));
            assertEquals(List.of("Habitable World"), gc.requirements().get(0).tags());
            assertEquals(List.of("Ringed"), gc.requirements().get(1).tags());
        }

        @Test
        void unknownTagListsWhatIsAvailableForTheRoot() {
            GenerationConstraintException e = expect(Reason.UNKNOWN_TAG,
                    () -> service.resolve("Planet", List.of("Frozen World")));
            assertTrue(e.getMessage().contains("Frozen World"), e.getMessage());
            assertTrue(e.getMessage().contains("Habitable World"), e.getMessage());
            assertTrue(e.getMessage().contains("Subsurface Ocean Moon"), "moon tags are admissible under PLANET");
            assertTrue(!e.getMessage().contains("Single Star"), "system tags are not admissible under PLANET");
            assertTrue(!e.getMessage().contains("Retired Tag"), "disabled tags are invisible");
        }

        @Test
        void disabledTagIsUnknown() {
            expect(Reason.UNKNOWN_TAG, () -> service.resolve("Planet", List.of("Retired Tag")));
        }

        @Test
        void inadmissibleAndHeterogeneousComeFromTheBuilder() {
            expect(Reason.INADMISSIBLE_TAG, () -> service.resolve("Planet", List.of("Single Star")));
            expect(Reason.INADMISSIBLE_TAG, () -> service.resolve("Moon", List.of("Ringed")));
            expect(Reason.HETEROGENEOUS_STACK,
                    () -> service.resolve("SolarSystem", List.of(List.of("Gas Giant", "Subsurface Ocean Moon"))));
        }

        @Test
        void liftedTagsKeepTheirOwnTargetType() {
            GenerationConstraints gc = service.resolve("SolarSystem", List.of("Subsurface Ocean Moon", "Dead Star"));
            assertEquals(MOON, gc.requirements().get(0).targetType());
            assertEquals(STAR, gc.requirements().get(1).targetType());
        }
    }

    // -- R2: syntactic satisfiability ---------------------------------------------------------

    @Nested
    class SatisfiabilityPreCheck {

        private static BodyRequirement req(TagObjectType target, ConstraintSpec... specs) {
            return new BodyRequirement(0, target, List.of("t"), List.of(specs));
        }

        private static ConstraintSpec spec(ConstraintKey k, ConstraintScope s, ConstraintOperator o, String v) {
            return new ConstraintSpec(k, s, o, v);
        }

        @Test
        void theSeedStacksAreAllSatisfiableOnTheirFace() {
            // every seed tag alone, and the one seeded stack
            for (Tag t : seedCatalogue().stream().filter(Tag::getEnabled).toList()) {
                TagObjectType root = t.getObjectType() == MOON ? PLANET : t.getObjectType();
                service.resolve(root, List.of(List.of(t.getName())));
            }
            service.resolve("SolarSystem", List.of(List.of("Ringed", "Habitable World", "Water World")));
        }

        @Test
        void conflictingEqualCountsAreRejected() {
            expect(Reason.CONTRADICTORY_TAGS,
                    () -> service.resolve("SolarSystem", List.of(List.of("Binary System", "Single Star"))));
            // but as separate requirements they are just two requirements (both bind the root; one will fail → D3)
            assertEquals(2, service.resolve("SolarSystem", List.of("Binary System", "Single Star")).requirements().size());
        }

        @Test
        void disjointInSetsAreRejected() {
            expect(Reason.CONTRADICTORY_TAGS,
                    () -> service.resolve("Planet", List.of(List.of("Lava Planet", "Ocean Planet"))));
            // overlapping sets are fine
            TagResolutionService.requireSatisfiableOnItsFace(req(PLANET,
                    spec(REQUIRE_BODY_TYPE, SELF, IN, "Gas Giant,Hot Jupiter"),
                    spec(REQUIRE_BODY_TYPE, SELF, IN, "hot jupiter,Puffy Planet")));
        }

        @Test
        void crossedBoundsAreRejected() {
            expect(Reason.CONTRADICTORY_TAGS, () -> TagResolutionService.requireSatisfiableOnItsFace(req(PLANET,
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, GTE, "3"),
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, LTE, "2"))));
            expect(Reason.CONTRADICTORY_TAGS, () -> TagResolutionService.requireSatisfiableOnItsFace(req(PLANET,
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, EQ, "5"),
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, LTE, "2"))));
            // a valid range passes
            TagResolutionService.requireSatisfiableOnItsFace(req(PLANET,
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, GTE, "1"),
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, LTE, "4"),
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, EQ, "2")));
        }

        @Test
        void waterThresholdsCompareByInventoryOrder() {
            // two GTE rows never conflict (the higher wins); GTE above LTE would
            TagResolutionService.requireSatisfiableOnItsFace(req(PLANET,
                    spec(REQUIRE_WATER, SELF, GTE, "MODERATE"),
                    spec(REQUIRE_WATER, SELF, GTE, "ABUNDANT")));
        }

        @Test
        void differentScopesAreIndependentGroups() {
            // 2 stars and 2 moons: same key, different scopes — not a conflict
            TagResolutionService.requireSatisfiableOnItsFace(req(SYSTEM,
                    spec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "2"),
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, EQ, "5")));
        }

        @Test
        void physicsConflictsAreNotPreChecked() {
            // a gas giant that is an Earth analog is physically absurd but syntactically fine (D3)
            GenerationConstraints gc = service.resolve("Planet", List.of(List.of("Gas Giant", "Habitable World")));
            assertEquals(1, gc.requirements().size());
        }
    }
}
