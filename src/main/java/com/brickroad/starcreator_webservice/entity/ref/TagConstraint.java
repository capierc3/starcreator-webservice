package com.brickroad.starcreator_webservice.entity.ref;

import com.brickroad.starcreator_webservice.enums.ConstraintKey;
import com.brickroad.starcreator_webservice.enums.ConstraintOperator;
import com.brickroad.starcreator_webservice.enums.ConstraintScope;
import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.Arrays;
import java.util.List;

/**
 * One constraint primitive belonging to a {@link Tag} — the tag-authoring language (design §5).
 * Each row pairs a code-known {@link ConstraintKey} with a {@link ConstraintScope},
 * {@link ConstraintOperator}, and a scalar {@link #value} operand the key knows how to interpret
 * (a comma-separated set for {@code IN}, a threshold/count for {@code EQ}/{@code GTE}/{@code LTE},
 * or {@code null} for {@code REQUIRE_PRESENCE}).
 */
@Setter
@Getter
@Entity
@Table(name = "tag_constraint", schema = "ref")
public class TagConstraint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tag_id", nullable = false)
    @JsonBackReference
    private Tag tag;

    @Enumerated(EnumType.STRING)
    @Column(name = "constraint_key", nullable = false, length = 50)
    private ConstraintKey constraintKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ConstraintScope scope;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConstraintOperator operator;

    @Column(length = 255)
    private String value;

    public TagConstraint() {
    }

    public TagConstraint(ConstraintKey constraintKey, ConstraintScope scope,
                         ConstraintOperator operator, String value) {
        this.constraintKey = constraintKey;
        this.scope = scope;
        this.operator = operator;
        this.value = value;
    }

    /**
     * Split the scalar {@link #value} into its set members (for {@code IN} operands).
     * Returns an empty list when there is no value.
     */
    public List<String> valuesAsList() {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
