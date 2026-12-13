package org.techkinglabs.repository;

import org.techkinglabs.entity.ActivityCoefficient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ActivityCoefficientRepository extends JpaRepository<ActivityCoefficient, Long> {
    List<ActivityCoefficient> findByMappingIdOrderByValidFromAsc(Long mappingId);

    Optional<ActivityCoefficient> findFirstByMappingIdAndValidFromLessThanEqualOrderByValidFromDesc(
            Long mappingId, LocalDate date);

    Optional<ActivityCoefficient> findFirstByMappingIdOrderByValidFromAsc(Long mappingId);

    Optional<ActivityCoefficient> findFirstByMappingIdOrderByValidFromDesc(Long mappingId);

    Optional<ActivityCoefficient> findByMappingIdAndValidFrom(Long mappingId, LocalDate validFrom);

    @Modifying
    @Query("delete from ActivityCoefficient c where c.mappingId = :mappingId")
    void deleteByMappingId(Long mappingId);
}
