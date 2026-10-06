package com.brickroad.starcreator_webservice.enums;

/**
 * The kind of object a generation {@code Tag} binds to.
 *
 * <p>Ships with the <em>full</em> set (design X1 — full enums ship in v1) so that belts,
 * asteroids, stars, and sectors slot in with no later migration, even though v1 only wires
 * System / Planet / Moon generation.
 */
public enum TagObjectType {
    SYSTEM,
    STAR,
    PLANET,
    MOON,
    BELT,
    ASTEROID,
    SECTOR
}
