package com.brickroad.starcreator_webservice.repository;

import com.brickroad.starcreator_webservice.entity.ref.Tag;
import com.brickroad.starcreator_webservice.enums.TagObjectType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TagRepository extends JpaRepository<Tag, Long> {

    /** Look up a single tag by its unique request name (e.g. {@code "Habitable World"}). */
    Optional<Tag> findByName(String name);

    /** All tags that bind to a given body type — backs the {@code GET /tags?objectType=} filter. */
    List<Tag> findByObjectType(TagObjectType objectType);

    /** Only the enabled tags — what generation and public listings should consider. */
    List<Tag> findByEnabledTrue();
}
