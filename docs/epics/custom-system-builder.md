# E3 — Custom System Builder

> **Status:** Not started · **Priority:** P2 · **Depends on:** E1 (Tag-Based Generation substrate)
> **Owner:** Chase · Part of [Epics](README.md)

## Problem / Goal

A **real system builder, not a generator.** Start from blank open space and construct a system by hand:
place a star of your choosing and tweak its data points; add a water world and a gas giant at specified
AU; add moons; and so on. The user sets the inputs they care about and physics fills in and validates
the rest.

## Relationship

There are **three modes on one creator substrate**, differing only in how much the caller specifies:

| Mode | Caller specifies | Physics does |
|------|------------------|--------------|
| Random (today) | nothing | everything |
| **E1 Tag-based** | *soft* constraints ("a water world somewhere") | bias → derive → validate |
| **E3 Manual (this epic)** | *hard* values ("Ocean World, 1.2 AU, this mass") | derive the rest, validate consistency |

The manual builder is the **same sub-builders and the same validators** as E1, just with **hard overrides
instead of soft biases**. E1 therefore lays ~70% of the foundation:
- per-object-type sub-builders callable directly (E1 API),
- the constraint/override parameter object threaded through the creators,
- validators (reused to flag physical inconsistencies in a user-assembled system),
- persistence + the "specify some, derive the rest" pattern (`PlanetCreator.createPlanetAtLocation`
  already seeds manual placement).

**Realism still governs:** drop an Ocean World at 0.1 AU around an O-star and physics must compute that
it boils and the validator must flag it — never fabricate a happy ocean.

## Scope (first cut)

- **In:** create empty system; add star (typed/tweaked); add planet at a given AU with chosen type/mass;
  add moons; derive all downstream physical fields; validate + surface inconsistencies; persist.
- **Out (later):** rich editing/undo, drag-to-reposition, multi-star manual layout, sharing.

## Key design decisions

- **D-E3.1 (decide during E1):** the creators take **one parameter object** that can carry both *forced
  values* (hard, for this epic) and *biases* (soft, for tags). Building E1 this way means E3 is an
  additive layer, not a rewrite.
- Imperative/mutable in-progress system state (session-held or persisted draft) vs one-shot generate.
- **Re-derivation on edit:** change the star → recompute planets' temps/habitability
  (`DerivedFieldCalculator` + climate-seed regeneration already exist to build on).

## Open questions

- Persistence of in-progress builds (draft entity? session?).
- Edit semantics — full re-derive on every change vs. explicit "recompute" action.
- Surfacing physical inconsistencies: **warn** (allow unrealistic) vs **block**? (Realism argues at
  least a prominent warning + a computed "this can't exist" flag.)

## Phases / tasks (rough)

1. Empty-system + add-star/add-planet/add-moon endpoints over the E1 sub-builders (hard-override path).
2. Derive-and-validate pass on assembled system; expose inconsistency report.
3. Draft persistence + edit/re-derive.
4. (later) editing UX affordances.

## Changelog

| date | change |
|------|--------|
| 2026-07-01 | Epic created from design discussion. Depends on E1 substrate. |
