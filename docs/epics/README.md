# Epics — Index

This folder holds **epic-level design docs**. One epic per file; this README is the index.
A story/feature-level layer may be added later if it earns its keep — TBD.

**Conventions**
- **Status:** `Not started` · `In progress` · `For review` · `Done`. Do **not** self-mark `Done` —
  status moves to `Done` only on the owner's sign-off (see [[ask-before-declaring-done]]).
- Each epic file follows the template at the bottom of this README.
- Guiding value across all epics: **scientific realism** — bias/select/derive, never fabricate.

## Epics

| ID | Epic | Status | Priority | Depends on | File |
|----|------|--------|----------|-----------|------|
| **E1** | Tag-Based Generation | In progress (T0 groundwork complete, pending sign-off) | P1 | — | [tag-based-generation.md](tag-based-generation.md) |
| **E2** | Pre-Seeded System Pool & Cache | Not started | P2 | E1 (validators + tag generation) | [system-pool-cache.md](system-pool-cache.md) |
| **E3** | Custom System Builder | Not started | P2 | E1 (sub-builders, override plumbing, validators) | [custom-system-builder.md](custom-system-builder.md) |
| **E4** | Moon-Formation Realism (large moons) | Not started | P3 | independent (generator physics) | [moon-formation-realism.md](moon-formation-realism.md) |

## How they relate

**E1 (Tag-Based Generation) is the keystone.** It builds the reusable substrate — per-object-type
sub-builders, a constraint/override parameter object, validators, and persistence — that the other
epics lean on:

```
        ┌─ E3 Custom System Builder ── hard overrides on the same sub-builders + validators
E1 Tag ─┤
 engine ├─ E2 System Pool & Cache ──── validators label pooled systems; tag-gen backfills rare combos
        └─ E4 Moon-Formation Realism ─ orthogonal generator physics; makes new tags satisfiable,
                                        no change to the tag framework
```

**Suggested sequence:** E1 → E2 → E3, with **E4 dropped in whenever realism priority wins**
(independent of the others). Rationale: E1 delivers the user story and is the substrate three
other efforts build on, so its constraint object + validators are kept clean and reusable.

## Epic file template

```
# <Epic Name>
> Status · Priority · Depends on · Owner
## Problem / Goal        — the user story / what & why
## Relationship          — how it fits the other epics (esp. E1 substrate)
## Scope                 — in / out for a first cut
## Key design decisions  — the choices that shape the build
## Open questions        — unresolved, needs a decision
## Phases / tasks        — rough breakdown (detailed when picked up)
## Changelog
```
