package org.techkinglabs.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.techkinglabs.dto.EntryTotalsResponse;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Server-side paging and aggregates against a real PostgreSQL: the client
 * must receive only the requested page, newest first, with correct totals.
 */
@Testcontainers
@SpringBootTest
class DailyEntryPagingIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17");

    private final DailyEntryRepository repository;
    private final GoalRepository goalRepository;
    private Long goal1Id;
    private Long goal2Id;

    @Autowired
    DailyEntryPagingIntegrationTest(DailyEntryRepository repository, GoalRepository goalRepository) {
        this.repository = repository;
        this.goalRepository = goalRepository;
    }

    @BeforeEach
    void seed() {
        repository.deleteAll();
        goalRepository.deleteAll();
        goal1Id = goalRepository.save(goal("goal-1")).getId();
        goal2Id = goalRepository.save(goal("goal-2")).getId();
        // 25 entries for goal 1 on consecutive days, 3 for goal 2.
        for (int i = 0; i < 25; i++) {
            repository.save(entry(goal1Id, LocalDate.of(2026, 1, 1).plusDays(i), i + 1));
        }
        for (int i = 0; i < 3; i++) {
            repository.save(entry(goal2Id, LocalDate.of(2026, 1, 20).plusDays(i), 100));
        }
    }

    private Goal goal(String name) {
        Goal goal = new Goal();
        goal.setName(name);
        goal.setDescription("paging test");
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
    void returnsOnlyRequestedPageNewestFirst() {
        Page<DailyEntry> page = repository.findPage(goal1Id, null, null,
                PageRequest.of(1, 20, Sort.by(Sort.Direction.DESC, "entryDate")
                        .and(Sort.by(Sort.Direction.DESC, "id"))));

        assertThat(page.getTotalElements()).isEqualTo(25);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getContent()).hasSize(5);
        assertThat(page.getContent().get(0).getEntryDate()).isEqualTo(LocalDate.of(2026, 1, 5));
    }

    @Test
    void filtersByDateRange() {
        Page<DailyEntry> page = repository.findPage(null,
                LocalDate.of(2026, 1, 20), LocalDate.of(2026, 1, 22),
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "entryDate")));

        assertThat(page.getTotalElements()).isEqualTo(6);
    }

    @Test
    void totalsAndSummaryAggregateInDatabase() {
        List<EntryTotalsResponse> totals = repository.findTotalsByGoal(
                LocalDate.of(2026, 1, 19), LocalDate.of(2026, 1, 25));

        EntryTotalsResponse goal1 = totals.stream()
                .filter(t -> t.goalId().equals(goal1Id)).findFirst().orElseThrow();
        assertThat(goal1.total()).isEqualByComparingTo("325");
        assertThat(goal1.weekTotal()).isEqualByComparingTo("154");

        assertThat(repository.sumActualValue(goal2Id,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31)))
                .isEqualByComparingTo("300");
    }
}
