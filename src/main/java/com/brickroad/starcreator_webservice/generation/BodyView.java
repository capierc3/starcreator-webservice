package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.entity.ud.Asteroid;
import com.brickroad.starcreator_webservice.entity.ud.Moon;
import com.brickroad.starcreator_webservice.entity.ud.OrbitalBand;
import com.brickroad.starcreator_webservice.entity.ud.Planet;
import com.brickroad.starcreator_webservice.entity.ud.Star;
import com.brickroad.starcreator_webservice.entity.ud.StarSystem;
import com.brickroad.starcreator_webservice.enums.BandCategory;
import com.brickroad.starcreator_webservice.enums.ColonizationSuitability;
import com.brickroad.starcreator_webservice.enums.HabitabilityClass;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.brickroad.starcreator_webservice.model.habitability.PlanetaryHabitability;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A uniform, read-only view of one generated body — the adapter that lets the
 * {@link ConstraintValidator} walk the entity graph "by {@code BodyType}" (design T2.3, E3)
 * without knowing whether it is looking at a {@link Planet}, a {@link Moon}, a {@link Star}, a
 * belt {@link OrbitalBand} or an {@link Asteroid}. Each primitive in {@code ConstraintKey}
 * reads exactly one accessor here, so adding a primitive means adding one accessor.
 *
 * <p>Type matching ({@code REQUIRE_BODY_TYPE}) uses {@link #typeNames()}: planet / star / moon
 * match on their {@code *_type_ref.name} (e.g. {@code "Lava Planet"}), belts on
 * {@code belt_type.code} <em>or</em> name (e.g. {@code "INNER_ROCKY"}), asteroids on their type
 * name — the per-scope rule recorded in the V2 migration header.
 */
public abstract class BodyView {

    public abstract TagObjectType type();

    /** Persisted id, or {@code null} before the graph is saved. */
    public abstract Long id();

    public abstract String name();

    /** The identifiers a {@code REQUIRE_BODY_TYPE} set may match (case-insensitive). */
    public abstract Set<String> typeNames();

    public HabitabilityClass habitabilityClass() {
        return null;
    }

    public ColonizationSuitability colonizationSuitability() {
        return null;
    }

    public String volatileType() {
        return null;
    }

    public String liquidInventory() {
        return null;
    }

    public boolean hasRings() {
        return false;
    }

    /** Direct children in the generation tree (stars/planets/belts, moons, asteroids). */
    public abstract List<BodyView> children();

    /** This body's whole subtree, depth-first, excluding itself. */
    public Stream<BodyView> descendants() {
        return children().stream().flatMap(c -> Stream.concat(Stream.of(c), c.descendants()));
    }

    /** Descendants of exactly {@code wanted}; {@code null} = every descendant. */
    public Stream<BodyView> descendants(TagObjectType wanted) {
        return wanted == null ? descendants() : descendants().filter(b -> b.type() == wanted);
    }

    /** A short handle for reports / logs. */
    public BodyRef ref() {
        return new BodyRef(type(), id(), name());
    }

    @Override
    public String toString() {
        return type() + "[" + name() + "]";
    }

    // ---------------------------------------------------------------------------------------

    /** Wrap any generated root. Unsupported objects fail fast. */
    public static BodyView of(Object entity) {
        if (entity instanceof StarSystem s) return new SystemView(s);
        if (entity instanceof Star s) return new StarView(s);
        if (entity instanceof Planet p) return new PlanetView(p);
        if (entity instanceof Moon m) return new MoonView(m);
        if (entity instanceof OrbitalBand b) return new BeltView(b);
        if (entity instanceof Asteroid a) return new AsteroidView(a);
        throw new IllegalArgumentException("No BodyView for "
                + (entity == null ? "null" : entity.getClass().getSimpleName()));
    }

    private static <T> List<BodyView> wrap(Collection<T> entities) {
        if (entities == null) {
            return List.of();
        }
        List<BodyView> out = new ArrayList<>(entities.size());
        for (T e : entities) {
            if (e != null) {
                out.add(of(e));
            }
        }
        return out;
    }

    private static Set<String> names(String... candidates) {
        return Stream.of(candidates).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
    }

    private static List<BodyView> beltsOf(List<OrbitalBand> bands) {
        if (bands == null) {
            return List.of();
        }
        return bands.stream()
                .filter(b -> b.getBandCategory() == BandCategory.BELT)
                .map(b -> (BodyView) new BeltView(b))
                .toList();
    }

    private static HabitabilityClass habClass(PlanetaryHabitability h) {
        return h == null ? null : h.getHabitabilityClass();
    }

    private static ColonizationSuitability colonization(PlanetaryHabitability h) {
        return h == null ? null : h.getColonizationSuitability();
    }

    // ---------------------------------------------------------------------------------------

    static final class SystemView extends BodyView {
        private final StarSystem s;

        SystemView(StarSystem s) {
            this.s = s;
        }

        @Override public TagObjectType type() { return TagObjectType.SYSTEM; }
        @Override public Long id() { return s.getId(); }
        @Override public String name() { return s.getName(); }
        @Override public Set<String> typeNames() { return Set.of(); }

        /** Stars, then every planet, then every belt band in the system (belts hang off stars). */
        @Override
        public List<BodyView> children() {
            List<BodyView> out = new ArrayList<>();
            out.addAll(wrap(s.getStars()));
            out.addAll(wrap(s.getPlanets()));
            out.addAll(beltsOf(s.getBands()));
            return out;
        }
    }

    static final class StarView extends BodyView {
        private final Star star;

        StarView(Star star) {
            this.star = star;
        }

        @Override public TagObjectType type() { return TagObjectType.STAR; }
        @Override public Long id() { return star.getId(); }
        @Override public String name() { return star.getName(); }
        @Override public Set<String> typeNames() { return names(star.getType()); }

        /**
         * Intentionally empty: in the generation tree stars, planets and belts are all children
         * of the SYSTEM (D6). A STAR-rooted request generates a lone star, so there is nothing
         * beneath it to constrain, and listing a star's planets here would double-count them
         * under a SYSTEM root.
         */
        @Override public List<BodyView> children() { return List.of(); }
    }

    static final class PlanetView extends BodyView {
        private final Planet p;

        PlanetView(Planet p) {
            this.p = p;
        }

        @Override public TagObjectType type() { return TagObjectType.PLANET; }
        @Override public Long id() { return p.getId(); }
        @Override public String name() { return p.getName(); }
        @Override public Set<String> typeNames() { return names(p.getPlanetType()); }
        @Override public HabitabilityClass habitabilityClass() { return habClass(p.getHabitability()); }
        @Override public ColonizationSuitability colonizationSuitability() { return colonization(p.getHabitability()); }
        @Override public String volatileType() { return p.getVolatileType(); }
        @Override public String liquidInventory() { return p.getLiquidInventory(); }
        @Override public boolean hasRings() { return Boolean.TRUE.equals(p.getHasRings()); }
        @Override public List<BodyView> children() { return wrap(p.getMoons()); }
    }

    static final class MoonView extends BodyView {
        private final Moon m;

        MoonView(Moon m) {
            this.m = m;
        }

        @Override public TagObjectType type() { return TagObjectType.MOON; }
        @Override public Long id() { return m.getId(); }
        @Override public String name() { return m.getName(); }
        @Override public Set<String> typeNames() { return names(m.getMoonType()); }
        @Override public HabitabilityClass habitabilityClass() { return habClass(m.getHabitability()); }
        @Override public ColonizationSuitability colonizationSuitability() { return colonization(m.getHabitability()); }
        @Override public String volatileType() { return m.getVolatileType(); }
        @Override public String liquidInventory() { return m.getLiquidInventory(); }
        @Override public List<BodyView> children() { return List.of(); }
    }

    static final class BeltView extends BodyView {
        private final OrbitalBand b;

        BeltView(OrbitalBand b) {
            this.b = b;
        }

        @Override public TagObjectType type() { return TagObjectType.BELT; }
        @Override public Long id() { return b.getId(); }
        @Override public String name() { return b.getName(); }

        @Override
        public Set<String> typeNames() {
            return b.getBeltType() == null ? Set.of()
                    : names(b.getBeltType().getCode(), b.getBeltType().getName());
        }

        @Override public List<BodyView> children() { return wrap(b.getNotableAsteroids()); }
    }

    static final class AsteroidView extends BodyView {
        private final Asteroid a;

        AsteroidView(Asteroid a) {
            this.a = a;
        }

        @Override public TagObjectType type() { return TagObjectType.ASTEROID; }
        @Override public Long id() { return a.getId(); }
        @Override public String name() { return a.getName(); }

        @Override
        public Set<String> typeNames() {
            return a.getAsteroidType() == null ? Set.of() : names(a.getAsteroidType().getName());
        }

        @Override public List<BodyView> children() { return List.of(); }
    }
}
