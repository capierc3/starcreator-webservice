package com.brickroad.starcreator_webservice.generation;

import com.brickroad.starcreator_webservice.enums.TagObjectType;

/**
 * A handle to the body that satisfied a requirement — what the response envelope reports as
 * {@code boundBodyId} (design §8). {@code id} is {@code null} until the graph is persisted,
 * so {@code name} is carried too.
 */
public record BodyRef(TagObjectType type, Long id, String name) {
}
