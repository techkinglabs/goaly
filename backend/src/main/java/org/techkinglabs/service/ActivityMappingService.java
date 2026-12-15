package org.techkinglabs.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.dto.ActivityMappingRequest;
import org.techkinglabs.dto.ActivityMappingResponse;
import org.techkinglabs.entity.ActivityCoefficient;
import org.techkinglabs.entity.ActivityMapping;
import org.techkinglabs.entity.DailyEntry;
import org.techkinglabs.entity.Goal;
import org.techkinglabs.exception.GoalNotFoundException;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.ActivityCoefficientRepository;
import org.techkinglabs.repository.ActivityMappingRepository;
import org.techkinglabs.repository.DailyEntryRepository;
import org.techkinglabs.repository.GoalRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Activity mappings: entries of a source goal (Ice Skating) automatically
 * count toward an aggregate target goal (Physical Activity) through a
 * generated, linked entry in the target goal.
 *
 * <p>Rules: one aggregate target per source goal, no chaining (a target
 * cannot be a source and vice versa), one input metric per mapping.
 * Generated entries are projections of their source entry — editing or
 * deleting the source syncs or removes them, and they cannot be edited
 * directly. Coefficients have history; changing one recalculates the
 * generated entries instead of freezing a snapshot on each entry. The
 * per-entry counting choice is persisted on the source entry, so an
 * explicit opt-out is respected by backfill and re-enabling alike.
 */
@Service
public class ActivityMappingService {

    private final ActivityMappingRepository mappingRepository;
    private final ActivityCoefficientRepository coefficientRepository;
    private final DailyEntryRepository dailyEntryRepository;
    private final GoalRepository goalRepository;
    private final TargetHistoryService targetHistoryService;

    public ActivityMappingService(ActivityMappingRepository mappingRepository,
                                  ActivityCoefficientRepository coefficientRepository,
                                  DailyEntryRepository dailyEntryRepository,
                                  GoalRepository goalRepository,
                                  TargetHistoryService targetHistoryService) {
        this.mappingRepository = mappingRepository;
        this.coefficientRepository = coefficientRepository;
        this.dailyEntryRepository = dailyEntryRepository;
        this.goalRepository = goalRepository;
        this.targetHistoryService = targetHistoryService;
    }

    // ------------------------------------------------------------------
    // Mapping CRUD
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ActivityMappingResponse> getMappings() {
        return mappingRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ActivityMappingResponse createMapping(ActivityMappingRequest request) {
        validateMapping(request.sourceGoalId(), request.targetGoalId(), null);

        ActivityMapping mapping = new ActivityMapping();
        mapping.setSourceGoalId(request.sourceGoalId());
        mapping.setTargetGoalId(request.targetGoalId());
        mapping.setEnabled(request.enabled() == null || request.enabled());
        mapping.setDescription(normalizeDescription(request.description()));
        mapping = mappingRepository.save(mapping);

        upsertCoefficient(mapping.getId(), request.coefficient(), request.validFrom());

        if (mapping.isEnabled() && !Boolean.FALSE.equals(request.applyToExisting())) {
            backfill(mapping);
        }
        return toResponse(mapping);
    }

    @Transactional
    public ActivityMappingResponse updateMapping(Long id, ActivityMappingRequest request) {
        ActivityMapping mapping = mappingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Activity mapping not found with id: " + id));
        validateMapping(request.sourceGoalId(), request.targetGoalId(), id);

        boolean sourceChanged = !mapping.getSourceGoalId().equals(request.sourceGoalId());
        mapping.setSourceGoalId(request.sourceGoalId());
        mapping.setTargetGoalId(request.targetGoalId());
        if (request.enabled() != null) {
            mapping.setEnabled(request.enabled());
        }
        // Null description = unchanged (e.g. enable/disable toggle);
        // an explicit blank string clears the note.
        if (request.description() != null) {
            mapping.setDescription(normalizeDescription(request.description()));
        }
        mapping = mappingRepository.save(mapping);

        // Same validFrom replaces the history row; a new validFrom adds one.
        upsertCoefficient(mapping.getId(), request.coefficient(), request.validFrom());

        if (sourceChanged) {
            // Generated entries point at entries of the old source goal;
            // they no longer belong to this mapping.
            dailyEntryRepository.deleteByActivityMappingId(mapping.getId());
        } else {
            // Coefficient or target may have changed: regenerate every
            // existing projection.
            regenerate(mapping);
        }
        if (mapping.isEnabled() && !Boolean.FALSE.equals(request.applyToExisting())) {
            backfill(mapping);
        }
        return toResponse(mapping);
    }

    @Transactional
    public void deleteMapping(Long id) {
        ActivityMapping mapping = mappingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Activity mapping not found with id: " + id));
        deleteMappingAndGenerated(mapping);
    }

    /**
     * Goal deletion cleanup: mappings touching the goal (as source or
     * target) go away together with their generated entries, so no
     * foreign key is violated and no orphan projection survives.
     * Source entries in other goals remain.
     */
    @Transactional
    public void deleteMappingsForGoal(Long goalId) {
        for (ActivityMapping mapping : mappingRepository.findBySourceGoalIdOrTargetGoalId(goalId, goalId)) {
            deleteMappingAndGenerated(mapping);
        }
    }

    private void deleteMappingAndGenerated(ActivityMapping mapping) {
        dailyEntryRepository.deleteByActivityMappingId(mapping.getId());
        coefficientRepository.deleteByMappingId(mapping.getId());
        mappingRepository.delete(mapping);
        // No JPA associations, so Hibernate cannot order this delete
        // before a following goal delete by itself; flush explicitly.
        mappingRepository.flush();
    }

    private void validateMapping(Long sourceGoalId, Long targetGoalId, Long excludeMappingId) {
        if (sourceGoalId.equals(targetGoalId)) {
            throw new IllegalArgumentException("Source and target goal must be different");
        }
        goalRepository.findById(sourceGoalId).orElseThrow(() -> new GoalNotFoundException(sourceGoalId));
        goalRepository.findById(targetGoalId).orElseThrow(() -> new GoalNotFoundException(targetGoalId));

        // One aggregate target per source goal.
        Optional<ActivityMapping> sameSource = excludeMappingId == null
                ? mappingRepository.findBySourceGoalId(sourceGoalId)
                : mappingRepository.findBySourceGoalIdAndIdNot(sourceGoalId, excludeMappingId);
        if (sameSource.isPresent()) {
            throw new IllegalArgumentException(
                    "Goal " + sourceGoalId + " already counts toward goal " + sameSource.get().getTargetGoalId());
        }
        // No chaining: the target must not itself be a source, and the
        // source must not itself be a target.
        Optional<ActivityMapping> targetIsSource = excludeMappingId == null
                ? mappingRepository.findBySourceGoalId(targetGoalId)
                : mappingRepository.findBySourceGoalIdAndIdNot(targetGoalId, excludeMappingId);
        if (targetIsSource.isPresent()) {
            throw new IllegalArgumentException(
                    "Goal " + targetGoalId + " already counts toward another goal; mappings cannot chain");
        }
        Optional<ActivityMapping> sourceIsTarget = excludeMappingId == null
                ? mappingRepository.findByTargetGoalId(sourceGoalId)
                : mappingRepository.findByTargetGoalIdAndIdNot(sourceGoalId, excludeMappingId);
        if (sourceIsTarget.isPresent()) {
            throw new IllegalArgumentException(
                    "Goal " + sourceGoalId + " is already an aggregate target; mappings cannot chain");
        }
    }

    // ------------------------------------------------------------------
    // Projection: source entry lifecycle
    // ------------------------------------------------------------------

    /**
     * After a source entry is created: persist the counting choice on
     * the entry and project it into the target goal when an enabled
     * mapping exists and the user did not opt out. An explicit choice
     * is stored as given (even without a mapping, so a later mapping
     * backfill still respects an opt-out); with no explicit choice,
     * {@code true} is stored only when an enabled mapping makes the
     * entry count by default, otherwise the choice stays unrecorded
     * ({@code null}).
     */
    @Transactional
    public void onEntryCreated(DailyEntry source, Boolean countTowardTarget) {
        Optional<ActivityMapping> mapping = mappingRepository.findBySourceGoalId(source.getGoalId());
        boolean enabledMapping = mapping.map(ActivityMapping::isEnabled).orElse(false);
        if (countTowardTarget != null) {
            source.setCountTowardTarget(countTowardTarget);
        } else if (enabledMapping) {
            source.setCountTowardTarget(Boolean.TRUE);
        }
        if (Boolean.FALSE.equals(source.getCountTowardTarget()) || !enabledMapping) {
            return;
        }
        createGenerated(mapping.get(), source);
    }

    /**
     * After a source entry is updated, keep its projection in sync.
     * An explicit choice replaces the persisted one: opt-out deletes
     * the projection, opt-in creates or syncs it. With no explicit
     * choice the persisted choice stands: {@code false} never
     * (re)creates a projection, {@code true} creates a missing one
     * under an enabled mapping, and an existing projection keeps
     * syncing unless the entry opted out.
     */
    @Transactional
    public void onEntryUpdated(DailyEntry source, Boolean countTowardTarget) {
        if (countTowardTarget != null) {
            source.setCountTowardTarget(countTowardTarget);
        }
        Optional<DailyEntry> generated = dailyEntryRepository.findBySourceEntryId(source.getId());
        if (Boolean.FALSE.equals(source.getCountTowardTarget())) {
            generated.ifPresent(dailyEntryRepository::delete);
            return;
        }
        Optional<ActivityMapping> mapping = mappingRepository.findBySourceGoalId(source.getGoalId());
        if (mapping.isEmpty()) {
            // Mapping was deleted; its generated entries went with it.
            return;
        }
        if (generated.isPresent()) {
            syncGenerated(mapping.get(), source, generated.get());
        } else if (Boolean.TRUE.equals(source.getCountTowardTarget()) && mapping.get().isEnabled()) {
            createGenerated(mapping.get(), source);
        }
    }

    /** Deleting a source entry deletes its projection with it. */
    @Transactional
    public void onEntryDeleted(DailyEntry source) {
        dailyEntryRepository.findBySourceEntryId(source.getId())
                .ifPresent(dailyEntryRepository::delete);
    }

    // ------------------------------------------------------------------
    // Generated entries
    // ------------------------------------------------------------------

    private DailyEntry createGenerated(ActivityMapping mapping, DailyEntry source) {
        DailyEntry generated = new DailyEntry();
        generated.setSourceEntryId(source.getId());
        generated.setActivityMappingId(mapping.getId());
        applyProjection(mapping, source, generated, true);
        return dailyEntryRepository.save(generated);
    }

    private void syncGenerated(ActivityMapping mapping, DailyEntry source, DailyEntry generated) {
        generated.setActivityMappingId(mapping.getId());
        // Same snapshot rule as a direct entry edit: recalculate only
        // when the projection moves to another date (source date edit)
        // or another goal (mapping retargeted). A value/note/coefficient
        // sync preserves the snapshot taken when it was first projected.
        boolean recalculateSnapshot = !java.util.Objects.equals(generated.getGoalId(), mapping.getTargetGoalId())
                || !java.util.Objects.equals(generated.getEntryDate(), source.getEntryDate());
        applyProjection(mapping, source, generated, recalculateSnapshot);
        dailyEntryRepository.save(generated);
    }

    private void applyProjection(ActivityMapping mapping, DailyEntry source,
                                 DailyEntry generated, boolean recalculateSnapshot) {
        generated.setGoalId(mapping.getTargetGoalId());
        generated.setEntryDate(source.getEntryDate());
        // actual_value is NUMERIC(38,2) while the coefficient carries
        // 6 decimals; round explicitly so the API response matches
        // what is stored instead of relying on database rounding.
        generated.setActualValue(source.getActualValue()
                .multiply(coefficientEffectiveOn(mapping.getId(), source.getEntryDate()))
                .setScale(2, RoundingMode.HALF_UP));
        if (recalculateSnapshot) {
            generated.setTargetValue(
                    targetHistoryService.getEffectiveTarget(mapping.getTargetGoalId(), source.getEntryDate()));
        }
        // The counting choice lives on the source entry only.
        generated.setCountTowardTarget(null);
        generated.setNote(buildNote(source));
    }

    /**
     * Recalculate every generated entry of the mapping (coefficient or
     * target changed). A source that opted out, or no longer exists,
     * loses its generated entry.
     */
    private void regenerate(ActivityMapping mapping) {
        for (DailyEntry generated : dailyEntryRepository.findByActivityMappingId(mapping.getId())) {
            Optional<DailyEntry> source = dailyEntryRepository.findById(generated.getSourceEntryId());
            if (source.isEmpty() || Boolean.FALSE.equals(source.get().getCountTowardTarget())) {
                dailyEntryRepository.delete(generated);
            } else {
                syncGenerated(mapping, source.get(), generated);
            }
        }
    }

    /**
     * Project source entries that have no generated entry yet. Entries
     * that explicitly opted out are never projected, whatever triggered
     * the backfill (mapping creation, update or re-enabling).
     *
     * <p>Conscious trade-off: this issues a few queries per source entry
     * (existing projection, effective coefficient, target snapshot).
     * Fine at single-user scale where backfill runs rarely over tens of
     * entries; batch-loading coefficients and projections would be the
     * scaling path if that ever changes.
     */
    private void backfill(ActivityMapping mapping) {
        for (DailyEntry source : dailyEntryRepository.findByGoalIdAndSourceEntryIdIsNull(mapping.getSourceGoalId())) {
            if (Boolean.FALSE.equals(source.getCountTowardTarget())) {
                continue;
            }
            if (dailyEntryRepository.findBySourceEntryId(source.getId()).isEmpty()) {
                createGenerated(mapping, source);
            }
        }
    }

    // ------------------------------------------------------------------
    // Coefficients
    // ------------------------------------------------------------------

    private void upsertCoefficient(Long mappingId, BigDecimal coefficient, LocalDate validFrom) {
        ActivityCoefficient row = coefficientRepository.findByMappingIdAndValidFrom(mappingId, validFrom)
                .orElseGet(ActivityCoefficient::new);
        row.setMappingId(mappingId);
        row.setCoefficient(coefficient);
        row.setValidFrom(validFrom);
        coefficientRepository.save(row);
    }

    /**
     * Coefficient effective on a date: latest history row starting on or
     * before it, or the earliest row for entries older than the history.
     */
    BigDecimal coefficientEffectiveOn(Long mappingId, LocalDate date) {
        return coefficientRepository
                .findFirstByMappingIdAndValidFromLessThanEqualOrderByValidFromDesc(mappingId, date)
                .or(() -> coefficientRepository.findFirstByMappingIdOrderByValidFromAsc(mappingId))
                .map(ActivityCoefficient::getCoefficient)
                .orElseThrow(() -> new IllegalStateException(
                        "Activity mapping " + mappingId + " has no coefficient"));
    }

    /**
     * "Calculated from Ice Skating (300 kcal) · 30 min" — built from the
     * source entry's current value and note on every sync, so the note
     * can never disagree with the data. Truncated to the note column.
     */
    private String buildNote(DailyEntry source) {
        Goal sourceGoal = goalRepository.findById(source.getGoalId())
                .orElseThrow(() -> new GoalNotFoundException(source.getGoalId()));
        String note = "Calculated from " + sourceGoal.getName()
                + " (" + format(source.getActualValue()) + " " + sourceGoal.getUnit() + ")";
        if (source.getNote() != null && !source.getNote().isBlank()) {
            note += " · " + source.getNote().trim();
        }
        return note.length() <= 1000 ? note : note.substring(0, 1000);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }

    private String format(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private ActivityMappingResponse toResponse(ActivityMapping mapping) {
        ActivityCoefficient latest = coefficientRepository
                .findFirstByMappingIdOrderByValidFromDesc(mapping.getId())
                .orElse(null);
        return new ActivityMappingResponse(
                mapping.getId(),
                mapping.getSourceGoalId(),
                mapping.getTargetGoalId(),
                latest == null ? null : latest.getCoefficient(),
                latest == null ? null : latest.getValidFrom(),
                mapping.isEnabled(),
                dailyEntryRepository.countByActivityMappingId(mapping.getId()),
                mapping.getDescription()
        );
    }
}
