package com.brickroad.starcreator_webservice.tag;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.entity.ref.TagConstraint;
import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.repository.TagConstraintRepository;
import com.brickroad.starcreator_webservice.repository.TagRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T1.4 — Load + round-trip integration test for the tag persistence layer (E1, Phase 1).
 *
 * <p>Verifies that the {@code V2__add_tag_tables.sql} migration applied, that the 14 MVP tags
 * (design §6a) load through {@link TagRepository}/{@link TagConstraintRepository} with their
 * constraints intact, and that a fresh {@link Tag} + {@link TagConstraint} graph round-trips
 * through the DB via the {@code @OneToMany} cascade.
 *
 * <p>Hits the real dev Postgres (see {@code application-test.properties}); tagged so CI can skip
 * with {@code -DexcludeTags=integration}. Run just this class:
 * <pre>  mvn clean; mvn -Dtest=TagPersistenceIntegrationTest test</pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@org.junit.jupiter.api.Tag("integration")
public class TagPersistenceIntegrationTest {

    /** The 14 MVP tags seeded by V2 (design §6a). */
    private static final int EXPECTED_SEED_TAG_COUNT = 14;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private TagConstraintRepository tagConstraintRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void allMvpSeedTagsLoad() {
        List<Tag> tags = tagRepository.findAll();

        assertTrue(tags.size() >= EXPECTED_SEED_TAG_COUNT,
                "Expected at least the 14 seeded MVP tags, found " + tags.size());

        // Every one of the §6a MVP tags is present, on the right object type.
        Map<String, TagObjectType> expected = Map.ofEntries(
                Map.entry("Lava Planet", TagObjectType.PLANET),
                Map.entry("Ocean Planet", TagObjectType.PLANET),
                Map.entry("Gas Giant", TagObjectType.PLANET),
                Map.entry("Hot Jupiter", TagObjectType.PLANET),
                Map.entry("Water World", TagObjectType.PLANET),
                Map.entry("Habitable World", TagObjectType.PLANET),
                Map.entry("Shirt-Sleeve", TagObjectType.PLANET),
                Map.entry("Ringed", TagObjectType.PLANET),
                Map.entry("Ringed Habitable", TagObjectType.PLANET),
                Map.entry("Inner Belt", TagObjectType.BELT),
                Map.entry("Dead Star", TagObjectType.STAR),
                Map.entry("Subsurface Ocean Moon", TagObjectType.MOON),
                Map.entry("Binary System", TagObjectType.SYSTEM),
                Map.entry("Single Star", TagObjectType.SYSTEM));

        Map<String, Tag> byName = tags.stream()
                .collect(Collectors.toMap(Tag::getName, Function.identity(), (a, b) -> a));

        expected.forEach((name, objectType) -> {
            Tag tag = byName.get(name);
            assertNotNull(tag, "Missing seeded tag: " + name);
            assertEquals(objectType, tag.getObjectType(), "Wrong objectType for tag " + name);
            assertTrue(tag.getEnabled(), "Seeded tag should be enabled: " + name);
            assertFalse(tag.getConstraints().isEmpty(), "Tag has no constraints: " + name);
        });
    }

    @Test
    void findByNameLoadsConstraintsEagerly() {
        Optional<Tag> maybe = tagRepository.findByName("Water World");
        assertTrue(maybe.isPresent(), "Water World tag should be seeded");

        Tag waterWorld = maybe.get();
        assertEquals(1, waterWorld.getConstraints().size());

        TagConstraint c = waterWorld.getConstraints().get(0);
        assertEquals(ConstraintKey.REQUIRE_WATER, c.getConstraintKey());
        assertEquals(ConstraintScope.SELF, c.getScope());
        assertEquals(ConstraintOperator.GTE, c.getOperator());
        assertEquals("MODERATE", c.getValue());
    }

    @Test
    void ringedHabitableIsATwoConstraintStack() {
        Tag stack = tagRepository.findByName("Ringed Habitable").orElseThrow();

        // A saved stack (design D5): rings present AND surface-habitable, both on SELF.
        assertEquals(2, stack.getConstraints().size(),
                "Ringed Habitable should carry two constraints");

        boolean hasRings = stack.getConstraints().stream().anyMatch(c ->
                c.getConstraintKey() == ConstraintKey.REQUIRE_RINGS
                        && c.getOperator() == ConstraintOperator.REQUIRE_PRESENCE
                        && c.getValue() == null);
        boolean hasHabitability = stack.getConstraints().stream().anyMatch(c ->
                c.getConstraintKey() == ConstraintKey.REQUIRE_HABITABILITY
                        && c.getOperator() == ConstraintOperator.IN
                        && c.valuesAsList().containsAll(List.of("EARTH_ANALOG", "HABITABLE_MARGINAL")));

        assertTrue(hasRings, "Ringed Habitable should require ring presence");
        assertTrue(hasHabitability, "Ringed Habitable should require surface habitability");
    }

    @Test
    void setValuedConstraintSplitsCommaSeparatedOperand() {
        Tag deadStar = tagRepository.findByName("Dead Star").orElseThrow();
        TagConstraint c = deadStar.getConstraints().get(0);

        assertEquals(ConstraintKey.REQUIRE_BODY_TYPE, c.getConstraintKey());
        assertEquals(ConstraintOperator.IN, c.getOperator());
        assertEquals(List.of("White Dwarf", "Neutron Star"), c.valuesAsList());
    }

    @Test
    void findByObjectTypeAndEnabledFilters() {
        List<Tag> planetTags = tagRepository.findByObjectType(TagObjectType.PLANET);
        // Lava, Ocean, Gas Giant, Hot Jupiter, Water World, Habitable World,
        // Shirt-Sleeve, Ringed, Ringed Habitable = 9 seeded PLANET tags.
        assertTrue(planetTags.size() >= 9,
                "Expected at least 9 seeded PLANET tags, found " + planetTags.size());
        assertTrue(planetTags.stream().allMatch(t -> t.getObjectType() == TagObjectType.PLANET));

        List<Tag> enabled = tagRepository.findByEnabledTrue();
        assertTrue(enabled.stream().allMatch(Tag::getEnabled));
        assertTrue(enabled.size() >= EXPECTED_SEED_TAG_COUNT);
    }

    @Test
    @Transactional
    void roundTripsANewTagWithConstraints() {
        String uniqueName = "TEST Round-Trip " + System.nanoTime();

        Tag tag = new Tag();
        tag.setName(uniqueName);
        tag.setDisplayName("Round-Trip Test Tag");
        tag.setDescription("Transient tag created by the T1.4 round-trip test.");
        tag.setObjectType(TagObjectType.PLANET);
        tag.setEnabled(true);
        tag.addConstraint(new TagConstraint(
                ConstraintKey.REQUIRE_BODY_TYPE, ConstraintScope.SELF,
                ConstraintOperator.IN, "Ocean Planet,Terrestrial Planet"));
        tag.addConstraint(new TagConstraint(
                ConstraintKey.REQUIRE_RINGS, ConstraintScope.SELF,
                ConstraintOperator.REQUIRE_PRESENCE, null));

        try {
            Tag saved = tagRepository.saveAndFlush(tag);
            assertNotNull(saved.getId(), "Saved tag should have a generated id");

            // Clear the persistence context so the reload is a genuine DB round-trip
            // (not the cached in-memory instance).
            entityManager.clear();

            Tag reloaded = tagRepository.findByName(uniqueName).orElseThrow();
            assertNotNull(reloaded.getCreatedAt(), "created_at should be populated by the DB default");
            assertEquals(TagObjectType.PLANET, reloaded.getObjectType());
            assertEquals(2, reloaded.getConstraints().size());
            assertEquals(2, tagConstraintRepository.findByTagId(reloaded.getId()).size());
            assertTrue(reloaded.getConstraints().stream().anyMatch(c ->
                    c.getConstraintKey() == ConstraintKey.REQUIRE_BODY_TYPE
                            && c.valuesAsList().contains("Ocean Planet")
                            && c.valuesAsList().contains("Terrestrial Planet")));
        } finally {
            // Keep the reference table clean regardless of assertion outcome.
            tagRepository.findByName(uniqueName).ifPresent(tagRepository::delete);
        }

        assertTrue(tagRepository.findByName(uniqueName).isEmpty(),
                "Round-trip tag should be removed after the test");
    }
}
