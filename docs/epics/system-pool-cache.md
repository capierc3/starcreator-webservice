# E2 — Pre-Seeded System Pool & Cache

> **Status:** Not started · **Priority:** P2 · **Depends on:** E1 (validators + tag generation)
> **Owner:** Chase · Part of [Epics](README.md)

## Problem / Goal

Serve requests from a **pre-generated pool of systems** instead of always creating on-call:
- "Give me a random system" → pull one from the DB (no on-call generation).
- "I want a system with an Earth-like habitable planet that has a ring" → **search the pool first**; if a
  match exists, return it; else fall back to E1 tag generation.
- A **backfill job** keeps the pool full (timed job and/or a threshold/low-water mark).

This moves the expensive part (rejection/retry for rare combos) **off the request path** and into
offline backfill.

## Relationship

Layers **on top of** the E1 tag engine and reuses it twice:
- **Labeling reuses E1 validators.** Run the tag validators at *save time* and store a
  `system ↔ satisfied-tags` join → the pool becomes searchable by the exact same primitives. Validators
  do double duty (on-call check + pool labeling).
- **Backfill reuses E1 tag generation.** Random fill won't cover rare combos (the C1 rejection problem
  again) — the **hierarchical tag generator** targetedly seeds those offline. Creators are service beans,
  so a background worker calls them directly (no HTTP).

Request path becomes **cache-aside:** search pool → hit? return : tag-generate (and optionally enqueue
for backfill).

## Scope (first cut)

- **In:** persisted pool; tag-labeling at save; search-by-tags; cache-aside request path; backfill worker.
- **Out (later):** advanced ranking of "best" match, per-user reservations, distributed backfill.

## Key design decisions

- **Consumption semantics:** does pulling a system **consume** it (mark owned, backfill) or is it
  **reusable/copied**? Likely hand out a copy + backfill.
- **Staleness / versioning:** while generation physics is being actively tuned, pooled systems drift
  from current output. Stamp each pooled system with a **generator version**; define a flush/regenerate
  policy on version bump. (E1's baseline guard detects exactly this drift.)
- **Backfill trigger:** timed job vs low-water threshold vs both; per-tag coverage targets.
- **Fallback:** always keep on-call tag generation for combos the pool lacks.

## Open questions

- How to index capability for search — denormalized tag flags / join table vs SQL predicates over entities.
- Pool sizing & coverage targets per tag/objectType.
- Do user-built systems (E3) and generated systems share the same searchable pool? (Probably yes.)

## Phases / tasks (rough)

1. Tag-labeling at save (`system ↔ satisfied-tags`) using E1 validators.
2. Search-by-tags query + cache-aside request path (search → else generate).
3. Backfill worker (timer/threshold) invoking creators/tag-gen; generator-version stamping.
4. Consumption/reservation semantics; staleness flush policy.

## Changelog

| date | change |
|------|--------|
| 2026-07-01 | Epic created from design discussion. Layers on E1; reuses validators + tag generation. |
