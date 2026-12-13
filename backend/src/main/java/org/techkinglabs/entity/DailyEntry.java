package org.techkinglabs.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "daily_entries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DailyEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "goal_id", nullable = false)
    @NotNull(message = "Goal ID is required")
    private Long goalId;

    @Column(name = "entry_date", nullable = false)
    @NotNull(message = "Entry date is required")
    private LocalDate entryDate;

    @Column(name = "actual_value", nullable = false)
    @NotNull(message = "Actual value is required")
    private BigDecimal actualValue;

    /**
     * Snapshot of the target effective on the entry date. Null when no
     * target covered that date (pause gap or after the goal ended):
     * the entry still counts, percentages are not computed for it.
     */
    @Column(name = "target_value")
    private BigDecimal targetValue;

    @Column(name = "note", length = 1000)
    private String note;

    /**
     * Persisted opt-in/opt-out for activity mapping projection, set only
     * on source entries. {@code false} means the user explicitly chose
     * not to count this entry toward the mapped target goal; backfill
     * and re-enabling a mapping must never resurrect it. {@code true}
     * means counting was chosen (explicitly, or by default when the
     * entry was created under an enabled mapping). {@code null} means
     * no choice was recorded (entries predating the mapping, created
     * while it was disabled, or generated entries, which always carry
     * {@code null}).
     */
    @Column(name = "count_toward_target")
    private Boolean countTowardTarget;

    /**
     * Set only on generated entries: the source entry this entry was
     * calculated from by an activity mapping. Unique, so one source entry
     * projects to at most one generated entry. Generated entries are
     * edited and deleted through their source, never directly.
     */
    @Column(name = "source_entry_id", unique = true)
    private Long sourceEntryId;

    /** Set only on generated entries: the mapping that produced this entry. */
    @Column(name = "activity_mapping_id")
    private Long activityMappingId;

    public boolean isGenerated() {
        return sourceEntryId != null;
    }
}
