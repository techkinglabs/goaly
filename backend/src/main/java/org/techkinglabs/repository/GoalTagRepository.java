package org.techkinglabs.repository;

import org.techkinglabs.entity.GoalTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface GoalTagRepository extends JpaRepository<GoalTag, GoalTag.GoalTagId> {

    @Query("SELECT gt FROM GoalTag gt WHERE gt.id.goalId IN :goalIds")
    List<GoalTag> findByGoalIdIn(@Param("goalIds") Collection<Long> goalIds);

    @Modifying
    @Query("DELETE FROM GoalTag gt WHERE gt.id.goalId = :goalId")
    void deleteByGoalId(@Param("goalId") Long goalId);

    @Modifying
    @Query("DELETE FROM GoalTag gt WHERE gt.id.tagId = :tagId")
    void deleteByTagId(@Param("tagId") Long tagId);
}
