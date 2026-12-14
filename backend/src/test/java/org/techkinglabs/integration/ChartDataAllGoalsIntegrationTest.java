package org.techkinglabs.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.techkinglabs.dto.GoalChartView;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The all-goals chart grid comes from one query: every goal crossed with
 * every day in range, zero-filled where a goal has no entry that day.
 */
@Testcontainers
@SpringBootTest
class ChartDataAllGoalsIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    private final DailyEntryRepository entryRepository;
    private final GoalRepository goalRepository;
    private Long goal1Id;
    private Long goal2Id;

    @Autowired
    ChartDataAllGoalsIntegrationTest(DailyEntryRepository entryRepository,
                                     GoalRepository goalRepository) {
        this.entryRepository = entryRepository;
        this.goalRepository = goalRepository;
    }

    @BeforeEach
    void seed() {
        entryRepository.deleteAll();
        goalRepository.deleteAll();
        goal1Id = goalRepository.save(goal("goal-1")).getId();
        goal2Id = goalRepository.save(goal("goal-2")).getId();
        entryRepository.save(entry(goal1Id, LocalDate.of(2026, 1, 1), 10));
        entryRepository.save(entry(goal1Id, LocalDate.of(2026, 1, 1), 5));
        entryRepository.save(entry(goal2Id, LocalDate.of(2026, 1, 3), 7));
    }

    private Goal goal(String name) {
        Goal goal = new Goal();
        goal.setName(name);
        goal.setDescription("chart test");
        goal.setUnit("units");
        goal.setActive(true);
        return goal;
    }

    private DailyEntry entry(Long goalId, LocalDate date, long value) {
        DailyEntry entry = new DailyEntry();
        entry.setGoalId(goalId);
        entry.setEntryDate(date);
        entry.setActualValue(BigDecimal.valueOf(value));
        entry.setTargetValue(BigDecimal.TEN);
        return entry;
    }

    @Test
    void returnsGoalByDayGridWithZeroFill() {
        List<GoalChartView> rows = entryRepository.findChartDataForAllGoals(
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 3));

        assertThat(rows).hasSize(6);
        assertThat(rows).anySatisfy(row -> {
            assertThat(row.goalId()).isEqualTo(goal1Id);
            assertThat(row.entryDate()).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(row.actualValue()).isEqualByComparingTo("15");
        });
        assertThat(rows).anySatisfy(row -> {
            assertThat(row.goalId()).isEqualTo(goal2Id);
            assertThat(row.entryDate()).isEqualTo(LocalDate.of(2026, 1, 3));
            assertThat(row.actualValue()).isEqualByComparingTo("7");
        });
        assertThat(rows.stream()
                .filter(row -> row.actualValue().signum() == 0)
                .count()).isEqualTo(4);
    }

    @Test
    void minEntryDateAcrossAllGoals() {
        assertThat(entryRepository.findMinEntryDate()).isEqualTo(LocalDate.of(2026, 1, 1));
    }

    @Test
    void firstEntryDatePerGoal() {
        var rows = entryRepository.findFirstEntryDateByGoalIds(List.of(goal1Id, goal2Id));

        assertThat(rows).hasSize(2);
        assertThat(rows).anySatisfy(row -> {
            assertThat(row.goalId()).isEqualTo(goal1Id);
            assertThat(row.firstEntryDate()).isEqualTo(LocalDate.of(2026, 1, 1));
        });
        assertThat(rows).anySatisfy(row -> {
            assertThat(row.goalId()).isEqualTo(goal2Id);
            assertThat(row.firstEntryDate()).isEqualTo(LocalDate.of(2026, 1, 3));
        });
    }
}
