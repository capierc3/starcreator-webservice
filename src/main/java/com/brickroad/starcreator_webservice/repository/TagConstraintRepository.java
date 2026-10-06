package com.brickroad.starcreator_webservice.repository;

import com.brickroad.starcreator_webservice.entity.ref.TagConstraint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TagConstraintRepository extends JpaRepository<TagConstraint, Long> {

    /** All constraint rows belonging to a given tag. */
    List<TagConstraint> findByTagId(Long tagId);
}
