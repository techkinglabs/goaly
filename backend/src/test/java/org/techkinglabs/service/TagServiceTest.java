package org.techkinglabs.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.techkinglabs.dto.TagRequest;
import org.techkinglabs.entity.GoalTag;
import org.techkinglabs.entity.Tag;
import org.techkinglabs.exception.ResourceNotFoundException;
import org.techkinglabs.repository.GoalTagRepository;
import org.techkinglabs.repository.TagRepository;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TagServiceTest {

    @Mock
    private TagRepository tagRepository;

    @Mock
    private GoalTagRepository goalTagRepository;

    @InjectMocks
    private TagService tagService;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
    }

    @Test
    void createTrimsNameAndSaves() {
        when(tagRepository.findByNameIgnoreCase("Health")).thenReturn(Optional.empty());
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> {
            Tag t = inv.getArgument(0);
            t.setId(1L);
            return t;
        });

        var result = tagService.createTag(new TagRequest("  Health  ", "#22c55e"));

        assertEquals("Health", result.name());
        assertEquals("#22c55e", result.color());
    }

    @Test
    void createDuplicateNameCaseInsensitiveRejected() {
        when(tagRepository.findByNameIgnoreCase("health"))
                .thenReturn(Optional.of(new Tag(1L, "Health", "#22c55e")));

        assertThrows(IllegalArgumentException.class,
                () -> tagService.createTag(new TagRequest("health", "#3b82f6")));
        verify(tagRepository, never()).save(any());
    }

    @Test
    void updateToAnotherTagsNameRejectedButOwnNameDifferentCaseOk() {
        Tag tag = new Tag(1L, "Health", "#22c55e");
        when(tagRepository.findById(1L)).thenReturn(Optional.of(tag));
        when(tagRepository.existsByNameIgnoreCaseAndIdNot("Outdoor", 1L)).thenReturn(true);
        assertThrows(IllegalArgumentException.class,
                () -> tagService.updateTag(1L, new TagRequest("Outdoor", "#22c55e")));

        when(tagRepository.existsByNameIgnoreCaseAndIdNot("HEALTH", 1L)).thenReturn(false);
        when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));
        assertEquals("HEALTH", tagService.updateTag(1L, new TagRequest("HEALTH", "#3b82f6")).name());
    }

    @Test
    void updateMissingTagIs404() {
        when(tagRepository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> tagService.updateTag(9L, new TagRequest("X", "#22c55e")));
    }

    @Test
    void deleteTagRemovesAssignmentsOnly() {
        Tag tag = new Tag(1L, "Health", "#22c55e");
        when(tagRepository.findById(1L)).thenReturn(Optional.of(tag));

        tagService.deleteTag(1L);

        verify(goalTagRepository).deleteByTagId(1L);
        verify(tagRepository).delete(tag);
    }

    @Test
    void assignMultipleTagsDedupesAndReplaces() {
        when(tagRepository.findAllById(any())).thenReturn(List.of(
                new Tag(1L, "Health", "#22c55e"), new Tag(2L, "Outdoor", "#3b82f6")));

        tagService.assignTags(10L, List.of(1L, 2L, 1L));

        verify(goalTagRepository).deleteByGoalId(10L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<GoalTag>> captor = ArgumentCaptor.forClass(List.class);
        verify(goalTagRepository).saveAll(captor.capture());
        assertEquals(2, captor.getValue().size());
        assertTrue(captor.getValue().stream().allMatch(gt -> gt.getId().getGoalId() == 10L));
    }

    @Test
    void assignEmptyClearsWithoutSaving() {
        tagService.assignTags(10L, List.of());
        verify(goalTagRepository).deleteByGoalId(10L);
        verify(goalTagRepository, never()).saveAll(any());
    }

    @Test
    void assignUnknownTagRejectedBeforeDeletingExisting() {
        when(tagRepository.findAllById(any())).thenReturn(List.of(new Tag(1L, "Health", "#22c55e")));

        assertThrows(IllegalArgumentException.class,
                () -> tagService.assignTags(10L, List.of(1L, 99L)));
        verify(goalTagRepository, never()).deleteByGoalId(anyLong());
        verify(goalTagRepository, never()).saveAll(any());
    }

    @Test
    void tagsByGoalIdsGroupsAndSorts() {
        when(goalTagRepository.findByGoalIdIn(List.of(10L, 11L))).thenReturn(List.of(
                new GoalTag(10L, 2L), new GoalTag(10L, 1L), new GoalTag(11L, 1L)));
        when(tagRepository.findAllById(any())).thenReturn(List.of(
                new Tag(1L, "health", "#22c55e"), new Tag(2L, "Outdoor", "#3b82f6")));

        var byGoal = tagService.getTagsByGoalIds(List.of(10L, 11L));

        assertEquals(List.of("health", "Outdoor"),
                byGoal.get(10L).stream().map(Tag::getName).toList());
        assertEquals(1, byGoal.get(11L).size());
        assertTrue(tagService.getTagsByGoalIds(List.of()).isEmpty());
    }
}
