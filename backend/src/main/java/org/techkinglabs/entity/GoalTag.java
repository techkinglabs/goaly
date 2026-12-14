package org.techkinglabs.entity;

import jakarta.persistence.*;
import lombok.*;

import java.io.Serializable;

/**
 * Join row between a goal and a tag. Plain ids, no JPA associations,
 * consistent with the rest of the codebase; the composite primary key
 * makes a duplicate assignment impossible.
 */
@Entity
@Table(name = "goal_tags")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GoalTag {

    @EmbeddedId
    private GoalTagId id;

    public GoalTag(Long goalId, Long tagId) {
        this.id = new GoalTagId(goalId, tagId);
    }

    @Embeddable
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class GoalTagId implements Serializable {
        @Column(name = "goal_id", nullable = false)
        private Long goalId;

        @Column(name = "tag_id", nullable = false)
        private Long tagId;
    }
}
