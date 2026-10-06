package com.brickroad.starcreator_webservice.enums;

/**
 * Which body a constraint is checked (and, in Phase 3, retried) against, relative to the
 * tag's bound body (design §5, §9b).
 *
 * <p>{@link #SELF} means the bound body itself; the {@code CHILD_*} values descend one level
 * of the generation tree (System → Star/Planet/Belt → Moon). The scope also tells the
 * hierarchical construction engine <em>which builder loop owns the retry</em> for that
 * constraint (§9b), which is why per-level builders (the {@code /planet}, {@code /moon}
 * endpoints) fall out for free.
 *
 * <p>Ships with the full set (X1). {@link #CHILD_STAR} and {@link #CHILD_ASTEROID} extend the
 * §5 list so system-level star-count tags (Binary System, Single Star) and future asteroid
 * rules are expressible as data with no later migration. {@link #ANY_BODY} matches at any
 * depth.
 */
public enum ConstraintScope {
    SELF,
    CHILD_STAR,
    CHILD_PLANET,
    CHILD_MOON,
    CHILD_BELT,
    CHILD_ASTEROID,
    ANY_BODY
}
