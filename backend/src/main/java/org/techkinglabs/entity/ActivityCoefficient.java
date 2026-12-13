package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row of a mapping's coefficient history. The coefficient effective
 * on an entry date is the latest row with {@code validFrom} on or before
 * that date (or the earliest row for entries older than the history).
 * Changing a coefficient adds a row and recalculates generated entries;
 * it does not freeze a snapshot on each entry.
 */
@Entity
@Table(name = "activity_coefficients", uniqueConstraints = @UniqueConstraint(
        name = "uk_activity_coefficients_mapping_date",
        columnNames = {"mapping_id", "valid_from"}
))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ActivityCoefficient {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "mapping_id", nullable = false)
    private Long mappingId;

    // Scale 6 so conversions like 5000 steps / 60 min = 83.333333 survive.
    @Column(name = "coefficient", nullable = false, precision = 38, scale = 6)
    @NotNull(message = "Coefficient is required")
    private BigDecimal coefficient;

    @Column(name = "valid_from", nullable = false)
    @NotNull(message = "Valid from is required")
    private LocalDate validFrom;
}
