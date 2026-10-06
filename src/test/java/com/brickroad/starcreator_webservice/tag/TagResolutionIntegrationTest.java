package com.brickroad.starcreator_webservice.tag;

import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.generation.GenerationConstraintException;
import com.brickroad.starcreator_webservice.generation.GenerationConstraints;
import com.brickroad.starcreator_webservice.generation.TagResolutionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T2.2 — the DB-backed half: the §8 example request resolves against the <em>real</em> V2 seed
 * rows through Spring-wired {@link TagResolutionService}. Everything else about resolution is
 * covered without a DB in {@code generation/TagResolutionServiceTest}.
 *
 * <p>Hits the dev Postgres (see {@code application-test.properties}); CI skips with
 * {@code -DexcludeTags=integration}.
 */
@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public class TagResolutionIntegrationTest {

    @Autowired
    private TagResolutionService service;

    @Test
    void designExampleResolvesAgainstSeedData() {
        GenerationConstraints gc = service.resolve("SolarSystem",
                List.of("Habitable World", List.of("Hot Jupiter", "Ringed"), "Inner Belt", "Single Star"));

        assertEquals(TagObjectType.SYSTEM, gc.rootType());
        assertEquals(4, gc.requirements().size());

        assertEquals(TagObjectType.PLANET, gc.requirements().get(0).targetType());
        assertEquals(ConstraintKey.REQUIRE_HABITABILITY, gc.requirements().get(0).constraints().get(0).key());

        assertTrue(gc.requirements().get(1).isStack());
        assertEquals(2, gc.requirements().get(1).constraints().size());

        assertEquals(TagObjectType.BELT, gc.requirements().get(2).targetType());
        assertEquals(List.of("INNER_ROCKY"), gc.requirements().get(2).constraints().get(0).values());

        assertEquals(TagObjectType.SYSTEM, gc.requirements().get(3).targetType());
        assertEquals(ConstraintScope.CHILD_STAR, gc.requirements().get(3).constraints().get(0).scope());
        assertEquals(1, gc.requirements().get(3).constraints().get(0).intValue());
    }

    @Test
    void everySeedTagResolvesUnderASystemRoot() {
        List<String> seed = List.of("Lava Planet", "Ocean Planet", "Gas Giant", "Hot Jupiter", "Water World",
                "Habitable World", "Shirt-Sleeve", "Ringed", "Ringed Habitable", "Inner Belt", "Dead Star",
                "Subsurface Ocean Moon", "Binary System", "Single Star");
        GenerationConstraints gc = service.resolve("SolarSystem", seed);
        assertEquals(seed.size(), gc.requirements().size());
        assertEquals(seed, gc.requirements().stream().map(r -> r.tags().get(0)).toList());
    }

    @Test
    void unknownTagIs400Shaped() {
        GenerationConstraintException e = assertThrows(GenerationConstraintException.class,
                () -> service.resolve("Planet", List.of("Frozen World")));
        assertEquals(GenerationConstraintException.Reason.UNKNOWN_TAG, e.getReason());
        assertTrue(e.getMessage().contains("Habitable World"), e.getMessage());
    }
}
