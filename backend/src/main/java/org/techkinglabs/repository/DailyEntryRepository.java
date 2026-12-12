package org.techkinglabs.repository;

import org.techkinglabs.dto.DailyEntryChartView;
import org.techkinglabs.dto.EntryTotalsResponse;
import org.techkinglabs.entity.DailyEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface DailyEntryRepository extends JpaRepository<DailyEntry, Long> {
    List<DailyEntry> findByGoalIdOrderByEntryDate(Long goalId);

    /**
     * One page of entries with optional filters. Sorting comes from the
     * {@link Pageable}; the service whitelists the sort fields and always
     * appends id as a tie-breaker so pages are stable.
     */
    @Query("""
            SELECT d FROM DailyEntry d
            WHERE (:goalId IS NULL OR d.goalId = :goalId)
              AND (:dateFrom IS NULL OR d.entryDate >= :dateFrom)
              AND (:dateTo IS NULL OR d.entryDate <= :dateTo)
            """)
    Page<DailyEntry> findPage(@Param("goalId") Long goalId,
                              @Param("dateFrom") LocalDate dateFrom,
                              @Param("dateTo") LocalDate dateTo,
                              Pageable pageable);

    /** All-time and current-week sums per goal, in one grouped query. */
    @Query("""
            SELECT new org.techkinglabs.dto.EntryTotalsResponse(
                d.goalId,
                COALESCE(SUM(d.actualValue), 0),
                COALESCE(SUM(CASE WHEN d.entryDate >= :weekFrom AND d.entryDate <= :weekTo
                                  THEN d.actualValue ELSE 0 END), 0))
            FROM DailyEntry d
            GROUP BY d.goalId
            """)
    List<EntryTotalsResponse> findTotalsByGoal(@Param("weekFrom") LocalDate weekFrom,
                                               @Param("weekTo") LocalDate weekTo);

    @Query("""
            SELECT COALESCE(SUM(d.actualValue), 0) FROM DailyEntry d
            WHERE d.goalId = :goalId AND d.entryDate >= :from AND d.entryDate <= :to
            """)
    BigDecimal sumActualValue(@Param("goalId") Long goalId,
                              @Param("from") LocalDate from,
                              @Param("to") LocalDate to);

    @Modifying
    @Query("delete from DailyEntry d where d.goalId = :goalId")
    void deleteByGoalId(Long goalId);

    List<DailyEntry> findByEntryDateGreaterThanEqualOrderByEntryDate(LocalDate from);

    List<DailyEntry> findByGoalIdInOrderByEntryDate(List<Long> goalIds);

    List<DailyEntry> findByGoalIdInAndEntryDateGreaterThanEqualOrderByEntryDate(List<Long> goalIds, LocalDate from);

    List<DailyEntry> findByGoalIdAndEntryDateGreaterThanEqualOrderByEntryDate(Long goalId, LocalDate from);

    @Query("SELECT MIN(d.entryDate) FROM DailyEntry d WHERE d.goalId = :goalId")
    LocalDate findMinEntryDateByGoalId(@Param("goalId") Long goalId);

    @SuppressWarnings("JpaDataSourceORMInspection")
    @Query(value = """
            SELECT gs::date AS entryDate,
                   COALESCE(SUM(de.actual_value), CAST(0 AS NUMERIC)) AS actualValue
            FROM generate_series(CAST(:from AS date), CAST(:to AS date), '1 day'::interval) gs
            LEFT JOIN daily_entries de
                   ON de.goal_id = :goalId
                   AND de.entry_date = gs::date
            GROUP BY gs
            ORDER BY gs
            """, nativeQuery = true)
    List<DailyEntryChartView> findChartDataByGoalIdAndDateBetween(
            @Param("goalId") Long goalId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);
}
