package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.*;
import org.techkinglabs.model.GoalPriority;

import java.time.LocalDate;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "goals")
@NoArgsConstructor
@AllArgsConstructor
public class Goal {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    @NotBlank(message = "Name is required")
    private String name;

    @Column(nullable = false)
    @NotBlank(message = "Unit is required")
    private String unit;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "description")
    private String description;

    // Verbal priority; MEDIUM is the default for new goals and for
    // rows that predate V9 (the migration fills them the same way).
    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false)
    private GoalPriority priority = GoalPriority.MEDIUM;

    /**
     * Derived active state: the manual flag AND a target covering
     * {@code date}. A goal whose last target ended or that is in a
     * pause gap is therefore inactive even with the manual flag on.
     * This is the single definition used by both the API response and
     * the active filter.
     */
    public boolean isEffectivelyActive(List<TargetHistory> targetHistory, LocalDate date) {
        return active && TargetHistory.effectiveOn(targetHistory, date).isPresent();
    }
}