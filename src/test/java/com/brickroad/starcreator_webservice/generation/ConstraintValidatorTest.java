package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ref.BeltTypeRef;
import com.brickroad.starcreator_webservice.entity.ud.HydrologyProperties;
import com.brickroad.starcreator_webservice.entity.ud.Moon;
import com.brickroad.starcreator_webservice.entity.ud.OrbitalBand;
import com.brickroad.starcreator_webservice.entity.ud.Planet;
import com.brickroad.starcreator_webservice.entity.ud.Star;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.enums.BandCategory;
import com.brickroad.starcreator_webservice.enums.ColonizationSuitability;
import com.brickroad.starcreator_webservice.enums.HabitabilityClass;
import com.brickroad.starcreator_webservice.enums.LiquidInventory;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.enums.VolatileType;
import com.brickroad.starcreator_webservice.model.habitability.PlanetaryHabitability;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;

import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_COUNT;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_BODY_TYPE;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_COLONIZATION;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_HABITABILITY;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_RINGS;
import static com.brickroad.starcreator_webservice.enums.ConstraintKey.REQUIRE_WATER;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.EQ;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.GTE;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.IN;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.LTE;
import static com.brickroad.starcreator_webservice.enums.ConstraintOperator.REQUIRE_PRESENCE;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.ANY_BODY;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_MOON;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_PLANET;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.CHILD_STAR;
import static com.brickroad.starcreator_webservice.enums.ConstraintScope.SELF;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.BELT;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.MOON;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.PLANET;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.STAR;
import static com.brickroad.starcreator_webservice.enums.TagObjectType.SYSTEM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T2.3 — pure unit tests for {@link ConstraintValidator} + {@link BodyView} against a
 * hand-built entity graph (no Spring, no DB). The fixture is a small binary system:
 *
 * <pre>
 *   SYSTEM "Fixture"
 *   ├─ STAR  Main Sequence K (primary)      ├─ STAR White Dwarf (companion)
 *   ├─ PLANET "Lava"   Lava Planet          INHOSPITABLE
 *   ├─ PLANET "Gaia"   Terrestrial Planet   EARTH_ANALOG, SHIRT_SLEEVE, WATER/ABUNDANT, 1 moon
 *   │    └─ MOON "Luna"   Rocky Moon   EXTREME_ENVIRONMENT
 *   ├─ PLANET "Jove"   Gas Giant            INHOSPITABLE, rings, 2 moons
 *   │    ├─ MOON "Europa"  Icy Moon    SUBSURFACE_HABITABLE, WATER/MODERATE
 *   │    └─ MOON "Io"      Rocky Moon  EXTREME_ENVIRONMENT
 *   └─ BELT  "Main Belt"  INNER_ROCKY / Inner Asteroid Belt
 * </pre>
 */
class ConstraintValidatorTest {

    private final ConstraintValidator validator = new ConstraintValidator();

    private StarSystem system;
    private Planet gaia;
    private Planet jove;
    private Moon europa;

    // -- fixture builders ------------------------------------------------------------------

    private static Star star(String name, String type) {
        Star s = new Star();
        s.setName(name);
        s.setType(type);
        return s;
    }

    private static Planet planet(String name, String type, HabitabilityClass hab,
                                 ColonizationSuitability col) {
        Planet p = new Planet();
        p.setName(name);
        p.setPlanetType(type);
        p.setHabitability(habitability(hab, col));
        return p;
    }

    private static Moon moon(String name, String type, HabitabilityClass hab) {
        Moon m = new Moon();
        m.setName(name);
        m.setMoonType(type);
        m.setHabitability(habitability(hab, null));
        return m;
    }

    private static PlanetaryHabitability habitability(HabitabilityClass hab, ColonizationSuitability col) {
        PlanetaryHabitability h = new PlanetaryHabitability();
        h.setHabitabilityClass(hab);
        h.setColonizationSuitability(col);
        return h;
    }

    private static HydrologyProperties hydrology(VolatileType volatileType, LiquidInventory inventory) {
        HydrologyProperties h = new HydrologyProperties();
        h.setVolatileType(volatileType.name());
        h.setLiquidInventory(inventory.name());
        return h;
    }

    private static OrbitalBand band(String name, BandCategory category, String beltCode, String beltName) {
        OrbitalBand b = new OrbitalBand();
        b.setName(name);
        b.setBandCategory(category);
        if (beltCode != null) {
            BeltTypeRef t = new BeltTypeRef();
            t.setCode(beltCode);
            t.setName(beltName);
            b.setBeltType(t);
        }
        return b;
    }

    private static ConstraintSpec spec(com.brickroad.starcreator_webservice.enums.ConstraintKey key,
                                       com.brickroad.starcreator_webservice.enums.ConstraintScope scope,
                                       com.brickroad.starcreator_webservice.enums.ConstraintOperator op,
                                       String value) {
        return new ConstraintSpec(key, scope, op, value);
    }

    private static GenerationConstraints single(TagObjectType root, TagObjectType target,
                                                String label, ConstraintSpec... specs) {
        return GenerationConstraints.builder(root)
                .requirement(target, List.of(label), List.of(specs))
                .build();
    }

    @BeforeEach
    void buildFixture() {
        Star primary = star("Fixture A", "Main Sequence K");
        Star companion = star("Fixture B", "White Dwarf");

        Planet lava = planet("Lava", "Lava Planet", HabitabilityClass.INHOSPITABLE, ColonizationSuitability.UNINHABITABLE);

        gaia = planet("Gaia", "Terrestrial Planet", HabitabilityClass.EARTH_ANALOG, ColonizationSuitability.SHIRT_SLEEVE);
        gaia.setHydrology(hydrology(VolatileType.WATER, LiquidInventory.ABUNDANT));
        gaia.getMoons().add(moon("Luna", "Rocky Moon", HabitabilityClass.EXTREME_ENVIRONMENT));

        jove = planet("Jove", "Gas Giant", HabitabilityClass.INHOSPITABLE, ColonizationSuitability.UNINHABITABLE);
        jove.getBands().add(band("Jove Rings", BandCategory.RING, null, null));
        europa = moon("Europa", "Icy Moon", HabitabilityClass.SUBSURFACE_HABITABLE);
        europa.setHydrology(hydrology(VolatileType.WATER, LiquidInventory.MODERATE));
        jove.getMoons().add(europa);
        jove.getMoons().add(moon("Io", "Rocky Moon", HabitabilityClass.EXTREME_ENVIRONMENT));

        primary.getPlanets().addAll(List.of(lava, gaia, jove));
        primary.addBand(band("Main Belt", BandCategory.BELT, "INNER_ROCKY", "Inner Asteroid Belt"));

        system = new StarSystem();
        system.setName("Fixture");
        system.setStars(new LinkedHashSet<>(List.of(primary, companion)));
    }

    // -- BodyView: the graph walk -------------------------------------------------------------

    @Nested
    class GraphWalk {

        @Test
        void systemChildrenAreStarsPlanetsAndBeltsOnly() {
            BodyView root = BodyView.of(system);
            assertEquals(SYSTEM, root.type());
            List<TagObjectType> kinds = root.children().stream().map(BodyView::type).toList();
            assertEquals(List.of(STAR, STAR, PLANET, PLANET, PLANET, BELT), kinds);
            // the RING band on Jove is a planet feature, not a body in the tree
            assertEquals(0, root.descendants().filter(b -> "Jove Rings".equals(b.name())).count());
        }

        @Test
        void descendantsReachMoonsTwoLevelsDown() {
            BodyView root = BodyView.of(system);
            assertEquals(3, root.descendants(MOON).count());
            assertEquals(List.of("Luna", "Europa", "Io"), root.descendants(MOON).map(BodyView::name).toList());
            assertEquals(9, root.descendants().count()); // 2 stars + 3 planets + 3 moons + 1 belt
        }

        @Test
        void viewsExposeTheRightAccessors() {
            BodyView g = BodyView.of(gaia);
            assertEquals(java.util.Set.of("Terrestrial Planet"), g.typeNames());
            assertEquals(HabitabilityClass.EARTH_ANALOG, g.habitabilityClass());
            assertEquals(ColonizationSuitability.SHIRT_SLEEVE, g.colonizationSuitability());
            assertEquals("WATER", g.volatileType());
            assertEquals("ABUNDANT", g.liquidInventory());
            assertFalse(g.hasRings());
            assertTrue(BodyView.of(jove).hasRings());

            BodyView belt = BodyView.of(system).descendants(BELT).findFirst().orElseThrow();
            assertEquals(java.util.Set.of("INNER_ROCKY", "Inner Asteroid Belt"), belt.typeNames());

            BodyView wd = BodyView.of(system).descendants(STAR)
                    .filter(s -> "Fixture B".equals(s.name())).findFirst().orElseThrow();
            assertEquals(java.util.Set.of("White Dwarf"), wd.typeNames());
            assertNull(wd.habitabilityClass());
        }

        @Test
        void unsupportedRootFailsFast() {
            assertThrows(IllegalArgumentException.class, () -> BodyView.of("not a body"));
            assertThrows(IllegalArgumentException.class, () -> BodyView.of(null));
        }
    }

    // -- Each primitive, SELF scope, via a lifted PLANET/MOON/STAR/BELT requirement ----------

    @Nested
    class Primitives {

        @Test
        void bodyTypeMatchesByRefNameCaseInsensitively() {
            ValidationReport r = validator.validate(system,
                    single(SYSTEM, PLANET, "Lava Planet", spec(REQUIRE_BODY_TYPE, SELF, IN, "lava planet")));
            assertTrue(r.allSatisfied());
            assertEquals("Lava", r.results().get(0).boundBody().name());
            assertEquals(PLANET, r.results().get(0).boundBody().type());
        }

        @Test
        void bodyTypeSetMatchesAnyMember() {
            ValidationReport r = validator.validate(system,
                    single(SYSTEM, STAR, "Dead Star", spec(REQUIRE_BODY_TYPE, SELF, IN, "White Dwarf,Neutron Star")));
            assertTrue(r.allSatisfied());
            assertEquals("Fixture B", r.results().get(0).boundBody().name());
        }

        @Test
        void beltMatchesOnCodeOrName() {
            assertTrue(validator.validate(system,
                    single(SYSTEM, BELT, "Inner Belt", spec(REQUIRE_BODY_TYPE, SELF, IN, "INNER_ROCKY"))).allSatisfied());
            assertTrue(validator.validate(system,
                    single(SYSTEM, BELT, "Inner Belt", spec(REQUIRE_BODY_TYPE, SELF, IN, "Inner Asteroid Belt"))).allSatisfied());
            assertFalse(validator.validate(system,
                    single(SYSTEM, BELT, "Kuiper", spec(REQUIRE_BODY_TYPE, SELF, IN, "KUIPER"))).allSatisfied());
        }

        @Test
        void habitabilityInSet() {
            ValidationReport r = validator.validate(system, single(SYSTEM, PLANET, "Habitable World",
                    spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL")));
            assertTrue(r.allSatisfied());
            assertEquals("Gaia", r.results().get(0).boundBody().name());

            ValidationReport moon = validator.validate(system, single(SYSTEM, MOON, "Subsurface Ocean Moon",
                    spec(REQUIRE_HABITABILITY, SELF, IN, "SUBSURFACE_HABITABLE")));
            assertEquals("Europa", moon.results().get(0).boundBody().name());
        }

        @Test
        void colonizationInSet() {
            assertTrue(validator.validate(system, single(SYSTEM, PLANET, "Shirt-Sleeve",
                    spec(REQUIRE_COLONIZATION, SELF, IN, "SHIRT_SLEEVE"))).allSatisfied());
            assertFalse(validator.validate(system, single(SYSTEM, PLANET, "Assisted",
                    spec(REQUIRE_COLONIZATION, SELF, IN, "ASSISTED"))).allSatisfied());
        }

        @Test
        void waterIsVolatileWaterAtOrAboveThreshold() {
            assertTrue(validator.validate(system, single(SYSTEM, PLANET, "Water World",
                    spec(REQUIRE_WATER, SELF, GTE, "MODERATE"))).allSatisfied());
            assertTrue(validator.validate(system, single(SYSTEM, PLANET, "Ocean-ish",
                    spec(REQUIRE_WATER, SELF, GTE, "ABUNDANT"))).allSatisfied());
            assertFalse(validator.validate(system, single(SYSTEM, PLANET, "Ocean World",
                    spec(REQUIRE_WATER, SELF, GTE, "OCEAN_WORLD"))).allSatisfied());
            // Europa has MODERATE water, Luna/Io have no hydrology at all
            assertTrue(validator.validate(system, single(SYSTEM, MOON, "Wet Moon",
                    spec(REQUIRE_WATER, SELF, GTE, "MODERATE"))).allSatisfied());
            assertFalse(validator.validate(system, single(SYSTEM, MOON, "Wetter Moon",
                    spec(REQUIRE_WATER, SELF, GTE, "ABUNDANT"))).allSatisfied());
        }

        @Test
        void waterRequiresTheWaterVolatile() {
            gaia.setHydrology(hydrology(VolatileType.METHANE, LiquidInventory.OCEAN_WORLD));
            assertFalse(validator.validate(system, single(SYSTEM, PLANET, "Water World",
                    spec(REQUIRE_WATER, SELF, GTE, "TRACE"))).allSatisfied());
        }

        @Test
        void ringsPresence() {
            ValidationReport r = validator.validate(system,
                    single(SYSTEM, PLANET, "Ringed", spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)));
            assertTrue(r.allSatisfied());
            assertEquals("Jove", r.results().get(0).boundBody().name());
            // moons never report rings
            assertFalse(validator.validate(system,
                    single(SYSTEM, MOON, "Ringed Moon", spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null))).allSatisfied());
        }
    }

    // -- Scopes: CHILD_* and ANY_BODY -----------------------------------------------------------

    @Nested
    class Scopes {

        @Test
        void childStarCountOnTheSystem() {
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "Binary System",
                    spec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "2"))).allSatisfied());
            assertFalse(validator.validate(system, single(SYSTEM, SYSTEM, "Single Star",
                    spec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "1"))).allSatisfied());
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "≤3 stars",
                    spec(REQUIRE_BODY_COUNT, CHILD_STAR, LTE, "3"))).allSatisfied());
            // the SYSTEM requirement binds the root itself
            ValidationReport r = validator.validate(system, single(SYSTEM, SYSTEM, "Binary System",
                    spec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "2")));
            assertEquals(SYSTEM, r.results().get(0).boundBody().type());
            assertEquals("Fixture", r.results().get(0).boundBody().name());
        }

        @Test
        void childMoonCountOnAPlanet() {
            // "planet with ≥2 moons" → Jove
            ValidationReport r = validator.validate(system, single(SYSTEM, PLANET, "Moon-rich",
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, GTE, "2")));
            assertTrue(r.allSatisfied());
            assertEquals("Jove", r.results().get(0).boundBody().name());
            assertFalse(validator.validate(system, single(SYSTEM, PLANET, "Three moons",
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, GTE, "3"))).allSatisfied());
        }

        @Test
        void childMoonTwoLevelsDownFromTheSystem() {
            // CHILD_MOON on a SYSTEM tag counts every moon in the system
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "3 moons total",
                    spec(REQUIRE_BODY_COUNT, CHILD_MOON, EQ, "3"))).allSatisfied());
        }

        @Test
        void childScopeWithANonCountKeyIsExistential() {
            // a PLANET whose moons include a subsurface-habitable one → Jove (not Gaia)
            ValidationReport r = validator.validate(system, single(SYSTEM, PLANET, "Ocean-Moon Host",
                    spec(REQUIRE_BODY_TYPE, SELF, IN, "Gas Giant"),
                    spec(REQUIRE_HABITABILITY, CHILD_MOON, IN, "SUBSURFACE_HABITABLE")));
            assertTrue(r.allSatisfied());
            assertEquals("Jove", r.results().get(0).boundBody().name());
        }

        @Test
        void childPlanetFromTheSystemRoot() {
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "Has habitable planet",
                    spec(REQUIRE_HABITABILITY, CHILD_PLANET, IN, "EARTH_ANALOG"))).allSatisfied());
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "3 planets",
                    spec(REQUIRE_BODY_COUNT, CHILD_PLANET, EQ, "3"))).allSatisfied());
        }

        @Test
        void anyBodyIncludesTheCandidateAndAllDescendants() {
            // rings anywhere under the system → true (Jove)
            assertTrue(validator.validate(system, single(SYSTEM, SYSTEM, "Rings somewhere",
                    spec(REQUIRE_RINGS, ANY_BODY, REQUIRE_PRESENCE, null))).allSatisfied());
            // on Gaia as the candidate: Gaia itself has no rings, nor does Luna
            GenerationConstraints onPlanet = single(PLANET, PLANET, "Rings here or below",
                    spec(REQUIRE_RINGS, ANY_BODY, REQUIRE_PRESENCE, null));
            assertFalse(validator.validate(gaia, onPlanet).allSatisfied());
            assertTrue(validator.validate(jove, onPlanet).allSatisfied());
        }

        @Test
        void anyBodyCountCountsTheWholeSubtree() {
            // Jove + 2 moons = 3 bodies in its subtree including itself
            assertTrue(validator.validate(jove, single(PLANET, PLANET, "subtree of 3",
                    spec(REQUIRE_BODY_COUNT, ANY_BODY, EQ, "3"))).allSatisfied());
        }
    }

    // -- Requirement composition and reporting (D3/D5) ------------------------------------------

    @Nested
    class Reporting {

        @Test
        void theDesignExampleAgainstTheFixture() {
            // tags: [ "Habitable World", ["Hot Jupiter","Ringed"], "Inner Belt", "Single Star" ]
            GenerationConstraints gc = GenerationConstraints.builder(SYSTEM)
                    .requirement(PLANET, List.of("Habitable World"), List.of(
                            spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL")))
                    .requirement(PLANET, List.of("Hot Jupiter", "Ringed"), List.of(
                            spec(REQUIRE_BODY_TYPE, SELF, IN, "Hot Jupiter"),
                            spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)))
                    .requirement(BELT, List.of("Inner Belt"), List.of(
                            spec(REQUIRE_BODY_TYPE, SELF, IN, "INNER_ROCKY")))
                    .requirement(SYSTEM, List.of("Single Star"), List.of(
                            spec(REQUIRE_BODY_COUNT, CHILD_STAR, EQ, "1")))
                    .build();

            ValidationReport r = validator.validate(system, gc);

            assertFalse(r.allSatisfied());
            assertEquals(2, r.satisfiedCount());
            assertEquals(List.of("Hot Jupiter + Ringed", "Single Star"), r.unsatisfiedLabels());
            assertEquals("Gaia", r.results().get(0).boundBody().name());
            assertNull(r.results().get(1).boundBody());
            assertEquals("Main Belt", r.results().get(2).boundBody().name());
            assertEquals(3, r.results().get(3).requirement().index());
        }

        @Test
        void aStackMustBeMetByOneBody() {
            // Ringed (Jove) and Habitable (Gaia) exist separately, but no single planet is both
            GenerationConstraints stack = single(SYSTEM, PLANET, "Ringed Habitable",
                    spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null),
                    spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE_MARGINAL"));
            assertFalse(validator.validate(system, stack).allSatisfied());

            GenerationConstraints separate = GenerationConstraints.builder(SYSTEM)
                    .requirement(PLANET, List.of("Ringed"), List.of(spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)))
                    .requirement(PLANET, List.of("Habitable World"), List.of(spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG")))
                    .build();
            ValidationReport r = validator.validate(system, separate);
            assertTrue(r.allSatisfied());
            assertEquals("Jove", r.results().get(0).boundBody().name());
            assertEquals("Gaia", r.results().get(1).boundBody().name());
        }

        @Test
        void overlapIsAllowedBetweenRequirements() {
            GenerationConstraints gc = GenerationConstraints.builder(SYSTEM)
                    .requirement(PLANET, List.of("Habitable World"), List.of(spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG")))
                    .requirement(PLANET, List.of("Water World"), List.of(spec(REQUIRE_WATER, SELF, GTE, "MODERATE")))
                    .build();
            ValidationReport r = validator.validate(system, gc);
            assertTrue(r.allSatisfied());
            assertEquals("Gaia", r.results().get(0).boundBody().name());
            assertEquals("Gaia", r.results().get(1).boundBody().name());
        }

        @Test
        void planetRootedRequestValidatesThePlanetItself() {
            GenerationConstraints gc = GenerationConstraints.builder(PLANET)
                    .requirement(PLANET, List.of("Gas Giant"), List.of(spec(REQUIRE_BODY_TYPE, SELF, IN, "Gas Giant")))
                    .requirement(MOON, List.of("Subsurface Ocean Moon"), List.of(spec(REQUIRE_HABITABILITY, SELF, IN, "SUBSURFACE_HABITABLE")))
                    .build();
            ValidationReport r = validator.validate(jove, gc);
            assertTrue(r.allSatisfied());
            assertEquals("Jove", r.results().get(0).boundBody().name());
            assertEquals("Europa", r.results().get(1).boundBody().name());
            assertFalse(validator.validate(gaia, gc).allSatisfied());
        }

        @Test
        void unconstrainedAndNullProduceAnEmptyReport() {
            assertTrue(validator.validate(system, GenerationConstraints.unconstrained(SYSTEM)).allSatisfied());
            assertTrue(validator.validate(system, null).allSatisfied());
            assertEquals(0, validator.validate(system, null).results().size());
        }

        @Test
        void boundBodyCarriesIdWhenPersisted() {
            gaia.setId(42L);
            ValidationReport r = validator.validate(system, single(SYSTEM, PLANET, "Habitable World",
                    spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG")));
            BodyRef ref = r.results().get(0).boundBody();
            assertNotNull(ref);
            assertEquals(42L, ref.id());
            assertEquals(new BodyRef(PLANET, 42L, "Gaia"), ref);
        }

        @Test
        void checkAnswersForASingleCandidateMidBuild() {
            BodyView g = BodyView.of(gaia);
            assertTrue(validator.check(g, spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG")));
            assertFalse(validator.check(g, spec(REQUIRE_RINGS, SELF, REQUIRE_PRESENCE, null)));
            assertTrue(validator.check(g, spec(REQUIRE_BODY_COUNT, CHILD_MOON, EQ, "1")));
        }
    }

    // -- Operand validation that moved into ConstraintSpec with T2.3 ----------------------------

    @Nested
    class OperandValidation {

        @Test
        void enumOperandsMustNameRealConstants() {
            GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                    () -> spec(REQUIRE_HABITABILITY, SELF, IN, "EARTH_ANALOG,HABITABLE"));
            assertEquals(GenerationConstraintException.Reason.INVALID_CONSTRAINT, e.getReason());
            assertThrows(GenerationConstraintException.class, () -> spec(REQUIRE_COLONIZATION, SELF, IN, "shirt sleeve"));
            assertThrows(GenerationConstraintException.class, () -> spec(REQUIRE_WATER, SELF, GTE, "LOTS"));
            // body-type names are ref-table data, not enums: anything goes here
            spec(REQUIRE_BODY_TYPE, SELF, IN, "Some Future Planet Type");
        }
    }

}
