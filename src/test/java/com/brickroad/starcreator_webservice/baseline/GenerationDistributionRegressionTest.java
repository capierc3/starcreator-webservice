package com.brickroad.starcreator_webservice.baseline;

import com.brickroad.starcreator_webservice.probabilityreport.ProbabilityReportGenerator;
import com.brickroad.starcreator_webservice.creator.SystemCreator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T3.5 guard — <b>is the unconstrained generator's output distribution unchanged?</b>
 *
 * <p>{@code GenerationScienceRangeTest} asserts ~45 hand-picked metrics against science ranges
 * and frozen [M] bands. This test is the blunt complement: it takes <em>every categorical
 * distribution</em> the probability report emits (star types, planet types, habitability
 * classes, moon types, belt types, atmosphere classes, volcanism, … ~40 maps) plus every
 * per-system census ratio, and compares each bucket's share to a stored reference report with a
 * purely statistical tolerance. Any bias seam or refactor in Phase 3 that shifts the
 * null-constraints path shows up here even if no [S]/[M] band notices.
 *
 * <p><b>Tolerance.</b> For a bucket with share {@code p} the two-sample binomial sigma is
 * {@code sqrt(p(1-p)(1/N_obs + 1/N_ref))}; a bucket fails when
 * {@code |p_obs - p_ref| > Z*sigma + FLOOR} ({@code Z=5}, {@code FLOOR=0.2 pp}). With ~400
 * comparisons that is far below one false alarm per run while still catching a shift of a
 * couple of percentage points in any common bucket. A bucket present on one side only fails if
 * its share exceeds {@code NEW_BUCKET_PP}.
 *
 * <p><b>Reference.</b> {@code src/test/resources/baseline/distribution_baseline.json} — a trimmed
 * report (count maps + summary + N). Re-capture it <em>deliberately</em> after an intentional
 * generator change, never to make a red run green:
 * <pre>
 *   # capture from a report you have already produced (≥50k recommended):
 *   mvn -Dtest=GenerationDistributionRegressionTest -Dbaseline.capture=true \
 *       -Dbaseline.reportFile=target/probability_reports/system_report_50000_systems.json test
 *   # assert, generating N systems inline (default 10000):
 *   mvn -Dtest=GenerationDistributionRegressionTest -Dbaseline.sampleSize=10000 test
 *   # assert an existing report:
 *   mvn -Dtest=GenerationDistributionRegressionTest -Dbaseline.reportFile=&lt;path&gt; test
 * </pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public class GenerationDistributionRegressionTest {

    private static final String FIXTURE = "baseline/distribution_baseline.json";
    private static final File FIXTURE_SOURCE = new File("src/test/resources/" + FIXTURE);

    private static final double Z = 5.0;
    private static final double FLOOR = 0.002;          // 0.2 percentage points
    private static final double NEW_BUCKET_PP = 0.005;  // a bucket only one side has, at ≥0.5 % → fail
    private static final int MIN_BUCKET_TOTAL = 200;    // maps smaller than this are too noisy to judge

    /** Report sections whose count maps are compared; everything else is ignored. */
    private static final Set<String> SECTIONS = Set.of(
            "stars", "planets", "moons", "rings", "trojans", "notableAsteroids", "belts",
            "climate", "surfaceDeposits", "orbitalStability");
    /** Sub-paths that are per-type breakdowns / cross-tabs / raw bins — not first-order distributions. */
    private static final List<String> SKIP_PATH_PARTS = List.of(
            "perType", "perTypePType", "perTypeTrinary", "crossReference", "companionOrbits", "summary");

    @Autowired
    private SystemCreator systemCreator;

    @Test
    public void unconstrainedDistributionsMatchReference() throws IOException {
        Map<String, Object> report = loadOrGenerateReport();
        Map<String, Object> observed = trim(report);

        if (Boolean.getBoolean("baseline.capture")) {
            capture(observed);
            return;
        }

        Map<String, Object> reference = loadFixture();
        assertNotNull(reference, "No reference fixture at " + FIXTURE
                + " — run once with -Dbaseline.capture=true -Dbaseline.reportFile=<report>");

        List<String> failures = compare(observed, reference);
        System.out.println("====================================================================");
        if (failures.isEmpty()) {
            System.out.println("Distribution regression: all buckets within tolerance.");
        } else {
            failures.forEach(f -> System.out.println("  OUT: " + f));
        }
        assertTrue(failures.isEmpty(), failures.size() + " distribution bucket(s) drifted:\n  "
                + String.join("\n  ", failures));
    }

    // ── report acquisition ──────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private Map<String, Object> loadOrGenerateReport() throws IOException {
        String existing = System.getProperty("baseline.reportFile");
        File f;
        if (existing != null && !existing.isBlank()) {
            f = new File(existing);
            assertTrue(f.isFile(), "baseline.reportFile not found: " + f.getAbsolutePath());
        } else {
            int sampleSize = Integer.getInteger("baseline.sampleSize", 10_000);
            System.out.printf("Generating %d-system probability report for distribution regression...%n", sampleSize);
            new ProbabilityReportGenerator(systemCreator, sampleSize).generate();
            f = new File("target/probability_reports/system_report_" + sampleSize + "_systems.json");
            assertTrue(f.isFile(), "report not produced: " + f.getAbsolutePath());
        }
        return new ObjectMapper().readValue(f, Map.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadFixture() throws IOException {
        try (InputStream in = GenerationDistributionRegressionTest.class.getClassLoader()
                .getResourceAsStream(FIXTURE)) {
            return in == null ? null : new ObjectMapper().readValue(in, Map.class);
        }
    }

    private static void capture(Map<String, Object> trimmed) throws IOException {
        FIXTURE_SOURCE.getParentFile().mkdirs();
        new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT).writeValue(FIXTURE_SOURCE, trimmed);
        System.out.println("Captured distribution baseline (N=" + trimmed.get("systemCount") + ", "
                + ((Map<?, ?>) trimmed.get("distributions")).size() + " maps) -> " + FIXTURE_SOURCE.getPath());
    }

    // ── trimming: report → { systemCount, summary, distributions{path → counts} } ─────────

    @SuppressWarnings("unchecked")
    static Map<String, Object> trim(Map<String, Object> report) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> meta = (Map<String, Object>) report.getOrDefault("metadata", Map.of());
        out.put("systemCount", ((Number) meta.getOrDefault("systemCount", 0)).intValue());
        out.put("summary", new TreeMap<>((Map<String, Object>) report.getOrDefault("summary", Map.of())));

        Map<String, Map<String, Long>> dists = new TreeMap<>();
        for (String section : SECTIONS) {
            Object node = report.get(section);
            if (node instanceof Map<?, ?> m) {
                collectCountMaps(section, (Map<String, Object>) m, dists);
            }
        }
        out.put("distributions", dists);
        return out;
    }

    /** Depth-first: any map whose values are all integral numbers (≥2 entries) is a count map. */
    @SuppressWarnings("unchecked")
    private static void collectCountMaps(String path, Map<String, Object> node, Map<String, Map<String, Long>> into) {
        for (String skip : SKIP_PATH_PARTS) {
            if (path.endsWith("." + skip)) {
                return;
            }
        }
        if (node.size() >= 2 && node.values().stream().allMatch(GenerationDistributionRegressionTest::isIntegral)) {
            Map<String, Long> counts = new TreeMap<>();
            node.forEach((k, v) -> counts.put(k, ((Number) v).longValue()));
            into.put(path, counts);
            return;
        }
        for (Map.Entry<String, Object> e : node.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> child) {
                collectCountMaps(path + "." + e.getKey(), (Map<String, Object>) child, into);
            }
        }
    }

    private static boolean isIntegral(Object v) {
        return v instanceof Integer || v instanceof Long
                || (v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue()));
    }

    // ── comparison ──────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    static List<String> compare(Map<String, Object> observed, Map<String, Object> reference) {
        List<String> failures = new ArrayList<>();
        long nObs = ((Number) observed.get("systemCount")).longValue();
        long nRef = ((Number) reference.get("systemCount")).longValue();
        System.out.printf("Distribution regression: observed N=%d vs reference N=%d%n", nObs, nRef);

        // 1. per-system census ratios (summary.X / systems)
        Map<String, Object> sObs = (Map<String, Object>) observed.get("summary");
        Map<String, Object> sRef = (Map<String, Object>) reference.get("summary");
        for (String key : new TreeSet<>(sRef.keySet())) {
            if (key.equals("systems") || !(sRef.get(key) instanceof Number) || !(sObs.get(key) instanceof Number)) {
                continue;
            }
            long cObs = ((Number) sObs.get(key)).longValue();
            long cRef = ((Number) sRef.get(key)).longValue();
            if (cObs == 0 && cRef == 0) {
                continue;
            }
            double rObs = (double) cObs / nObs, rRef = (double) cRef / nRef;
            // Poisson-ish: relative sigma ≈ sqrt(1/cObs + 1/cRef)
            double relSigma = Math.sqrt(1.0 / Math.max(1, cObs) + 1.0 / Math.max(1, cRef));
            double tol = Z * relSigma + 0.01;
            double rel = Math.abs(rObs - rRef) / Math.max(rRef, 1e-9);
            System.out.printf("  %-34s %9.4f /sys  ref %9.4f  (rel diff %.2f%%, tol %.2f%%) %s%n",
                    "summary." + key, rObs, rRef, rel * 100, tol * 100, rel <= tol ? "" : "<-- OUT");
            if (rel > tol) {
                failures.add(String.format("summary.%s/system = %.4f vs ref %.4f (rel %.2f%% > tol %.2f%%)",
                        key, rObs, rRef, rel * 100, tol * 100));
            }
        }

        // 2. every categorical distribution
        Map<String, Map<String, Number>> dObs = (Map<String, Map<String, Number>>) observed.get("distributions");
        Map<String, Map<String, Number>> dRef = (Map<String, Map<String, Number>>) reference.get("distributions");
        for (String path : new TreeSet<>(dRef.keySet())) {
            Map<String, Number> ref = dRef.get(path);
            Map<String, Number> obs = dObs.get(path);
            long tRef = total(ref);
            // A rare breakdown (e.g. moons of Hot Jupiters) may simply not occur in a smaller
            // sample; judge only maps big enough on both sides. Scale the reference floor to the
            // observed sample so a 50k fixture doesn't demand buckets a 10k run can't fill.
            long refFloor = Math.max(MIN_BUCKET_TOTAL, Math.round(MIN_BUCKET_TOTAL * (double) nRef / nObs));
            if (tRef < refFloor) {
                System.out.printf("  %-60s skipped (reference total %d < %d)%n", path, tRef, refFloor);
                continue;
            }
            if (obs == null) {
                failures.add(path + ": distribution missing from observed report (reference total " + tRef + ")");
                continue;
            }
            long tObs = total(obs);
            if (tObs < MIN_BUCKET_TOTAL) {
                System.out.printf("  %-60s skipped (observed total %d)%n", path, tObs);
                continue;
            }
            Set<String> keys = new TreeSet<>(ref.keySet());
            keys.addAll(obs.keySet());
            int out = 0;
            for (String k : keys) {
                double pObs = obs.getOrDefault(k, 0).doubleValue() / tObs;
                double pRef = ref.getOrDefault(k, 0).doubleValue() / tRef;
                boolean oneSided = !ref.containsKey(k) || !obs.containsKey(k);
                double p = (pObs + pRef) / 2;
                double sigma = Math.sqrt(Math.max(p * (1 - p), 1e-12) * (1.0 / tObs + 1.0 / tRef));
                double tol = Z * sigma + FLOOR;
                double diff = Math.abs(pObs - pRef);
                boolean bad = oneSided ? Math.max(pObs, pRef) >= NEW_BUCKET_PP : diff > tol;
                if (bad) {
                    out++;
                    failures.add(String.format("%s[%s] = %.3f%% vs ref %.3f%% (diff %.3f pp > tol %.3f pp)%s",
                            path, k, pObs * 100, pRef * 100, diff * 100, tol * 100,
                            oneSided ? " [bucket present on one side only]" : ""));
                }
            }
            System.out.printf("  %-60s %3d buckets, totals %7d / %-7d %s%n",
                    path, keys.size(), tObs, tRef, out == 0 ? "ok" : out + " OUT");
        }
        for (String path : dObs.keySet()) {
            if (!dRef.containsKey(path) && total(dObs.get(path)) >= MIN_BUCKET_TOTAL) {
                failures.add(path + ": new distribution not in reference (re-capture if intentional)");
            }
        }
        return failures;
    }

    private static long total(Map<String, Number> m) {
        return m.values().stream().mapToLong(Number::longValue).sum();
    }
}
