package com.brickroad.starcreator_webservice.entity.ref;

import com.brickroad.starcreator_webservice.enums.TagObjectType;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A user-authorable generation tag (design E1, §5). A tag is composed of a fixed, code-known
 * vocabulary of {@link TagConstraint} primitives (design D1) — so authoring a new tag is
 * data-only. {@link #objectType} declares which body type the tag binds to; the constraints
 * are the AND of the requirements that body (and its children) must satisfy.
 */
@Setter
@Getter
@Entity
@Table(name = "tag", schema = "ref")
public class Tag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 100)
    private String name;

    @Column(name = "display_name", length = 100)
    private String displayName;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "object_type", nullable = false, length = 30)
    private TagObjectType objectType;

    @Column(nullable = false)
    private Boolean enabled = true;

    @OneToMany(mappedBy = "tag", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JsonManagedReference
    private List<TagConstraint> constraints = new ArrayList<>();

    @Column(name = "created_at", updatable = false, insertable = false)
    private LocalDateTime createdAt;

    public Tag() {
    }

    /**
     * Add a constraint and wire up the back-reference so the {@code @OneToMany} cascade persists it.
     */
    public void addConstraint(TagConstraint constraint) {
        constraint.setTag(this);
        constraints.add(constraint);
    }
}
