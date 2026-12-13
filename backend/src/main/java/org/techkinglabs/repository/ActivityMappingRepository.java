package org.techkinglabs.repository;

import org.techkinglabs.entity.ActivityMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ActivityMappingRepository extends JpaRepository<ActivityMapping, Long> {
    Optional<ActivityMapping> findBySourceGoalId(Long sourceGoalId);

    Optional<ActivityMapping> findByTargetGoalId(Long targetGoalId);

    Optional<ActivityMapping> findBySourceGoalIdAndIdNot(Long sourceGoalId, Long id);

    Optional<ActivityMapping> findByTargetGoalIdAndIdNot(Long targetGoalId, Long id);

    List<ActivityMapping> findBySourceGoalIdOrTargetGoalId(Long sourceGoalId, Long targetGoalId);
}
