package com.brickroad.starcreator_webservice.baseline;

import com.brickroad.starcreator_webservice.creator.SystemCreator;
import com.brickroad.starcreator_webservice.entity.ud.Moon;
import com.brickroad.starcreator_webservice.entity.ud.Planet;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.model.habitability.PlanetaryHabitability;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Set;

/**
 * T0 SPIKE — Baseline generation rates for the tag-based generation feature.
 *
 * <p>Measures the <em>natural</em> (unbiased) base rate at which a freshly generated
 * {@link StarSystem} already satisfies the target outcomes of the example request
 * (a "Habitable Water World" and a "Habitable Moon"). These rates tell us the cost of
 * pure rejection sampling (expected attempts ≈ 1 / p) and therefore whether biasing /
 * targeted seeding is required, or whether retry-only is good enough.
 *
 * <p>This is intentionally an observational spike first: it prints a rate table and only
 * asserts loose sanity bounds. Once the numbers are known, the measured rates get frozen
 * into tolerance-band assertions here so future generation changes can't silently drift
 * the base distribution (the baseline-regression guard the feature needs).
 *
 * <p>Run just this class (integration tests run by default; tagged so CI can skip):
 * <pre>  ./mvnw -Dtest=GenerationBaselineRatesTest test
 *   ./mvnw -Dtest=GenerationBaselineRatesTest -Dbaseline.sampleSize=10000 test</pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public class GenerationBaselineRatesTest {

    @Autowired
    private SystemCreator systemCreator;

    /** Surface-habitable classes — the strict reading of "Habitable" (planet or moon). */
    private static final Set<String> SURFACE_HABITABLE = Set.of("EARTH_ANALOG", "HABITABLE_MARGINAL");
    /** Broader "life could exist" reading, including microbial and subsurface-ocean cases. */
    private static final Set<String> LIFE_POSSIBLE = Set.of(
            "EARTH_ANALOG", "HABITABLE_MARGINAL", "BIOSPHERE_POSSIBLE", "SUBSURFACE_HABITABLE");
    /** Liquid-inventory levels that count as a meaningful water endowment. */
    private static final Set<String> WATER_RICH = Set.of("MODERATE", "ABUNDANT", "OCEAN_WORLD");

    @Test
    void measureBaselineRates() {
        int sampleSize = Integer.getInteger("baseline.sampleSize", 2000);

        int habitablePlanet = 0;      // ≥1 surface-habitable planet
        int waterWorld = 0;           // ≥1 planet with WATER volatile + water-rich inventory
        int habitableWaterWorld = 0;  // ≥1 planet that is BOTH surface-habitable AND a water world
        int habitableMoonStrict = 0;  // ≥1 surface-habitable moon
        int habitableMoonBroad = 0;   // ≥1 life-possible moon (incl. subsurface ocean)
        int exampleStrict = 0;        // habitable water world AND surface-habitable moon (the example, strict)
        int exampleBroad = 0;         // habitable water world AND life-possible moon (the example, lenient moon)

        long start = System.currentTimeMillis();
        for (int i = 0; i < sampleSize; i++) {
            StarSystem system = systemCreator.generateSystem();

            boolean sysHabitablePlanet = false;
            boolean sysWaterWorld = false;
            boolean sysHabitableWaterWorld = false;
            boolean sysHabitableMoonStrict = false;
            boolean sysHabitableMoonBroad = false;

            for (Planet planet : system.getPlanets()) {
                boolean pHab = isHabitable(planet.getHabitability(), SURFACE_HABITABLE);
                boolean pWater = isWaterWorld(planet.getVolatileType(), planet.getLiquidInventory());
                if (pHab) sysHabitablePlanet = true;
                if (pWater) sysWaterWorld = true;
                if (pHab && pWater) sysHabitableWaterWorld = true;

                for (Moon moon : planet.getMoons()) {
                    if (isHabitable(moon.getHabitability(), SURFACE_HABITABLE)) sysHabitableMoonStrict = true;
                    if (isHabitable(moon.getHabitability(), LIFE_POSSIBLE)) sysHabitableMoonBroad = true;
                }
            }

            if (sysHabitablePlanet) habitablePlanet++;
            if (sysWaterWorld) waterWorld++;
            if (sysHabitableWaterWorld) habitableWaterWorld++;
            if (sysHabitableMoonStrict) habitableMoonStrict++;
            if (sysHabitableMoonBroad) habitableMoonBroad++;
            if (sysHabitableWaterWorld && sysHabitableMoonStrict) exampleStrict++;
            if (sysHabitableWaterWorld && sysHabitableMoonBroad) exampleBroad++;

            if (sampleSize >= 10 && i % (sampleSize / 10) == 0 && i != 0) {
                System.out.printf("  ... %d / %d generated%n", i, sampleSize);
            }
        }
        double elapsedSec = (System.currentTimeMillis() - start) / 1000.0;

        System.out.println();
        System.out.println("========== T0 BASELINE GENERATION RATES ==========");
        System.out.printf("Sample size: %d systems  (%.1fs, %.1f ms/system)%n",
                sampleSize, elapsedSec, elapsedSec * 1000.0 / sampleSize);
        System.out.println("--------------------------------------------------");
        printRate("Habitable planet (surface)", habitablePlanet, sampleSize);
        printRate("Water world", waterWorld, sampleSize);
        printRate("Habitable WATER WORLD", habitableWaterWorld, sampleSize);
        printRate("Habitable moon (surface, strict)", habitableMoonStrict, sampleSize);
        printRate("Habitable moon (incl. subsurface)", habitableMoonBroad, sampleSize);
        System.out.println("--------------------------------------------------");
        printRate("EXAMPLE strict  (HWW + surface-hab moon)", exampleStrict, sampleSize);
        printRate("EXAMPLE lenient (HWW + life-possible moon)", exampleBroad, sampleSize);
        System.out.println("==================================================");
        System.out.println("Expected attempts = 100 / rate%. If an outcome is too rare for");
        System.out.println("pure rejection sampling, biasing + targeted seeding is required.");
        System.out.println();

        // ── Baseline-regression guard ──
        // Frozen from the T0 spike (5000 systems, 2026-06-30, dev ref data) with generous
        // absolute-percentage tolerances. These describe UNBIASED generation; when Phase 3
        // biasing lands, the null-constraints path must still fall within these bands.
        // Assertions only fire at a statistically meaningful sample size — small smoke runs
        // just print. Rare outcomes (surface-habitable moon) are guarded only against
        // accidental INFLATION, since their absolute rate is too noisy for a lower band.
        org.junit.jupiter.api.Assumptions.assumeTrue(sampleSize >= 1000,
                "Sample size " + sampleSize + " < 1000 — printing only, skipping baseline assertions.");

        assertRate("Habitable planet",        habitablePlanet,      sampleSize, 13.3, 4.0);
        assertRate("Water world",             waterWorld,           sampleSize, 65.0, 7.0);
        assertRate("Habitable water world",   habitableWaterWorld,  sampleSize,  9.9, 4.0);
        assertRate("Subsurface-hab moon",     habitableMoonBroad,   sampleSize, 62.8, 7.0);
        assertRate("Lenient example",         exampleBroad,         sampleSize,  7.0, 3.5);
        // Surface-habitable moons are ~0.3% and physically rare; guard only the ceiling so a
        // future change that accidentally makes them common gets flagged.
        double surfaceMoonPct = habitableMoonStrict * 100.0 / sampleSize;
        org.junit.jupiter.api.Assertions.assertTrue(surfaceMoonPct < 3.0,
                String.format("Surface-habitable moon rate %.3f%% unexpectedly high (baseline ~0.3%%); "
                        + "a generation change may have inflated it.", surfaceMoonPct));
    }

    /** Asserts an observed rate sits within {@code expectedPct ± tolerancePct} (absolute). */
    private static void assertRate(String label, int count, int total, double expectedPct, double tolerancePct) {
        double pct = count * 100.0 / total;
        org.junit.jupiter.api.Assertions.assertTrue(
                Math.abs(pct - expectedPct) <= tolerancePct,
                String.format("%s baseline drift: observed %.3f%%, expected %.1f%% ± %.1f%% [%.1f, %.1f]",
                        label, pct, expectedPct, tolerancePct, expectedPct - tolerancePct, expectedPct + tolerancePct));
    }

    private static void printRate(String label, int count, int total) {
        double pct = count * 100.0 / total;
        String attempts = count == 0 ? "∞ (none observed)" : String.format("~%.0f", 100.0 / pct);
        System.out.printf("%-44s %6d / %d = %6.3f%%   attempts: %s%n",
                label, count, total, pct, attempts);
    }

    private static boolean isHabitable(PlanetaryHabitability hab, Set<String> classes) {
        return hab != null
                && hab.getHabitabilityClass() != null
                && classes.contains(hab.getHabitabilityClass().name());
    }

    private static boolean isWaterWorld(String volatileType, String liquidInventory) {
        return "WATER".equalsIgnoreCase(volatileType)
                && liquidInventory != null
                && WATER_RICH.contains(liquidInventory.toUpperCase());
    }
}
