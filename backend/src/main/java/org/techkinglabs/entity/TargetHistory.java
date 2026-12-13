package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.techkinglabs.model.Period;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Entity
@Table(name = "target_history", uniqueConstraints = @UniqueConstraint(
        name = "uk_target_history_goal_date",
        columnNames = {"goal_id", "valid_from"}
))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TargetHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "goal_id", nullable = false)
    private Long goalId;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "period", nullable = false)
    private Period period = Period.WEEK;

    @Column(name = "target_value", nullable = false)
    @NotNull(message = "Target value is required")
    private BigDecimal targetValue;

    /** True when this record covers {@code date} (validFrom <= date <= validTo). */
    public boolean covers(LocalDate date) {
        return date != null
                && !validFrom.isAfter(date)
                && (validTo == null || !validTo.isBefore(date));
    }

    /**
     * The canonical "which target is effective on this date" rule: among
     * the records covering {@code date}, the one with the latest
     * {@code validFrom} wins; empty when no record covers the date
     * (before the first target, during a pause gap, or after the last
     * target ended). All callers that need the effective target, its
     * period, or merely whether one exists go through here so the rule
     * cannot drift between copies.
     */
    public static Optional<TargetHistory> effectiveOn(List<TargetHistory> histories, LocalDate date) {
        if (histories == null || date == null) {
            return Optional.empty();
        }
        return histories.stream()
                .filter(Objects::nonNull)
                .filter(h -> h.covers(date))
                .max(Comparator.comparing(TargetHistory::getValidFrom));
    }
}
