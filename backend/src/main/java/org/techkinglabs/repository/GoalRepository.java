package org.techkinglabs.repository;

import org.techkinglabs.entity.Goal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GoalRepository extends JpaRepository<Goal, Long> {
    // No findByActive*: response active is derived (manual flag AND a
    // target covering today), so filtering happens in GoalService.
}
