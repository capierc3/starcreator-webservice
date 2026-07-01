package com.brickroad.starcreator_webservice.baseline;

import com.brickroad.starcreator_webservice.creator.SystemCreator;
import com.brickroad.starcreator_webservice.probabilityreport.ProbabilityReportGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T0-b / T0-b2 — Baseline guard for <em>unbiased</em> generation.
 *
 * <p>Runs the probability report, parses the JSON, and checks distributions at two rigor levels:
 * <ul>
 *   <li><b>[S] science-anchored</b> — asserted against real astrophysical occurrence rates (with
 *       wiggle room). Fire at N ≥ {@value #MIN_FOR_ASSERT}. Catch <em>wrongness</em>.</li>
 *   <li><b>[M] measured-baseline</b> — frozen from the 100k run (2026-06-30) ± tolerance. Fire only
 *       at N ≥ {@value #MIN_FOR_MEASURED} (values too noisy below that). Catch <em>change</em> —
 *       these guard the outputs a creator refactor could silently shift even on the null path.</li>
 * </ul>
 *
 * <p><b>Modes:</b> inline ({@code -Dscience.sampleSize}, default 1000) or existing report
 * ({@code -Dscience.reportFile=<path>}). The fast 1000-run asserts [S] and prints [M]; a ≥50k run
 * (or the 100k file) asserts both.
 *
 * <pre>
 *   ./mvnw -Dtest=GenerationScienceRangeTest test                                  # [S] only, fast
 *   ./mvnw -Dtest=GenerationScienceRangeTest -Dscience.sampleSize=100000 test      # [S]+[M]
 *   ./mvnw -Dtest=GenerationScienceRangeTest -Dscience.reportFile=target/probability_reports/system_report_100000_systems.json test
 * </pre>
 *
 * <p><b>[S] sources:</b> solar-neighbourhood spectral census; Raghavan 2010 + CfA "most stars are
 * single"; Kepler (small ≫ giant, Petigura 2013); hot-Jupiter ~1% (Wright 2012); η⊕ (Bryson 2021);
 * compact-system stability; NASA Roadmap to Ocean Worlds (subsurface oceans common, surface ~none).
 * <br><b>[M] baselines:</b> frozen from {@code system_report_100000_systems.json} (see inline values).
 */
@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public class GenerationScienceRangeTest {

    /** Below this, science [S] assertions print only. */
    private static final int MIN_FOR_ASSERT = 500;
    /** Below this, measured [M] baselines print only (too noisy to pin). */
    private static final int MIN_FOR_MEASURED = 50_000;

    @Autowired
    private SystemCreator systemCreator;

    @Test
    void scienceRangeBaseline() throws Exception {
        Map<String, Object> report;
        String existing = System.getProperty("science.reportFile");

        if (existing != null && !existing.isBlank()) {
            File f = new File(existing);
            assertTrue(f.isFile(), "science.reportFile not found: " + f.getAbsolutePath());
            System.out.println("Loading existing report: " + f.getAbsolutePath());
            report = new ObjectMapper().readValue(f, Map.class);
        } else {
            int sampleSize = Integer.getInteger("science.sampleSize", 1000);
            System.out.printf("Generating %d-system probability report...%n", sampleSize);
            new ProbabilityReportGenerator(systemCreator, sampleSize).generate();
            File f = new File("target/probability_reports/system_report_" + sampleSize + "_systems.json");
            assertTrue(f.isFile(), "Expected report not written: " + f.getAbsolutePath());
            report = new ObjectMapper().readValue(f, Map.class);
        }

        assertReport(report);
    }

    // ════════════════════════════════════════════════════════════════════════
    //  Assertion logic (pure over a parsed report — reused by both modes)
    // ════════════════════════════════════════════════════════════════════════

    private void assertReport(Map<String, Object> report) {
        int n = intOf(mapOf(report, "metadata").get("systemCount"));
        Map<String, Object> summary = mapOf(report, "summary");
        Map<String, Object> stars = mapOf(report, "stars");
        Map<String, Object> planets = mapOf(report, "planets");
        Map<String, Object> moons = mapOf(report, "moons");
        Map<String, Object> stability = mapOf(report, "orbitalStability");

        boolean sci = n >= MIN_FOR_ASSERT;
        boolean meas = n >= MIN_FOR_MEASURED;
        System.out.println();
        System.out.println("==================== T0-b SCIENCE-RANGE BASELINE ====================");
        System.out.printf("Systems: %d   [S] %s   [M] %s%n", n,
                sci ? "ASSERTED" : "print-only", meas ? "ASSERTED" : "print-only (N<" + MIN_FOR_MEASURED + ")");

        // ─────────────────────────── STARS ───────────────────────────
        System.out.println("\n-- STARS --");
        Map<String, Object> starTypes = mapOf(stars, "types");
        long msO = count(starTypes, "Main Sequence O"), msB = count(starTypes, "Main Sequence B");
        long msA = count(starTypes, "Main Sequence A"), msF = count(starTypes, "Main Sequence F");
        long msG = count(starTypes, "Main Sequence G"), msK = count(starTypes, "Main Sequence K");
        long msM = count(starTypes, "Main Sequence M");
        long msTot = msO + msB + msA + msF + msG + msK + msM;
        double mPct = pct("[S] M dwarf (of MS)", msM, msTot, 68, 82);
        double kPct = pct("[S] K dwarf (of MS)", msK, msTot, 8, 17);
        double gPct = pct("[S] G dwarf (of MS)", msG, msTot, 4, 11);
        double fPct = pct("[S] F (of MS)", msF, msTot, 1, 5.5);
        double aPct = pct("[S] A (of MS)", msA, msTot, 0.1, 2);
        double obPct = pct("[S] O+B (of MS)", msO + msB, msTot, 0, 1.5);

        Map<String, Object> amounts = mapOf(stars, "amounts");
        long single = count(amounts, "1"), doubles = count(amounts, "2"), triple = count(amounts, "3");
        double singlePct = pct("[S] single-star systems", single, n, 58, 78);
        double multiPct = pct("[S] multiple-star systems", doubles + triple, n, 22, 42);
        double triplePct = pct("[S] triple+ systems", triple, n, 1, 10);

        // [M] binary configuration split (of systems) — frozen @100k.
        Map<String, Object> bin = mapOf(stars, "binaryConfigurations");
        printDist("[M] binaryConfigurations", bin);
        double cfgSingle = 100.0 * count(bin, "SINGLE") / n;
        double cfgPType = 100.0 * count(bin, "P_TYPE") / n;
        double cfgSClose = 100.0 * count(bin, "S_TYPE_CLOSE") / n;
        double cfgSWide = 100.0 * count(bin, "S_TYPE_WIDE") / n;
        double cfgHBin = 100.0 * count(bin, "HIERARCHICAL_BINARY_THIRD") / n;
        double cfgHTri = 100.0 * count(bin, "HIERARCHICAL_TRIPLE") / n;
        double starsPerSys = ratio("[M] stars / system", count(summary, "stars"), n);

        // ─────────────────────────── PLANETS ───────────────────────────
        System.out.println("\n-- PLANETS --");
        Map<String, Object> pTypes = mapOf(planets, "types");
        long allP = sumAll(pTypes);
        long gas = sum(pTypes, "Gas Giant", "Super-Jupiter", "Hot Jupiter", "Puffy Planet");
        long nep = sum(pTypes, "Mini-Neptune", "Sub-Neptune", "Ice Giant", "Hot Neptune", "Warm Neptune");
        long terr = sum(pTypes, "Hot Rocky Planet", "Desert Planet", "Lava Planet", "Iron Planet",
                "Carbon Planet", "Terrestrial Planet", "Ocean Planet", "Ice World", "Dwarf Planet");
        long se = count(pTypes, "Super-Earth");
        double gasPct = pct("[S] gas giants (of planets)", gas, allP, 2, 25);
        double smallPct = pct("[S] small terr+SE+Nep (of planets)", terr + se + nep, allP, 55, 100);
        double hotJPct = pct("[S] hot Jupiters (of planets)", count(pTypes, "Hot Jupiter"), allP, 0, 5);

        Map<String, Object> hab = mapOf(planets, "habitabilityClasses");
        long habTot = sumAll(hab);
        double surfHabPct = pct("[S] surface-habitable (of planets)",
                sum(hab, "EARTH_ANALOG", "HABITABLE_MARGINAL"), habTot, 0.5, 12);
        printDist("[M] habitabilityClasses", hab);
        double hcInhosp = 100.0 * count(hab, "INHOSPITABLE") / habTot;
        double hcExtreme = 100.0 * count(hab, "EXTREME_ENVIRONMENT") / habTot;
        double hcTerraHard = 100.0 * count(hab, "TERRAFORMABLE_HARD") / habTot;
        double hcBio = 100.0 * count(hab, "BIOSPHERE_POSSIBLE") / habTot;

        double hzPct = pct("[S] in habitable zone (of planets)",
                count(mapOf(planets, "habitableZonePositions"), "habitable"), allP, 1, 12);

        Map<String, Object> vol = mapOf(planets, "volatileTypes");
        double waterVolPct = pct("[S] WATER volatile (of assessed)", count(vol, "WATER"), sumAll(vol), 35, 100);
        Map<String, Object> liq = mapOf(planets, "liquidInventories");
        long liqTot = sumAll(liq);
        printDist("[M] liquidInventories", liq);
        double liAbundant = 100.0 * count(liq, "ABUNDANT") / liqTot;
        double liNone = 100.0 * count(liq, "NONE") / liqTot;
        double liModerate = 100.0 * count(liq, "MODERATE") / liqTot;

        Map<String, Object> pSum = mapOf(planets, "summary");
        double avgEsi = doubleOf(pSum.get("avgEsi"));
        double avgHab = doubleOf(pSum.get("avgHabScore"));
        double avgMass = doubleOf(pSum.get("avgMass"));
        double avgRadius = doubleOf(pSum.get("avgRadius"));
        printVal("[M] avg ESI", avgEsi);
        printVal("[M] avg hab score", avgHab);
        printVal("[M] avg mass (Me)", avgMass);
        printVal("[M] avg radius (Re)", avgRadius);
        double planetsPerSys = ratio("[M] planets / system", allP, n);

        // ─────────────────────────── MOONS ───────────────────────────
        System.out.println("\n-- MOONS --");
        Map<String, Object> moonHab = mapOf(mapOf(moons, "habitability"), "habitabilityClasses");
        long moonHabTot = sumAll(moonHab);
        long moonAssessed = intOf(moons.getOrDefault("moonsAssessed", moonHabTot));
        double moonSubHabPct = pct("[S] subsurface-habitable (of assessed moons)",
                count(moonHab, "SUBSURFACE_HABITABLE"), moonHabTot, 5, 45);
        double moonSurfHabPct = pct("[S] surface-habitable (of assessed moons)",
                sum(moonHab, "EARTH_ANALOG", "HABITABLE_MARGINAL"), moonHabTot, 0, 1.5);
        double moonsPerPlanet = ratio("[M] moons / planet", count(summary, "moons"), (int) Math.max(1, allP));
        double moonSubOceanPct = pct("[M] moons w/ subsurface ocean",
                intOf(moons.get("moonsWithSubsurfaceOcean")), moonAssessed, 0, 100);

        // ─────────────────────────── STABILITY ───────────────────────────
        System.out.println("\n-- ORBITAL STABILITY --");
        Map<String, Object> stab = mapOf(stability, "stabilityClassification");
        long stabTot = sumAll(stab);
        double stablePct = pct("[S] STABLE pairs", count(stab, "STABLE"), stabTot, 78, 100);
        double unstablePct = pct("[S] UNSTABLE+CROSSING pairs",
                count(stab, "UNSTABLE") + count(stab, "CROSSING"), stabTot, 0, 12);

        // ─────────────────────────── CENSUS ───────────────────────────
        System.out.println("\n-- CENSUS --");
        double beltsPerSys = ratio("[M] belts / system", count(summary, "belts"), n);
        double ringsPerSys = ratio("[M] rings / system", count(summary, "rings"), n);
        double trojansPerSys = ratio("[M] trojan swarms / system", count(summary, "trojans"), n);
        double moonletsPerSys = ratio("[M] moonlets / system", count(summary, "moonlets"), n);
        System.out.println("====================================================================");

        if (!sci) {
            Assumptions.assumeTrue(false, "N=" + n + " < " + MIN_FOR_ASSERT + " — printed only.");
            return;
        }

        // ─────────── [S] SCIENCE-ANCHORED (N ≥ 500) ───────────
        band("M-dwarf share of MS", mPct, 68, 82);
        band("K-dwarf share of MS", kPct, 8, 17);
        band("G-dwarf share of MS", gPct, 4, 11);
        band("F share of MS", fPct, 1, 5.5);
        band("A share of MS", aPct, 0.1, 2);
        band("O+B share of MS", obPct, 0, 1.5);
        band("Single-star systems", singlePct, 58, 78);
        band("Multiple-star systems", multiPct, 22, 42);
        band("Triple+ systems", triplePct, 1, 10);
        band("Gas-giant share of planets", gasPct, 2, 25);
        band("Small-planet share of planets", smallPct, 55, 100);
        band("Hot-Jupiter share of planets", hotJPct, 0, 5);
        band("Surface-habitable planets", surfHabPct, 0.5, 12);
        band("Planets in habitable zone", hzPct, 1, 12);
        band("WATER dominant volatile", waterVolPct, 35, 100);
        band("Subsurface-habitable moons", moonSubHabPct, 5, 45);
        band("Surface-habitable moons (rare)", moonSurfHabPct, 0, 1.5);
        band("Orbitally STABLE pairs", stablePct, 78, 100);
        band("Orbitally UNSTABLE+CROSSING pairs", unstablePct, 0, 12);

        // [M] baselines printed above; asserted only at N ≥ MIN_FOR_MEASURED (too noisy below).
        if (!meas) return;

        // ─────────── [M] MEASURED-BASELINE (N ≥ 50k) — frozen @100k 2026-06-30 ───────────
        // Binary configuration split (% of systems)
        band("[M] SINGLE config", cfgSingle, 66, 74);          // 69.98
        band("[M] P_TYPE config", cfgPType, 8.5, 11.5);        // 9.99
        band("[M] S_TYPE_CLOSE config", cfgSClose, 6.3, 8.9);  // 7.55
        band("[M] S_TYPE_WIDE config", cfgSWide, 6.2, 8.8);    // 7.45
        band("[M] HIER_BINARY_THIRD config", cfgHBin, 2.7, 4.5); // 3.54
        band("[M] HIER_TRIPLE config", cfgHTri, 1.0, 2.1);     // 1.49
        // Census per system
        band("[M] stars/system", starsPerSys, 1.31, 1.39);        // 1.351
        band("[M] planets/system", planetsPerSys, 4.65, 5.20);    // 4.915
        band("[M] moons/planet", moonsPerPlanet, 2.55, 2.92);     // 2.733
        band("[M] belts/system", beltsPerSys, 0.89, 1.03);        // 0.958
        band("[M] rings/system", ringsPerSys, 0.72, 0.85);        // 0.782
        band("[M] trojans/system", trojansPerSys, 1.68, 1.92);    // 1.795
        band("[M] moonlets/system", moonletsPerSys, 74, 89);      // 81.13
        // Planet averages
        band("[M] avg ESI", avgEsi, 0.17, 0.23);                  // 0.20
        band("[M] avg hab score", avgHab, 12.8, 15.8);            // 14.27
        band("[M] avg mass (Me)", avgMass, 82, 101);              // 91.23
        band("[M] avg radius (Re)", avgRadius, 3.25, 3.80);       // 3.52
        // Planet habitability-class mix (% of planets)
        band("[M] INHOSPITABLE planets", hcInhosp, 42, 50);       // 46.21
        band("[M] EXTREME_ENVIRONMENT planets", hcExtreme, 21.5, 27); // 24.20
        band("[M] TERRAFORMABLE_HARD planets", hcTerraHard, 14, 18.5); // 16.30
        band("[M] BIOSPHERE_POSSIBLE planets", hcBio, 5.5, 8.0);  // 6.77
        // Planet liquid-inventory mix (% of assessed)
        band("[M] ABUNDANT liquid", liAbundant, 29.5, 37);        // 33.16
        band("[M] NONE liquid", liNone, 27.5, 34.5);              // 30.93
        band("[M] MODERATE liquid", liModerate, 20.5, 26);        // 23.22
        // Moon subsurface ocean prevalence (% of assessed moons)
        band("[M] moons w/ subsurface ocean", moonSubOceanPct, 25, 33); // 28.79
    }

    // ── helpers ──

    private static double pct(String label, long count, long total, double lo, double hi) {
        double p = total == 0 ? 0 : count * 100.0 / total;
        System.out.printf("%-40s %8d / %-7d = %7.3f%%  expect [%.2f, %.2f] %s%n",
                label, count, total, p, lo, hi, (p >= lo && p <= hi) ? "OK" : "<-- OUT");
        return p;
    }

    private static double ratio(String label, long count, int systems) {
        double r = systems == 0 ? 0 : (double) count / systems;
        System.out.printf("%-40s %8d / %-7d = %7.3f /sys%n", label, count, systems, r);
        return r;
    }

    private static void printVal(String label, Object v) {
        System.out.printf("%-40s %s%n", label, v);
    }

    private static void printDist(String label, Map<String, Object> dist) {
        long total = sumAll(dist);
        System.out.printf("%-40s (of %d)%n", label, total);
        for (Map.Entry<String, Object> e : dist.entrySet()) {
            long c = intOf(e.getValue());
            System.out.printf("       %-32s %8d = %6.2f%%%n", e.getKey(), c, total == 0 ? 0 : c * 100.0 / total);
        }
    }

    private static void band(String label, double val, double lo, double hi) {
        assertTrue(val >= lo && val <= hi,
                String.format("%s = %.3f outside baseline range [%.3f, %.3f]", label, val, lo, hi));
    }

    private static long count(Map<String, Object> map, String key) {
        return intOf(map.getOrDefault(key, 0));
    }

    private static long sum(Map<String, Object> map, String... keys) {
        long t = 0;
        for (String k : keys) t += intOf(map.getOrDefault(k, 0));
        return t;
    }

    private static long sumAll(Map<String, Object> map) {
        long t = 0;
        for (Object v : map.values()) t += intOf(v);
        return t;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(Map<String, Object> parent, String key) {
        Object v = parent.get(key);
        return v instanceof Map ? (Map<String, Object>) v : new LinkedHashMap<>();
    }

    private static int intOf(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : 0;
    }

    private static double doubleOf(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0.0;
    }
}
