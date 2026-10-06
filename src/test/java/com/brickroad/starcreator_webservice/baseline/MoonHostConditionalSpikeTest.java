package com.brickroad.starcreator_webservice.baseline;

import com.brickroad.starcreator_webservice.creator.MoonCreator;
import com.brickroad.starcreator_webservice.creator.PlanetCreator;
import com.brickroad.starcreator_webservice.creator.SystemCreator;
import com.brickroad.starcreator_webservice.entity.ref.PlanetTypeRef;
import com.brickroad.starcreator_webservice.entity.ud.Moon;
import com.brickroad.starcreator_webservice.entity.ud.Planet;
import com.brickroad.starcreator_webservice.entity.ud.Star;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * T0-c SPIKE (Experiment A) — moon-level conditional hit rates for hierarchical construction (§9b).
 *
 * <p>The population census (T0-b) samples each host once; it cannot tell us the number that sizes the
 * moon retry budget: <em>given one fixed good host, what fraction of {@code MoonCreator} builds yield a
 * habitable moon?</em> This spike answers that directly — it finds good hosts, then re-rolls
 * {@code createMoons} against each fixed host thousands of times and measures the conditional rate.
 *
 * <p>Two host categories are tested because the realistic path to a <b>surface</b>-habitable moon is a
 * large moon around a <b>giant planet in the HZ</b> (moons of terrestrials are tiny). If HZ giants
 * essentially never form (same in-situ-formation gap as hot-Jupiter≈0, doc T3), that is itself the
 * blocker — so we report how common each host category even is.
 *
 * <p>Outputs: per-host build-level hit rate (fraction of builds with ≥1 target moon) → {@code MAX_MOON}
 * budget ≈ 1/rate; per-moon rate; and the max moon mass a host can produce (explains a zero surface rate).
 * Purely observational (no asserts) — resolves budgets + the "Habitable Moon" semantics question (Q3).
 *
 * <pre>
 *   ./mvnw -Dtest=MoonHostConditionalSpikeTest test
 *   ./mvnw -Dtest=MoonHostConditionalSpikeTest -Dspike.search=6000 -Dspike.rerolls=3000 -Dspike.hosts=6 test
 * </pre>
 */
@SpringBootTest
@ActiveProfiles("test")
@Tag("integration")
public class MoonHostConditionalSpikeTest {

    @Autowired private SystemCreator systemCreator;
    @Autowired private PlanetCreator planetCreator;
    @Autowired private MoonCreator moonCreator;

    private static final Set<String> GIANT_HOSTS = Set.of(
            "Gas Giant", "Super-Jupiter", "Ice Giant", "Sub-Neptune", "Mini-Neptune",
            "Puffy Planet", "Warm Neptune", "Hot Neptune");
    private static final Set<String> TERRESTRIAL_HOSTS = Set.of(
            "Terrestrial Planet", "Ocean Planet", "Super-Earth");

    private static final Set<String> SURFACE_HAB = Set.of("EARTH_ANALOG", "HABITABLE_MARGINAL");
    private static final Set<String> SUBSURFACE_HAB = Set.of("SUBSURFACE_HABITABLE");

    /** getMass() returns kilograms; convert to Earth masses for readability. */
    private static final double EARTH_MASS_KG = 5.972e24;

    private record Host(Planet planet, Star star, String category) {}

    @Test
    void moonConditionalRates() {
        int searchBudget = Integer.getInteger("spike.search", 4000);
        int rerolls = Integer.getInteger("spike.rerolls", 2000);
        int hostsPerCat = Integer.getInteger("spike.hosts", 5);

        // ── 1. Search for good hosts (HZ giant / HZ terrestrial) ──
        List<Host> giantHosts = new ArrayList<>();
        List<Host> terrHosts = new ArrayList<>();
        int giantSystems = 0, terrSystems = 0;
        int searched = 0;
        for (; searched < searchBudget; searched++) {
            StarSystem sys = systemCreator.generateSystem();
            boolean sawGiant = false, sawTerr = false;
            for (Star star : sys.getStars()) {
                for (Planet p : star.getPlanets()) {
                    if (!"habitable".equalsIgnoreCase(p.getHabitableZonePosition())) continue;
                    String type = p.getPlanetType();
                    if (GIANT_HOSTS.contains(type)) {
                        sawGiant = true;
                        if (giantHosts.size() < hostsPerCat) giantHosts.add(new Host(p, star, "HZ-giant"));
                    } else if (TERRESTRIAL_HOSTS.contains(type) && p.getMass() >= 0.3 * EARTH_MASS_KG) {
                        sawTerr = true;
                        if (terrHosts.size() < hostsPerCat) terrHosts.add(new Host(p, star, "HZ-terrestrial"));
                    }
                }
            }
            if (sawGiant) giantSystems++;
            if (sawTerr) terrSystems++;
        }

        System.out.println();
        System.out.println("=============== T0-c MOON-HOST CONDITIONAL SPIKE ===============");
        System.out.printf("Searched %d systems.%n", searched);
        System.out.printf("Host availability (systems with ≥1 such host):%n");
        System.out.printf("  HZ giant hosts       : %d / %d systems = %.3f%%  (found %d to test)%n",
                giantSystems, searched, 100.0 * giantSystems / searched, giantHosts.size());
        System.out.printf("  HZ terrestrial hosts : %d / %d systems = %.3f%%  (found %d to test)%n",
                terrSystems, searched, 100.0 * terrSystems / searched, terrHosts.size());
        System.out.println("---------------------------------------------------------------");

        // ── 2. Re-roll moons for each found host ──
        List<Host> all = new ArrayList<>();
        all.addAll(giantHosts);
        all.addAll(terrHosts);
        if (all.isEmpty()) {
            System.out.println("No good hosts found — cannot measure conditional moon rates.");
            System.out.println("===============================================================");
            return;
        }

        for (Host h : all) {
            PlanetTypeRef type = planetCreator.findPlanetTypeByName(h.planet().getPlanetType());
            if (type == null) continue;

            int subBuilds = 0, surfBuilds = 0;
            long moonTotal = 0, subMoons = 0, surfMoons = 0;
            double maxMoonMass = 0;
            long emptyBuilds = 0;

            for (int i = 0; i < rerolls; i++) {
                List<Moon> moons = moonCreator.createMoons(h.planet(), h.star(), type);
                if (moons.isEmpty()) emptyBuilds++;
                boolean sub = false, surf = false;
                for (Moon m : moons) {
                    moonTotal++;
                    maxMoonMass = Math.max(maxMoonMass, m.getMass());
                    String cls = classOf(m);
                    if (SUBSURFACE_HAB.contains(cls)) { sub = true; subMoons++; }
                    if (SURFACE_HAB.contains(cls)) { surf = true; surfMoons++; }
                }
                if (sub) subBuilds++;
                if (surf) surfBuilds++;
            }

            double subBuildRate = 100.0 * subBuilds / rerolls;
            double surfBuildRate = 100.0 * surfBuilds / rerolls;
            System.out.printf("%n[%s] %s  mass=%.2f Me  a=%.3f AU%n",
                    h.category(), h.planet().getPlanetType(), h.planet().getMass() / EARTH_MASS_KG,
                    h.planet().getSemiMajorAxisAU() == null ? 0.0 : h.planet().getSemiMajorAxisAU());
            System.out.printf("   builds=%d  avg moons/build=%.2f  empty builds=%.1f%%  max moon mass=%.4f Me%n",
                    rerolls, (double) moonTotal / rerolls, 100.0 * emptyBuilds / rerolls, maxMoonMass / EARTH_MASS_KG);
            System.out.printf("   subsurface-habitable: build rate %.3f%% (MAX_MOON≈%s)  per-moon %.4f%%%n",
                    subBuildRate, budget(subBuildRate), 100.0 * subMoons / Math.max(1, moonTotal));
            System.out.printf("   surface-habitable   : build rate %.3f%% (MAX_MOON≈%s)  per-moon %.4f%%%n",
                    surfBuildRate, budget(surfBuildRate), 100.0 * surfMoons / Math.max(1, moonTotal));
        }
        System.out.println("===============================================================");
        System.out.println("build rate = fraction of createMoons() builds with ≥1 target moon.");
        System.out.println("MAX_MOON = builds needed for ~99% success ≈ ln(0.01)/ln(1-rate).");
    }

    /** Builds needed for ~99% cumulative success at the given per-build hit rate (percent). */
    private static String budget(double ratePct) {
        if (ratePct <= 0) return "∞";
        double p = ratePct / 100.0;
        return String.valueOf((int) Math.ceil(Math.log(0.01) / Math.log(1 - p)));
    }

    private static String classOf(Moon m) {
        if (m.getHabitability() == null || m.getHabitability().getHabitabilityClass() == null) return "";
        return m.getHabitability().getHabitabilityClass().name();
    }
}
