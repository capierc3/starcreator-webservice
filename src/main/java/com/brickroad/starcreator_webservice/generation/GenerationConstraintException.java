package com.brickroad.starcreator_webservice.generation;

/**
 * A request's tags could not be turned into a valid {@link GenerationConstraints} tree.
 * Every reason here is a <em>client</em> error (design §8 → HTTP 400); physics-level
 * unsatisfiability is never an exception (design D3 — best-effort + report).
 */
public class GenerationConstraintException extends IllegalArgumentException {

    public enum Reason {
        /** The request's {@code objectType} is not a generatable type. */
        UNKNOWN_OBJECT_TYPE,
        /** A tag name is not in {@code ref.tag}, or the tag is disabled. */
        UNKNOWN_TAG,
        /** {@code tags} is not a list of strings / single-level string arrays. */
        MALFORMED_REQUEST,
        /** D6: the tag's object type is neither the request root nor below it. */
        INADMISSIBLE_TAG,
        /** D7: tags in one stack bind to different object types. */
        HETEROGENEOUS_STACK,
        /** A nested array with no tags in it. */
        EMPTY_STACK,
        /** A constraint row is malformed (operator not allowed for key, bad operand, bad scope). */
        INVALID_CONSTRAINT,
        /** R2: a requirement's constraints can never all hold at once (syntactic check only). */
        CONTRADICTORY_TAGS
    }

    private final Reason reason;

    public GenerationConstraintException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
