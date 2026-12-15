package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;

/**
 * "Entries of the source goal also count toward the target goal."
 * One aggregate target per source goal (unique source), and mappings
 * never chain: a target goal cannot be a source and vice versa.
 * The conversion coefficient lives in {@link ActivityCoefficient}
 * history rows, not here.
 */
@Entity
@Table(name = "activity_mappings", uniqueConstraints = @UniqueConstraint(
        name = "uk_activity_mappings_source_goal",
        columnNames = {"source_goal_id"}
))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ActivityMapping {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_goal_id", nullable = false)
    @NotNull(message = "Source goal ID is required")
    private Long sourceGoalId;

    @Column(name = "target_goal_id", nullable = false)
    @NotNull(message = "Target goal ID is required")
    private Long targetGoalId;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    /** Free-text note, e.g. how the coefficient was derived. */
    @Column(name = "description", length = 1000)
    private String description;
}
