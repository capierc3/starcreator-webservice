# Tag-Based Object Generation — Design Doc & Task Board

> **Status:** 🟡 Design locked, implementation not started
> **Owner:** Chase Pierce
> **Created:** 2026-06-30
> **Branch target:** `feature/tag-based-generation` (TBD)

---

## 1. User Story

> As a user I want to call the API and get back a Solar System (or Planet, Moon, …) that
> includes the objects and properties I'm looking for, so I don't have to repeatedly roll
> random systems by hand until one fits my needs.

**Example request:**

```json
POST /api/v1/generate
{
  "objectType": "SolarSystem",
  "tags": ["Habitable Water World", "Habitable Moon"]
}
```

Returns a generated `SolarSystem` containing a habitable water world **and** a habitable moon.

**Requirements pulled from the story:**

1. `objectType` (String) + `tags` (String[]) request shape.
2. Tags are **stored in the DB** so users can author new tags **without code changes** (future API to add tags).
3. Object builders call sub-builders (System → Planet → Moon), and those sub-builders are
   **callable directly from the API** too (`/planet`, `/moon`, …).
4. **Realism is non-negotiable** — see Guiding Principle.

---

## 2. Guiding Principle — Realism

The backend's core value is an accurate galaxy generator grounded in current science and physics.
Generation is weighted-random over physically-grounded `ref.*` tables run through full creator
pipelines (orbital mechanics, Stefan-Boltzmann temperatures, tidal heating, binary stability limits).

**Tags must never fabricate or overwrite computed physical values.** They may only *bias the rolls*
and *validate the result*. We search reality for a matching system; we don't paint one.

---

## 3. Locked Decisions

| # | Decision | Choice | Rationale |
|---|----------|--------|-----------|
| D1 | Tag extensibility | **Primitive-composition** | A tag is a DB row composing a fixed, code-known vocabulary of constraint primitives. New tag = data only. New *primitive kind* = code. (Not a fully generic rule engine.) |
| D2 | Generation strategy | **Hierarchical constrained construction** (nested rejection with backtracking) | Reject at the *cheapest sufficient level*, top-down: reroll **stars** until a habitable-capable star → under it reroll **planets** until a good HZ host → under it build **many moons** and keep the fit. Costs **add per level** instead of **multiplying across the joint outcome**. Each builder is independently constrainable + retryable (mirrors the "sub-builders callable directly" story). Backtrack up a level when a fixed parent can't satisfy the child. Retry-at-whole-system is only the outer fallback. See §9b. |
| D3 | Unsatisfiable policy | **Best-effort + report** | Never fail on physics. Response carries per-tag satisfied/unsatisfied + seed + attempt count. No strict/422 mode in v1. |
| D4 | v1 scope | **System + Planet + Moon** | Covers the example end-to-end and the parent→child builder chain. Built so Belt/Asteroid/Star/Sector slot in with minimal work (see §7). |

---

## 4. Architecture Overview

```
                 ┌──────────────────────────────────────────────┐
   POST /generate│  GenerationController                         │
  {objectType,   │   → GenerationService                        │
       tags[]}   │       1. TagResolutionService                │
                 │          tags[] → GenerationConstraints      │
                 │       2. dispatch by objectType (registry)   │
                 │          ConstrainedCreator.generate(c)      │
                 │       3. ConstraintValidator.validate(obj,c) │
                 │       4. retry ≤ N if unsatisfied            │
                 │       5. wrap in response envelope           │
                 └──────────────────────────────────────────────┘
                                     │
   GenerationConstraints (optional, null = today's pure-random behavior)
                                     ▼
        SystemCreator ──▶ PlanetCreator ──▶ MoonCreator ──▶ (BeltCreator: v-next)
         bias seams        bias seams        bias seams
```

**Two faculties of `GenerationConstraints`:**
- **Bias hints** — consumed at known seams to nudge weighted rolls toward the target.
- **Validators** — predicates evaluated against the finished entity graph (by `BodyType`).

---

## 5. Data Model (Phase 1)

New reference tables, following the established `ref.*` pattern (entity + repo + Flyway migration
with sequence/owner/comments/seed).

### `ref.tag`
| column | type | notes |
|--------|------|-------|
| id | bigint PK | sequence-backed |
| name | varchar(100) UNIQUE NOT NULL | e.g. `"Habitable Water World"` |
| display_name | varchar(100) | |
| description | text | |
| object_type | varchar(30) NOT NULL | `TagObjectType` enum — ships with full set (SYSTEM, STAR, PLANET, MOON, BELT, ASTEROID, SECTOR) |
| enabled | boolean DEFAULT true | soft toggle |
| created_at | timestamp DEFAULT now() | |

### `ref.tag_constraint`
The constraint rows **are the tag-authoring language.** Getting these columns right is the
highest-leverage decision in the feature.

| column | type | notes |
|--------|------|-------|
| id | bigint PK | sequence-backed |
| tag_id | bigint FK → ref.tag(id) | |
| constraint_key | varchar(50) NOT NULL | `ConstraintKey` enum — the code-known primitive |
| scope | varchar(30) NOT NULL | `ConstraintScope`: SELF, CHILD_PLANET, CHILD_MOON, CHILD_BELT, ANY_BODY |
| operator | varchar(20) | EQ, GTE, LTE, IN, REQUIRE_PRESENCE |
| value | varchar(255) | operand (type name, threshold, enum value, …) |

**Example seed — `"Habitable Water World"` (object_type=SYSTEM):**
- `REQUIRE_HABITABLE_BODY` scope=CHILD_PLANET REQUIRE_PRESENCE
- `REQUIRE_WATER_INVENTORY` scope=CHILD_PLANET GTE MODERATE
- (the habitable planet must also be a water-capable type in the HZ)

**Example seed — `"Habitable Moon"` (object_type=SYSTEM):**
- `REQUIRE_HABITABLE_BODY` scope=CHILD_MOON REQUIRE_PRESENCE

---

## 6. Constraint Primitive Vocabulary (v1 `ConstraintKey`)

Small but composable. Scope-parameterized so one primitive covers multiple bodies.

| primitive | meaning | bias seam | validator |
|-----------|---------|-----------|-----------|
| `REQUIRE_HABITABLE_BODY` | scope body must have habitability ≥ habitable | planet count / type selection / moon seeding | walk graph by BodyType, check habitability |
| `REQUIRE_BODY_TYPE` | scope body of named PlanetType/MoonType present | `selectPlanetTypeByTemp` forced/preferred | check type name present in scope |
| `REQUIRE_WATER_INVENTORY` | liquid inventory ≥ threshold, volatile=WATER | hydrology inventory bias | check hydrology on scope bodies |
| `MIN_BODY_COUNT` | ≥ N bodies of scope | `determineNumberOf{Planets,Moons}` | count by BodyType |
| `REQUIRE_ZONE_PLACEMENT` | a body in the habitable zone | planet count ensure-HZ + seeding | check orbit vs HZ |

> Adding a new primitive is a code change (enum + 1 bias hook + 1 validator). Adding a new **tag**
> that reuses existing primitives is **data only**.

---

## 7. Extensibility — designed-in now, wired later

v1 only wires System/Planet/Moon, but these are built future-proof so belts/asteroids are easy:

- **E1 — Full enums ship in v1.** `TagObjectType` & `ConstraintScope` include BELT/ASTEROID/STAR/SECTOR from day one → no later migration.
- **E2 — Registry dispatch, not a switch.** `Map<TagObjectType, ConstrainedCreator>`. Adding belts = register `BeltCreator` + implement one interface method.
- **E3 — Generic validators.** Validator engine walks the entity graph by `BodyType` (already on every body) → `REQUIRE_CHILD_BELT`/asteroid rules validate with **zero new evaluator code**.
- **E4 — Scope-agnostic primitives.** `REQUIRE_HABITABLE_BODY` etc. take a scope param → reusable across body types.

**Only genuinely deferred work for belts/asteroids:** the Phase-3-style bias seam inside `BeltCreator`. Everything else absorbs them on day one.

---

## 8. API Surface (Phase 5)

| method | path | body | purpose |
|--------|------|------|---------|
| POST | `/api/v1/generate` | `{objectType, tags[]}` | tag-aware generation, dispatched by objectType |
| POST | `/api/v1/planet` | `{tags[]}` | direct planet builder |
| POST | `/api/v1/moon` | `{tags[]}` | direct moon builder |
| GET | `/api/v1/tags` | — | list tags (filter by `?objectType=`) |
| GET | `/api/v1/tags/{name}` | — | tag detail + constraints |
| POST | `/api/v1/tags` | tag + constraints | author a tag (guarded) |
| PUT/DELETE | `/api/v1/tags/{id}` | — | edit/remove (guarded) |

**Errors:** unknown tag or objectType → `400` with available options. Unsatisfiable → never errors (best-effort, D3); reported in envelope.

**Response envelope:** `{ object, metadata: { seed, attempts, satisfiedTags[], unsatisfiedTags[] } }`.

---

## 9. Risks & Open Questions

| id | risk / question | mitigation |
|----|-----------------|------------|
| R1 | Habitable moons may be physically rare → retry budget blown | **Spike (T0)** measures convergence; lean on targeted seeding if so |
| R2 | Contradictory tags (e.g. "Frozen World" + "Water World") | satisfiability pre-check in `TagResolutionService` (T2.2) |
| R3 | `ref.tag_constraint` schema too rigid for real tags | spike validates the example tags against the schema before locking it |
| R4 | Constrained generation pathologically slow | cap retries (config), log attempts like probability-report |
| Q1 | Tag-authoring endpoints — auth/guarding model? | open; not on critical path |
| Q2 | Reproducibility — expose seed for replay? | planned in envelope; confirm during T4 |
| **Q3** | **What does the "Habitable Moon" tag mean — surface-habitable or subsurface (Europa-like) too?** | **Blocks T0.1.** Spike C2 (whole-system): surface-only ~0.32%, subsurface-inclusive ~63%. **But the hierarchical reframe (§9b) may make surface-habitable moons affordable under a fixed good host** — **T0-c will tell**, and may resolve this question without a tiered fallback. Deferred pending T0-c. |
| **O1** | Tail-sampling ("keep 1 of 10⁴ moons") — are kept tail objects individually plausible, or exploiting a generator artifact? | spot-check kept objects during T0-c / Phase 3. |
| **O2** | Science-range baseline: assert against *real* stellar/planetary statistics or against the generator's *intended* rarity-weight model? | Realism ⇒ lean toward reality with generous bands; needs your sign-off on target ranges (T0-b). Divergence = either widen band (intentional) or file a generation bug. |

---

## 9a. Spike Findings (T0 / T0-a) — 2026-06-30

Measured via `baseline/GenerationBaselineRatesTest` (5000 unbiased systems, dev ref data,
~28 ms/system). Rates are the fraction of systems that **naturally** already contain the outcome;
"attempts" = expected pure-rejection cost (≈ 100 / rate%).

| Outcome | Rate | Rejection cost | Verdict |
|---------|------|----------------|---------|
| Habitable water world | **9.9%** | ~10 | ✅ retry-only fine |
| Habitable moon — subsurface (Europa/Enceladus-like) | **62.8%** | ~2 | ✅ trivially common |
| Habitable moon — **surface** (Earth-like surface) | **0.32%** | ~313 | ⚠️ expensive; needs seeding |
| Example, **lenient** (HWW + subsurface-hab moon) | **6.96%** | ~14 | ✅ retry-only fine |
| Example, **strict** (HWW + surface-hab moon) | **0.08%** | ~1250 | ❌ infeasible by rejection |

**Conclusions:**
- **C1 — *Whole-system* rejection cost multiplies across tags; *hierarchical* rejection does not.**
  The spike measured whole-system rejection (build a full `StarSystem`, keep or discard) — that's
  why two cheap constraints compounded to 0.08%. The fix is to reject at the **cheapest sufficient
  level** (§9b): retry the smallest sub-build that can satisfy an unsatisfied constraint. Costs then
  **add per level** rather than **multiply**. ⇒ Phase 3 is fundamentally *nested constrained
  construction*, not seams-on-a-monolith. Whole-system retry is only the outer safety net.
- **C2 — "Habitable Moon" semantics is a product decision** (surface vs. subsurface). Under the
  current physics a *surface*-habitable moon is genuinely near-impossible (physically correct);
  a *subsurface*-habitable moon is everywhere. This directly changes whether the example tag is
  cheap (~14 attempts) or needs heavy seeding (and may still be rare). **Blocks T0.1.** → see Q3.
- **C3 — `steer→validate→retry` is sound** for realistic targets; the validator predicates
  (habitability class + hydrology volatile/inventory) work and are already written in the test.

## 9b. Hierarchical Constrained Construction (the Phase 3 mechanism)

The generator is already a tree of builders (System → Star → Planet → Moon). Constrained generation
does a **depth-first search over that tree, rejecting the cheapest unit that can fix a miss, with
bounded backtracking**:

```
generateConstrained(constraints):
  for starAttempt in 1..MAX_STAR:
     star = StarCreator.generate(biased by star-scoped constraints)
     if not star.satisfies(star-scoped constraints): continue      # cheap reroll
     for planetAttempt in 1..MAX_PLANET:
        planet = PlanetCreator.generate(star, biased by planet-scoped constraints)
        if not planet.satisfies(planet-scoped constraints): continue
        for moonAttempt in 1..MAX_MOON:                            # cheapest unit, do many
           moons = MoonCreator.build(planet, biased by moon-scoped constraints)
           if moons.satisfy(moon-scoped constraints):
              return assemble(star, planet, moons, …)
        # exhausted moons for this host → BACKTRACK: reroll the planet
     # exhausted planets for this star → BACKTRACK: reroll the star
  return bestEffortSoFar + unsatisfiedReport                        # D3
```

**Why this is both cheap and realistic:**
- **Cheap:** most attempts happen at the deepest/cheapest level (moons). Building 10⁴ moons for one
  fixed host ≪ building 10⁴ whole systems. Costs add across levels, not multiply.
- **Realistic:** every candidate at every level is built by the unchanged physics pipeline, so the
  kept object is a genuinely valid configuration. We bypass the *rarity*, never the *physics* —
  exactly the feature's purpose (D2 / Realism).
- **Backtracking bounds futility:** a fixed parent bounds what its children can be (a host too far
  from the star freezes every moon). When a level exhausts its budget, back up one level. Deeper
  levels are cheaper, so backtracks are rare and affordable.
- **Bias still matters:** biasing each level's rolls (Phase 3 seams) raises the per-attempt hit rate,
  shrinking the budgets. Bias + hierarchy together, not either alone.

**Implication for the tag/constraint model:** each `ConstraintScope` (SELF / CHILD_PLANET /
CHILD_MOON / …) maps to the tree level where that constraint is *checked and retried*. The scope
isn't just for validation — it tells the engine which builder loop owns the retry. This makes the
per-level builders independently callable (the `/planet`, `/moon` endpoints) fall out for free.

**Open realism question (O1):** "build 10,000 moons and keep one" samples the tail hard. We should
confirm the kept tail objects are *individually* plausible (not exploiting a generator artifact) —
the science-range baseline (below) protects the population, but tail-sampling wants a spot-check too.

## 9c. Science-range baseline — v1 results (T0-b)

`baseline/GenerationScienceRangeTest`, 1000 unbiased systems (2026-06-30). The stellar population
matches the real solar-neighbourhood census closely — the generator's `star_type.rarity_weight`
seed is deliberately reality-tuned (main-sequence weights renormalize to M 75.7 / K 12.6 / G 7.9 /
F 3.1 / A 0.62 / B 0.10 %).

| Metric | Generated | Real / target | Source |
|--------|-----------|---------------|--------|
| M dwarf (of MS) | 75.2% | ~75% | solar-neighbourhood census |
| K dwarf | 12.5% | ~12% | " |
| G dwarf | 8.1% | ~7.5% | " |
| F | 3.5% | ~3% | " |
| A | 0.59% | ~0.6% | " |
| O+B | 0% | <1% (none <10 pc) | " |
| Single-star systems | 69.3% | 56% solar-type, higher for M-dominated pop. | Raghavan 2010 |
| Multiple | 30.7% | 44% solar-type, ~26% M-dwarf | Duchêne & Kraus 2013 |
| Triple+ | 5.4% | ~11% solar-type | Raghavan 2010 |
| Gas-giant share of planets | 13.8% | minority (coarse) | — |
| Small-planet share | 86.2% | majority (coarse) | — |

### Expanded coverage (2026-06-30) — researched scientific ranges

`GenerationScienceRangeTest` now checks two classes of metric. **[S] science-anchored** = asserted
against real occurrence rates; **[M] measured** = printed now, bands pinned from the 100k run (T0-b2).
All [S] pass at N=1000.

| [S] Assertion | Range | Observed | Source |
|---------------|-------|----------|--------|
| M/K/G/F/A/O+B share of MS stars | 68–82 / 8–17 / 4–11 / 1–5.5 / 0.1–2 / 0–1.5 % | 75.5/12.8/7.1/3.3/1.3/0.09 | solar-neighbourhood census |
| Single / multiple / triple+ systems | 58–78 / 22–42 / 1–10 % | 72.9 / 27.1 / 4.7 | Raghavan 2010; "most stars are single" (CfA) |
| Gas-giant / small-planet share | 2–25 / 55–100 % | 12.7 / 87.3 | Kepler (small ≫ giant) |
| Hot-Jupiter share of planets | 0–5 % | 0.0 | Wright 2012 / Fressin 2013 (~1% of stars) |
| Surface-habitable planets | 0.5–12 % | 3.3 | η⊕: Bryson 2021, Petigura 2013 |
| Planets in habitable zone | 1–12 % | 4.9 | HZ = narrow annulus |
| WATER dominant volatile | 35–100 % | 57.1 | cosmic O/H abundance |
| Subsurface-habitable moons | 5–45 % | 22.9 | 5 confirmed + ~7 candidate ocean moons (NASA Roadmap) |
| Surface-habitable moons (rare) | 0–1.5 % | 0.012 | physically near-impossible |
| Orbitally STABLE pairs | 78–100 % | 92.0 | observed systems are Gyr-stable survivors |
| UNSTABLE+CROSSING pairs | 0–12 % | 2.3 | ~13% instability only for near-limit packed sims |

**[M] measured (printed, calibrate @100k):** binary-config split, stars/planets/moons/belts/rings/
trojans/moonlets per system, avg ESI/habScore/mass/radius, full `habitabilityClasses` &
`liquidInventories` distributions, moon subsurface-ocean %. → **T0-b2** freezes these ± tolerance.

**Sources:** [solar-neighbourhood census](https://en.wikipedia.org/wiki/Stellar_classification) ·
[Raghavan 2010](https://iopscience.iop.org/article/10.1088/0067-0049/190/1/1) ·
[most stars single (CfA)](https://www.cfa.harvard.edu/news/most-milky-way-stars-are-single) ·
[Kepler radius dist. (Petigura 2013)](https://www.pnas.org/doi/10.1073/pnas.1304196111) ·
[hot-Jupiter rate (Wright 2012)](https://arxiv.org/pdf/1205.2273) ·
[η⊕ (Bryson 2021)](https://arxiv.org/abs/2010.14812) ·
[Cassan 2012 (planets/star)](https://www.nature.com/articles/nature10684) ·
[compact-system stability](https://arxiv.org/abs/2411.19590) ·
[NASA Roadmap to Ocean Worlds](https://pmc.ncbi.nlm.nih.gov/articles/PMC6338575/)

**Tuning insights surfaced (feed Phase 3 + generation backlog):**
- **T1 — Multiplicity is mass-independent.** Generator hardcodes 70/25/5 (single/binary/trinary) in
  `SystemCreator` regardless of primary mass. Real multiplicity *falls with mass* (O ~100% → M ~26%).
  For an M-dominated population the single fraction should trend higher than 70%. Not wrong enough to
  fail, but a realism improvement — and directly relevant to which stars are "best" for a tag.
- **T2 — Planet-type bands are coarse placeholders.** Realized planet-type mix is emergent (temp+zone
  filter then weight), not proportional to `rarity_weight`. Calibrate real bands from the 100k run
  (T0-b2), then we can read off which planet types dominate each HZ/zone — direct input to Phase 3
  "which planet is best for a given tag."
- **T3 — Hot Jupiters ≈ 0.** 0 of 4829 planets were Hot Jupiters (real rate ~1% of Sun-like stars).
  Expected: the generator forms planets by in-situ temperature/zone, so a Jupiter-mass body in the
  hot inner zone essentially never forms — it lacks **giant-planet migration**. A realism gap worth a
  backlog item (and relevant to any future "Hot Jupiter" tag, which would need explicit migration
  seeding). Test asserts [0,5]% so it passes, but the floor-hugging 0 is the signal.
- The 100k run is also the dataset for **"which star / planet / moon is best for tag X"** (per-star-type
  planet formation tables and habitability cross-tabs are already in the JSON: `stars.perType`,
  `planets.habitabilityClasses`, moon cross-tabs).

**How to run the 100k baseline:**
```
./mvnw -Dtest=GenerationScienceRangeTest -Dscience.sampleSize=100000 test
# or, assert against a report produced elsewhere:
./mvnw -Dtest=GenerationScienceRangeTest \
       -Dscience.reportFile=target/probability_reports/system_report_100000_systems.json test
```

### T0-a — Test-suite audit result (baseline protection gap)

- **Nothing asserts a distribution today.** `ClimateHabitabilityBaselineTest` only checks
  field-completeness (non-null) over 10 systems. `PlanetTests.planetProbabilityTest`,
  `MoonTests.getMoonData`, `BeltTests.*` **print** percentages but never assert.
- **Unprotected outputs:** star-count distribution, planet-type frequency, habitability-class
  distribution, ring %, moon geological-activity %, belt occurrence %, asteroid-type %.
- **Bootstrap pattern:** `@SpringBootTest @ActiveProfiles("test") @Tag("integration")`, autowire
  `SystemCreator`/`CreationService`, hits real Postgres (`10.0.0.67:5434`); CI skips via
  `-DexcludeTags=integration`.
- **Existing asset:** `worldBuilder/SystemFinder` is a working pure-rejection harness
  (`.planetType(...).maxAttempts(N).find()`) — a proto of the retry loop; reuse its predicate style.
- **Delivered guard:** `baseline/GenerationBaselineRatesTest` now freezes the six robust rates
  above as ±tolerance bands (assertions fire at sampleSize ≥ 1000). **This is the first real
  baseline-regression guard.** Recommend growing it (star-count, planet-type, habitability-class
  distributions) as a fast-follow so Phase 3 biasing can't silently drift the base physics.
- ⚠️ **Build-hygiene note:** `target/classes/db/migration/` accumulates *stale* pre-dbReBuild
  migrations (V1–V121) that collide with the consolidated `V1__...clean.sql` → Flyway
  "more than one migration with version 1". `mvn clean` before test runs avoids it.

## 10. Task Board

**Status:** `Backlog` · `Ready` · `In Progress` · `In Review` · `Done`
**Priority:** `P0` (do first) · `P1` · `P2`

### 🔥 Spike (highest priority)

| id | task | pri | status | depends on | notes |
|----|------|-----|--------|-----------|-------|
| **T0** | **De-risk spike: prove `steer→validate→retry` converges on the example** | **P0** | ✅ Done | — | **Done 2026-06-30.** Measured natural base rates via `GenerationBaselineRatesTest`. Findings in §9a. Verdict: retry-only fine for water world + subsurface moon; **rejection cost multiplies across tags** ⇒ satisfy each tag by construction (C1). Surfaced the "Habitable Moon" semantics decision (C2). |
| **T0-a** | **Audit current test suite & baseline coverage** | **P0** | ✅ Done | — | **Done 2026-06-30.** Result in §9a: nothing asserts a distribution today; `SystemFinder` is a reusable rejection harness; delivered `GenerationBaselineRatesTest` as the first baseline-regression guard. Follow-up = T0-b. |
| **T0-c** | **Spike: conditional per-level hit rates** | P1 | Backlog | T0 | The 0.32%/0.08% figures are *whole-system*. Measure the numbers that actually size the §9b retry budgets: given a fixed good HZ host planet, what fraction of `MoonCreator` builds yield a (surface / subsurface) habitable moon? And given a habitable-capable star, what fraction of planet builds land a good moon host? Confirms MAX_MOON / MAX_PLANET budgets are affordable and whether surface-habitable moons become feasible under a fixed good host (with backtracking). |
| **T0-b** | **Science-range baseline guard (JSON-report based)** | P1 | ✅ Done | T0-a | **Done 2026-06-30.** `baseline/GenerationScienceRangeTest` — runs the report, parses `system_report_{N}_systems.json`. **20 [S] science-anchored assertions** (researched occurrence rates, §9c table) + **[M] measured** metrics printed for 100k calibration. Two modes: inline (`-Dscience.sampleSize`, strict ≥500) and existing-file (`-Dscience.reportFile`). Green at 1000. **Next: 100k run to freeze [M] bands (owner: Chase).** |
| **T0-b2** | **Calibrate [M] bands from the 100k run** | P2 | ✅ Done | T0-b | **Done 2026-06-30.** 100k report run through asserts (all [S] green). Froze **27 [M] measured baselines** ± tolerance (binary-config split, 7 census-per-system ratios, 4 planet averages, 4 habitability-class shares, 3 liquid-inventory shares, moon subsurface-ocean %). [M] asserts gate at N≥50k; fast 1000-run asserts [S] only. Both green. Values in test inline comments. |

### Phase 0 — Design lock
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T0.1 | Finalize `ConstraintKey` vocabulary + seed tags from spike learnings | P1 | Backlog | T0 |
| T0.2 | Finalize response envelope shape (seed, attempts, satisfied/unsatisfied) | P1 | Backlog | T0 |

### Phase 1 — Tag persistence
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T1.1 | Flyway `V2__add_tag_tables.sql`: `ref.tag` + `ref.tag_constraint` (seq/owner/comments/CHECK) + seed example tags | P1 | Backlog | T0.1 |
| T1.2 | JPA entities `Tag` + `TagConstraint` (@OneToMany) + enums (`TagObjectType`, `ConstraintKey`, `ConstraintScope`, `ConstraintOperator`) — **full enum sets (E1)** | P1 | Backlog | T0.1 |
| T1.3 | Repositories: `TagRepository` (findByName, findByObjectType, findByEnabledTrue), `TagConstraintRepository` | P1 | Backlog | T1.2 |
| T1.4 | Tests: load + round-trip tags from DB | P2 | Backlog | T1.3 |

### Phase 2 — Constraint model & resolution
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T2.1 | `GenerationConstraints` model + builder (scoped requirement tree) | P1 | Backlog | T1.2 |
| T2.2 | `TagResolutionService`: tags → constraints; unknown/mismatch error; **satisfiability pre-check (R2)** | P1 | Backlog | T2.1, T1.3 |
| T2.3 | `ConstraintValidator` engine — walks entity graph by `BodyType` (**generic, E3**) | P1 | Backlog | T2.1 |
| T2.4 | Unit tests for resolution + validation | P2 | Backlog | T2.2, T2.3 |

### Phase 3 — Creator integration (bias seams) — *riskiest*
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T3.1 | Thread optional `GenerationConstraints` through `SystemCreator` | P1 | Backlog | T2.1 |
| T3.2 | `PlanetCreator` bias: `selectPlanetTypeByTemp`, `determineNumberOfPlanets`, hydrology inventory | P1 | Backlog | T3.1 |
| T3.3 | `MoonCreator` bias: `determineNumberOfMoons` + habitable-moon seeding | P1 | Backlog | T3.1 |
| T3.4 | Targeted seeding for guaranteeable tags (HZ water world, build around it) | P1 | Backlog | T3.2 |
| T3.5 | Regression: null-constraints path identical to today | P1 | Backlog | T3.1 |

### Phase 4 — Orchestration
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T4.1 | `GenerationService`: registry dispatch (**E2**) → generate → validate → retry ≤ N → metadata; seed handling | P1 | Backlog | T2.3, T3.x |
| T4.2 | Config props (max attempts) + best-effort reporting (D3) | P2 | Backlog | T4.1 |

### Phase 5 — API layer
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T5.1 | `GenerationRequest` + response envelope DTOs | P1 | Backlog | T0.2 |
| T5.2 | `POST /api/v1/generate` + objectType dispatch | P1 | Backlog | T4.1, T5.1 |
| T5.3 | Per-type endpoints `/planet`, `/moon` | P2 | Backlog | T5.2 |
| T5.4 | Error handling (400 unknown tag/type) + OpenAPI annotations | P2 | Backlog | T5.2 |
| T5.5 | Tag-management endpoints (GET list/detail; POST/PUT/DELETE guarded) | P2 | Backlog | T1.3 |

### Phase 6 — Tests & docs
| id | task | pri | status | depends on |
|----|------|-----|--------|-----------|
| T6.1 | Integration test: example request → HZ water world + habitable moon; tag CRUD; unknown-tag 400 | P1 | Backlog | T5.2 |
| T6.2 | Cucumber feature for tag-based generation (matches existing style) | P2 | Backlog | T5.2 |
| T6.3 | OpenAPI YAML + README; document authoring a tag via DB/POST | P2 | Backlog | T5.5 |
| T6.4 | Perf guard: cap retries, log attempt counts | P2 | Backlog | T4.1 |

---

## 11. Reference — Key Code Seams (from exploration)

| seam | file | role |
|------|------|------|
| System orchestrator | `creator/SystemCreator.java` `generateSystem()` | top of the constraint-threading chain |
| Planet type selection (highest ROI) | `creator/PlanetCreator.java` `selectPlanetTypeByTemp()` | force/prefer types by tag |
| Planet count | `creator/PlanetCreator.java` `determineNumberOfPlanets()` | ensure HZ planet |
| Water inventory | `creator/HydrologyCreator.java` `createPlanetHydrology()` | water-world bias |
| Moon count | `creator/MoonCreator.java` `determineNumberOfMoons()` | habitable-moon seeding |
| Existing empty DTOs | `request/StarSystemRequest.java`, `request/PlanetRequest.java` | ready seams |
| Body type marker | `enums/BodyType.java` | drives generic validators (E3) |

---

## 12. Changelog

| date | change |
|------|--------|
| 2026-06-30 | Initial design doc + board created. Decisions D1–D4 locked. Spike (T0) prioritized. |
| 2026-06-30 | T0 + T0-a done. Base rates measured (§9a); `GenerationBaselineRatesTest` delivered as first baseline guard. Key finding C1: rejection cost multiplies across tags ⇒ satisfy each tag by construction. Opened Q3 ("Habitable Moon" semantics), which blocks T0.1. Added T0-b (grow the guard). |
| 2026-06-30 | Strategy reframed to **hierarchical constrained construction** (D2, §9b) after user insight — cost adds per level, not multiplies. Added T0-c (conditional per-level rates). |
| 2026-06-30 | **T0-b done (v1):** `GenerationScienceRangeTest` green at 1000; stellar population matches real census (§9c). Surfaced tuning targets T1 (mass-independent multiplicity) & T2 (calibrate planet bands). 100k run pending (Chase) → T0-b2 tightens bands + adds metrics. |
| 2026-06-30 | **T0-b expanded:** web-researched real occurrence rates (Kepler, Raghavan, η⊕, ocean-worlds, stability). Now 20 [S] science-anchored assertions across stars/planets/moons/stability + [M] measured metrics printed for calibration. All green @1000 (§9c table). |
| 2026-06-30 | **T0-b2 done:** ran the 100k report through asserts; froze 27 [M] measured baselines ± tolerance (gate N≥50k). Fast 1000-run asserts [S] and passes clean; 100k asserts [S]+[M]. Baseline floor now broadly protected before Phase 3. |
