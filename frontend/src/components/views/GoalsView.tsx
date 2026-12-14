import React, { useCallback, useEffect, useMemo, useState } from 'react';
import type { DailyEntryPayload, Goal, GoalFilter, GoalPayload } from '../../types';
import { GOAL_FILTERS, GOAL_FILTER_LABELS } from '../../types';
import GoalDetail from '../GoalDetail';
import GoalForm from '../GoalForm';
import GoalList from '../GoalList';
import EmptyState from '../ui/EmptyState';
import ErrorBoundary from '../ui/ErrorBoundary';
import Modal from '../ui/Modal';
import TagChip from '../ui/TagChip';
import { useTags } from '../../hooks/useTags';
import { filterGoalsByTags, toggleTagSelection } from '../../utils/tags';
import { filterGoalsBySearch } from '../../utils/goalSearch';
import {
  GOAL_SORT_LABELS,
  GOAL_SORT_MODES,
  resolveStoredGoalSort,
  sortDirectionDescription,
  sortGoals,
} from '../../utils/goalSort';
import { usePersistedState } from '../../hooks/usePersistedState';
import { ArrowDownIcon, ArrowUpIcon, CloseIcon, PlusIcon } from '../ui/icons';

interface GoalsViewProps {
  goals: Goal[];
  totalsByGoalId: Map<number, number>;
  weekTotalsByGoalId: Map<number, number>;
  selectedGoal: Goal | null;
  selectedGoalId: number | null;
  goalFilter: GoalFilter;
  isDarkMode: boolean;
  onFilterChange: (filter: GoalFilter) => void;
  onSelectGoal: (goal: Goal) => void;
  onCreateGoal: (payload: GoalPayload) => Promise<unknown>;
  onUpdateGoal: (id: number, payload: GoalPayload) => Promise<unknown>;
  onDeleteGoal: (id: number) => void;
  onCreateEntry: (payload: DailyEntryPayload) => Promise<unknown>;
  onUpdateEntry: (id: number, payload: DailyEntryPayload) => Promise<unknown>;
  onDeleteEntry: (id: number) => void;
  onGoalUpdated: (goal: Goal) => void;
  isCreatingGoal: boolean;
  isUpdatingGoal: boolean;
  deletingGoalId: number | null;
  isMutatingEntry: boolean;
  deletingEntryId: number | null;
}

const GoalsView: React.FC<GoalsViewProps> = ({
  goals,
  totalsByGoalId,
  weekTotalsByGoalId,
  selectedGoal,
  selectedGoalId,
  goalFilter,
  isDarkMode,
  onFilterChange,
  onSelectGoal,
  onCreateGoal,
  onUpdateGoal,
  onDeleteGoal,
  onCreateEntry,
  onUpdateEntry,
  onDeleteEntry,
  onGoalUpdated,
  isCreatingGoal,
  isUpdatingGoal,
  deletingGoalId,
  isMutatingEntry,
  deletingEntryId,
}) => {
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [editingGoal, setEditingGoal] = useState<Goal | null>(null);
  const { tags } = useTags();
  const [selectedTagIds, setSelectedTagIds] = useState<number[]>([]);
  // Drop filter selections for tags that no longer exist (deleted in
  // the picker), otherwise the list would stay empty with no chip to
  // switch off.
  const activeTagIds = useMemo(
    () => selectedTagIds.filter((id) => tags.some((tag) => tag.id === id)),
    [selectedTagIds, tags]
  );
  // Sort choice persists across reloads. Selector labels are neutral
  // (Priority / Name / Created) and the direction toggle owns the
  // actual order ('default' = the mode's natural order, e.g. Priority
  // highest first); switching mode resets it. Legacy stored modes
  // 'newest'/'oldest' migrate to Created default/reversed, and an
  // unrecognised value falls back to Priority.
  const [storedSortMode, setStoredSortMode] = usePersistedState<string>(
    'goaly.goalSortMode',
    'priority'
  );
  const [storedSortDirection, setStoredSortDirection] = usePersistedState<string>(
    'goaly.goalSortDirection',
    'default'
  );
  const { mode: sortMode, direction: sortDirection } = resolveStoredGoalSort(
    storedSortMode,
    storedSortDirection
  );
  // Write the migrated/canonical values back once, so storage stops
  // carrying retired modes and later toggles are not re-migrated.
  useEffect(() => {
    if (storedSortMode !== sortMode) setStoredSortMode(sortMode);
    if (storedSortDirection !== sortDirection) setStoredSortDirection(sortDirection);
  }, [
    storedSortMode,
    storedSortDirection,
    sortMode,
    sortDirection,
    setStoredSortMode,
    setStoredSortDirection,
  ]);
  const handleSortModeChange = useCallback(
    (mode: string) => {
      setStoredSortMode(mode);
      setStoredSortDirection('default');
    },
    [setStoredSortMode, setStoredSortDirection]
  );
  // Wildcard search over goal names; deliberately not persisted, so a
  // reload never opens on a mysteriously empty list.
  const [searchQuery, setSearchQuery] = useState('');
  const isSearching = searchQuery.trim() !== '';
  // Active/inactive filtering happens server-side (the goals prop),
  // tag OR-filtering and search here; ordering applies last, within
  // whatever list remains visible.
  const visibleGoals = useMemo(
    () =>
      sortGoals(
        filterGoalsBySearch(filterGoalsByTags(goals, activeTagIds), searchQuery),
        sortMode,
        sortDirection
      ),
    [goals, activeTagIds, searchQuery, sortMode, sortDirection]
  );
  const emptyTitle = isSearching
    ? activeTagIds.length > 0
      ? 'No goals match your search and tags'
      : 'No goals match your search'
    : activeTagIds.length > 0
      ? 'No goals with the selected tags'
      : undefined;
  const emptyDescription = isSearching
    ? activeTagIds.length > 0
      ? 'Try clearing the search or the tag filter.'
      : 'Try a different search, or clear it. * matches any characters, ? one character.'
    : activeTagIds.length > 0
      ? 'Try clearing the tag filter.'
      : undefined;

  const handleCreate = useCallback(
    async (payload: GoalPayload) => {
      const created = await onCreateGoal(payload);
      if (created) setIsCreateOpen(false);
    },
    [onCreateGoal]
  );

  const handleUpdate = useCallback(
    async (payload: GoalPayload) => {
      if (!editingGoal) return;
      const updated = await onUpdateGoal(editingGoal.id, payload);
      if (updated) setEditingGoal(null);
    },
    [editingGoal, onUpdateGoal]
  );

  return (
    <div className="flex flex-col gap-4 lg:h-[calc(100vh-200px)] lg:flex-row">
      <div className="pane max-h-[45vh] w-full overflow-y-auto p-3 sm:p-4 lg:max-h-none lg:w-1/3">
        <div className="mb-6 flex items-center justify-between gap-2">
          <div className="flex gap-2" role="group" aria-label="Filter goals">
            {GOAL_FILTERS.map((filter) => (
              <button
                key={filter}
                type="button"
                onClick={() => onFilterChange(filter)}
                aria-pressed={goalFilter === filter}
                className={goalFilter === filter ? 'btn btn-primary' : 'btn btn-secondary'}
              >
                {GOAL_FILTER_LABELS[filter]}
              </button>
            ))}
          </div>
          <button
            type="button"
            onClick={() => setIsCreateOpen(true)}
            className="btn btn-primary ml-auto flex items-center justify-center"
            aria-label="Create goal"
          >
            <PlusIcon className="h-6 w-6" />
          </button>
        </div>

        <div className="mb-4 flex flex-wrap items-center gap-2">
          <div className="relative min-w-[10rem] flex-1">
            <label htmlFor="goal-search" className="sr-only">
              Search goals
            </label>
            <input
              id="goal-search"
              type="text"
              inputMode="search"
              autoComplete="off"
              value={searchQuery}
              onChange={(event) => setSearchQuery(event.target.value)}
              placeholder="Search goals (* ?)"
              title="Wildcard search: * = any characters, ? = one character. Without wildcards, matches part of the name."
              className="form-input py-1.5 pr-9 text-sm"
              style={{ marginBottom: 0, paddingRight: '2.25rem' }}
            />
            {searchQuery !== '' ? (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                aria-label="Clear search"
                title="Clear search"
                className="btn-icon absolute top-1/2 right-1 -translate-y-1/2 text-[var(--text-muted)] hover:text-[var(--text-primary)]"
              >
                <CloseIcon className="h-4 w-4" />
              </button>
            ) : null}
          </div>
          <div className="ml-auto flex items-center gap-2">
            <label htmlFor="goal-sort" className="text-sm text-[var(--text-muted)]">
              Sort
            </label>
            <select
              id="goal-sort"
              value={sortMode}
              onChange={(event) => handleSortModeChange(event.target.value)}
              className="form-input py-1.5 text-sm"
              style={{ width: 'auto', marginBottom: 0 }}
            >
              {GOAL_SORT_MODES.map((mode) => (
                <option key={mode} value={mode}>
                  {GOAL_SORT_LABELS[mode]}
                </option>
              ))}
            </select>
            <button
              type="button"
              onClick={() => {
                setStoredSortMode(sortMode);
                setStoredSortDirection(sortDirection === 'reversed' ? 'default' : 'reversed');
              }}
              aria-pressed={sortDirection === 'reversed'}
              aria-label={`Sort direction: ${sortDirectionDescription(sortMode, sortDirection)}. Activate to reverse.`}
              title={`${sortDirectionDescription(sortMode, sortDirection)} — click to reverse`}
              className="btn btn-secondary" style={{ padding: '0.375rem 0.5rem' }}
            >
              {sortDirection === 'reversed' ? (
                <ArrowUpIcon className="h-4 w-4" />
              ) : (
                <ArrowDownIcon className="h-4 w-4" />
              )}
            </button>
          </div>
        </div>

        {tags.length > 0 ? (
          <div className="mb-4 flex flex-wrap gap-1.5" role="group" aria-label="Filter goals by tag">
            {tags.map((tag) => (
              <TagChip
                key={tag.id}
                tag={tag}
                selected={activeTagIds.includes(tag.id)}
                onClick={() => setSelectedTagIds((previous) => toggleTagSelection(previous, tag.id))}
              />
            ))}
            {activeTagIds.length > 0 ? (
              <button
                type="button"
                onClick={() => setSelectedTagIds([])}
                className="text-xs font-medium text-[var(--accent)] hover:underline"
              >
                Clear
              </button>
            ) : null}
          </div>
        ) : null}

        <GoalList
          goals={visibleGoals}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
          selectedGoalId={selectedGoalId}
          totalsByGoalId={totalsByGoalId}
          weekTotalsByGoalId={weekTotalsByGoalId}
          onEdit={setEditingGoal}
          onDelete={onDeleteGoal}
          onSelect={onSelectGoal}
          deletingGoalId={deletingGoalId}
        />
      </div>

      <div className="pane-detail w-full p-3 sm:p-4 lg:w-2/3 lg:overflow-y-auto">
        {selectedGoal ? (
          <ErrorBoundary boundaryName="goal-detail">
            <GoalDetail
              // Remount when the selection changes so local UI state resets.
              key={selectedGoal.id}
              goal={selectedGoal}
              isDarkMode={isDarkMode}
              onCreateEntry={onCreateEntry}
              onUpdateEntry={onUpdateEntry}
              onDeleteEntry={onDeleteEntry}
              onGoalUpdated={onGoalUpdated}
              isMutatingEntry={isMutatingEntry}
              deletingEntryId={deletingEntryId}
            />
          </ErrorBoundary>
        ) : (
          <EmptyState
            title={goals.length === 0 ? 'No goals to show' : 'Select a goal to view details'}
            description={
              goals.length === 0
                ? 'Create a goal to start tracking your progress.'
                : undefined
            }
            className="h-full"
            action={
              goals.length === 0 ? (
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => setIsCreateOpen(true)}
                >
                  Create Goal
                </button>
              ) : undefined
            }
          />
        )}
      </div>

      <Modal
        open={isCreateOpen}
        title="Create New Goal"
        onClose={() => setIsCreateOpen(false)}
      >
        <GoalForm mode="create" onSubmit={handleCreate} isSubmitting={isCreatingGoal} />
      </Modal>

      <Modal
        open={editingGoal !== null}
        title="Edit Goal"
        onClose={() => setEditingGoal(null)}
      >
        {editingGoal ? (
          <GoalForm
            key={editingGoal.id}
            mode="edit"
            goal={editingGoal}
            onSubmit={handleUpdate}
            onCancel={() => setEditingGoal(null)}
            isSubmitting={isUpdatingGoal}
          />
        ) : null}
      </Modal>
    </div>
  );
};

export default GoalsView;
