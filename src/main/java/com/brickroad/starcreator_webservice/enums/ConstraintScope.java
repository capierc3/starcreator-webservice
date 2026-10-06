package com.brickroad.starcreator_webservice.enums;

/**
 * Which body a constraint is checked (and, in Phase 3, retried) against, relative to the
 * tag's bound body (design §5, §9b).
 *
 * <p>{@link #SELF} means the bound body itself; the {@code CHILD_*} values name a body type
 * <em>below</em> the bound body in the generation tree (System → Star/Planet/Belt → Moon/Asteroid).
 * "Child" is read as <em>descendant</em>: {@code CHILD_MOON} on a SYSTEM-bound tag is legal and
 * reaches two levels down. The scope also tells the hierarchical construction engine
 * <em>which builder loop owns the retry</em> for that constraint (§9b), which is why per-level
 * builders (the {@code /planet}, {@code /moon} endpoints) fall out for free.
 *
 * <p>Ships with the full set (X1). {@link #CHILD_STAR} and {@link #CHILD_ASTEROID} extend the
 * §5 list so system-level star-count tags (Binary System, Single Star) and future asteroid
 * rules are expressible as data with no later migration. {@link #ANY_BODY} matches at any
 * depth.
 */
public enum ConstraintScope {
    SELF(null),
    CHILD_STAR(TagObjectType.STAR),
    CHILD_PLANET(TagObjectType.PLANET),
    CHILD_MOON(TagObjectType.MOON),
    CHILD_BELT(TagObjectType.BELT),
    CHILD_ASTEROID(TagObjectType.ASTEROID),
    ANY_BODY(null);

    private final TagObjectType childType;

    ConstraintScope(TagObjectType childType) {
        this.childType = childType;
    }

    /** The fixed body type a {@code CHILD_*} scope names; {@code null} for SELF / ANY_BODY. */
    public TagObjectType childType() {
        return childType;
    }

    /**
     * The body type this scope is evaluated against when the owning tag is bound to
     * {@code boundType}: SELF → the bound type, CHILD_X → X, ANY_BODY → {@code null}
     * (meaning "any body at any depth under the bound one").
     */
    public TagObjectType resolveTarget(TagObjectType boundType) {
        return this == SELF ? boundType : childType;
    }

    /**
     * True if this scope makes sense on a tag bound to {@code boundType}: SELF and ANY_BODY
     * always do; a CHILD_X scope requires X to sit below the bound type in the tree.
     */
    public boolean isValidFor(TagObjectType boundType) {
        return childType == null || childType.isDescendantOf(boundType);
    }
}
