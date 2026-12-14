package org.techkinglabs.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.techkinglabs.dto.TagRequest;
import org.techkinglabs.dto.TagResponse;
import org.techkinglabs.entity.GoalTag;
import org.techkinglabs.entity.Tag;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.GoalTagRepository;
import org.techkinglabs.repository.TagRepository;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tags and their assignment to goals. Semantics:
 * <ul>
 *   <li>Names are unique case-insensitively and stored trimmed, as typed.</li>
 *   <li>Assigning replaces the goal's whole tag set; duplicate ids in
 *       the request collapse to one assignment.</li>
 *   <li>Deleting a tag removes its assignments; goals are untouched.</li>
 * </ul>
 * Whether an absent {@code tagIds} means "unchanged" is decided by the
 * caller (GoalService); this service only ever replaces explicitly.
 */
@Service
public class TagService {

    private final TagRepository tagRepository;
    private final GoalTagRepository goalTagRepository;

    public TagService(TagRepository tagRepository, GoalTagRepository goalTagRepository) {
        this.tagRepository = tagRepository;
        this.goalTagRepository = goalTagRepository;
    }

    @Transactional(readOnly = true)
    public List<TagResponse> getTags() {
        return tagRepository.findAll().stream()
                .sorted(Comparator.comparing(Tag::getName, String.CASE_INSENSITIVE_ORDER))
                .map(TagService::toResponse)
                .toList();
    }

    @Transactional
    public TagResponse createTag(TagRequest request) {
        String name = request.name().trim();
        if (tagRepository.findByNameIgnoreCase(name).isPresent()) {
            throw new IllegalArgumentException("A tag named '" + name + "' already exists");
        }
        Tag tag = new Tag(null, name, request.color());
        return toResponse(tagRepository.save(tag));
    }

    @Transactional
    public TagResponse updateTag(Long id, TagRequest request) {
        Tag tag = tagRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tag not found with id: " + id));
        String name = request.name().trim();
        if (tagRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new IllegalArgumentException("A tag named '" + name + "' already exists");
        }
        tag.setName(name);
        tag.setColor(request.color());
        return toResponse(tagRepository.save(tag));
    }

    @Transactional
    public void deleteTag(Long id) {
        Tag tag = tagRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tag not found with id: " + id));
        goalTagRepository.deleteByTagId(id);
        tagRepository.delete(tag);
    }

    /** Rejects unknown tag ids before anything is written. */
    @Transactional(readOnly = true)
    public void validateTagIdsExist(Collection<Long> tagIds) {
        if (tagIds == null || tagIds.isEmpty()) {
            return;
        }
        Set<Long> distinct = new LinkedHashSet<>(tagIds);
        long found = tagRepository.findAllById(distinct).size();
        if (found != distinct.size()) {
            throw new IllegalArgumentException("One or more tag ids do not exist");
        }
    }

    /** Replaces the goal's tags with exactly {@code tagIds} (empty clears). */
    @Transactional
    public void assignTags(Long goalId, Collection<Long> tagIds) {
        validateTagIdsExist(tagIds);
        goalTagRepository.deleteByGoalId(goalId);
        if (tagIds == null || tagIds.isEmpty()) {
            return;
        }
        List<GoalTag> assignments = new LinkedHashSet<>(tagIds).stream()
                .map(tagId -> new GoalTag(goalId, tagId))
                .toList();
        goalTagRepository.saveAll(assignments);
    }

    @Transactional
    public void deleteAssignmentsForGoal(Long goalId) {
        goalTagRepository.deleteByGoalId(goalId);
    }

    @Transactional(readOnly = true)
    public List<Tag> getTagsForGoal(Long goalId) {
        return getTagsByGoalIds(List.of(goalId)).getOrDefault(goalId, List.of());
    }

    /** Batch load for goal lists: two queries regardless of goal count. */
    @Transactional(readOnly = true)
    public Map<Long, List<Tag>> getTagsByGoalIds(Collection<Long> goalIds) {
        if (goalIds == null || goalIds.isEmpty()) {
            return Map.of();
        }
        List<GoalTag> assignments = goalTagRepository.findByGoalIdIn(goalIds);
        if (assignments.isEmpty()) {
            return Map.of();
        }
        Map<Long, Tag> tagsById = tagRepository.findAllById(
                        assignments.stream().map(a -> a.getId().getTagId()).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Tag::getId, t -> t));
        return assignments.stream()
                .collect(Collectors.groupingBy(
                        a -> a.getId().getGoalId(),
                        Collectors.mapping(a -> tagsById.get(a.getId().getTagId()),
                                Collectors.collectingAndThen(Collectors.toList(), tags -> tags.stream()
                                        .sorted(Comparator.comparing(Tag::getName, String.CASE_INSENSITIVE_ORDER))
                                        .toList()))));
    }

    public static TagResponse toResponse(Tag tag) {
        return new TagResponse(tag.getId(), tag.getName(), tag.getColor());
    }
}
