# E4 — Moon-Formation Realism (large moons)

> **Status:** Not started · **Priority:** P3 · **Depends on:** none (independent generator physics)
> **Owner:** Chase · Part of [Epics](README.md) · relates to E1 Q3 / T5

## Problem / Goal

The generator currently models **only one** of the three real moon-formation channels, so it can never
produce a large (Mars-mass+) moon — which is why the T0-c spike found zero surface-habitable moons
(see E1 §9d). This is a **model gap, not a physical impossibility.** Add the missing channels so large
moons occur *rarely*, matching current science.

| Channel | Moon/planet mass ratio | In generator? |
|---------|------------------------|---------------|
| Circumplanetary-disk co-accretion (Galilean moons, Titan) | ~10⁻⁴ | ✅ only this |
| **Giant impact** (how Earth's Moon formed; up to ~4% of a <2.5 M⊕ planet into orbit) | 10⁻² – 10⁻³ | ❌ |
| **Gravitational capture** of a large body ("Grand Theft Moons") | up to planet-sized | ❌ |

Surface-habitable moons need roughly **≥ 0.1–0.25 M⊕** (to retain a durable atmosphere + a dynamo).
Adding giant-impact/capture makes such moons *rarely* possible.

Refs: [Williams/Kasting/Wade 1997](https://www.nature.com/articles/385234a0),
[Heller & Barnes 2013](https://arxiv.org/pdf/1209.5323),
[disk ~10⁻⁴ cap](https://www.nature.com/articles/s41467-022-28063-8),
["Grand Theft Moons" 2025](https://www.aanda.org/articles/aa/full_html/2025/07/aa54168-25/aa54168-25.html).

## Relationship

**Orthogonal to E1** — a pure generator-physics change. It does **not** touch the tag framework; it just
makes new tags (`Large Moon`, `Surface-Habitable Moon`) *satisfiable*. This is the intended
"new capability = code, new tag = data" split. E1 **Q3 was resolved 2026-10-06** as "subsurface-inclusive for MVP, surface deferred here" — this epic owns the surface-habitable-moon follow-up (task 4).

## Scope (first cut)

- **In:** giant-impact and capture moon-formation channels in `MoonCreator`, with realistic (rare)
  probabilities; large moons feed the existing habitability pipeline.
- **Out:** exotic binary-planet / co-formation scenarios (later).

## Key design decisions

- Formation-channel probabilities (must stay *rare* — keep the population science-accurate).
- Trigger model: when does a system get a giant-impact or captured large moon? (host mass, dynamical
  history, capture cross-section.)
- Interaction with the existing circumplanetary-disk mass-budget model (add channels, don't break the
  ~10⁻⁴ default).

## Open questions

- Exact rarity to target so the [E1 baseline guard](tag-based-generation.md) stays green (moon-mass and
  habitability distributions will shift — must re-baseline deliberately).
- Whether captured large moons imply retrograde/inclined orbits (realism detail).

## Phases / tasks (rough)

1. Giant-impact channel for terrestrial/super-Earth hosts (largest-moon mass boost, rare).
2. Capture channel for giant hosts (rare large captured moon; orbital signatures).
3. Re-baseline moon distributions in the E1 science-range test; add large-moon metrics.
4. **Tag update (owed to E1 Q3):** seed `Surface-Habitable Moon` (`REQUIRE_HABITABILITY(MOON, {EARTH_ANALOG, HABITABLE_MARGINAL})`) and `Large Moon`; if a general `Habitable Moon` tag exists by then, confirm its inclusive set now returns surface moons. Pure data rows (V-next migration), no E1 code change.

## Changelog

| date | change |
|------|--------|
| 2026-10-06 | E1 Q3 resolved (a); this epic now owns the `Surface-Habitable Moon` tag follow-up (task 4). |
| 2026-07-01 | Epic created. Corrects the T0-c over-claim: surface-habitable moons are real-but-rare; this fills the missing formation channels. |
