package com.brickroad.starcreator_webservice.enums;

/**
 * The kind of object a generation {@code Tag} binds to.
 *
 * <p>Ships with the <em>full</em> set (design X1 — full enums ship in v1) so that belts,
 * asteroids, stars, and sectors slot in with no later migration, even though v1 only wires
 * System / Planet / Moon generation.
 *
 * <p>Also encodes the <b>generation tree</b> (design D6):
 * <pre>
 *   SECTOR → SYSTEM → {STAR, PLANET, BELT};  PLANET → MOON;  BELT → ASTEROID
 * </pre>
 * A tag is admissible in a request iff its type {@link #isAdmissibleUnder(TagObjectType) is the
 * request's root type or a descendant of it}; a tag below the root is "lifted" to
 * <i>"∃ a descendant body of that type satisfying the tag"</i>.
 */
public enum TagObjectType {
    SECTOR(null),
    SYSTEM(SECTOR),
    STAR(SYSTEM),
    PLANET(SYSTEM),
    BELT(SYSTEM),
    MOON(PLANET),
    ASTEROID(BELT);

    private final TagObjectType parent;

    TagObjectType(TagObjectType parent) {
        this.parent = parent;
    }

    /** The body type this one is generated under, or {@code null} for the top of the tree. */
    public TagObjectType parent() {
        return parent;
    }

    /** True if {@code ancestor} is strictly above this type in the generation tree. */
    public boolean isDescendantOf(TagObjectType ancestor) {
        for (TagObjectType t = parent; t != null; t = t.parent) {
            if (t == ancestor) {
                return true;
            }
        }
        return false;
    }

    /**
     * D6 admissibility: a tag of this type may appear in a request whose root is {@code root}
     * iff this type <em>is</em> the root or sits below it in the generation tree.
     */
    public boolean isAdmissibleUnder(TagObjectType root) {
        return this == root || isDescendantOf(root);
    }

    /**
     * Number of tree levels between {@code root} and this type (0 = same type). Only meaningful
     * when {@link #isAdmissibleUnder(TagObjectType)}; returns -1 otherwise.
     */
    public int depthBelow(TagObjectType root) {
        int depth = 0;
        for (TagObjectType t = this; t != null; t = t.parent, depth++) {
            if (t == root) {
                return depth;
            }
        }
        return -1;
    }
}
