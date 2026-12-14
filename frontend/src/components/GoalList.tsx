import React, { useCallback } from 'react';
import type { Goal, GoalPriority } from '../types';
import { GOAL_PRIORITY_LABELS } from '../types';
import { goalPriority } from '../utils/priority';
import { effectiveGoalTarget, effectiveGoalPeriod, periodLabel, progressBarClass } from '../utils/goalMath';
import { formatNumber, formatPercent } from '../utils/format';
import GoalStatusDot from './ui/GoalStatusDot';
import TagChip from './ui/TagChip';
import EmptyState from './ui/EmptyState';
import { PencilIcon, TrashIcon } from './ui/icons';

interface GoalListProps {
  goals: Goal[];
  selectedGoalId: number | null;
  /** `goalId -> summed actualValue (all time)`, precomputed by `useEntries`. */
  totalsByGoalId: Map<number, number>;
  /** `goalId -> summed actualValue for the current week`, precomputed by `useEntries`. */
  weekTotalsByGoalId: Map<number, number>;
  onEdit?: (goal: Goal) => void;
  onDelete?: (id: number) => void;
  onSelect?: (goal: Goal) => void;
  deletingGoalId?: number | null;
  /** Shown instead of the default empty text, e.g. when a tag filter matches nothing. */
  emptyTitle?: string;
  emptyDescription?: string;
}

/**
 * Monochrome priority badge: emphasis, not colour, carries the level
 * (High is darkest/boldest, Low faintest), matching the neutral chrome.
 */
const PRIORITY_BADGE_CLASS: Record<GoalPriority, string> = {
  HIGH: 'border-[var(--text-primary)] font-semibold text-[var(--text-primary)]',
  MEDIUM: 'border-[var(--border-strong)] font-medium text-[var(--text-secondary)]',
  LOW: 'border-[var(--border)] font-medium text-[var(--text-muted)]',
};

const PriorityBadge: React.FC<{ priority: GoalPriority }> = ({ priority }) => (
  <span
    className={`inline-flex items-center rounded-full border px-2 py-0.5 text-xs ${PRIORITY_BADGE_CLASS[priority]}`}
    aria-label={`Priority: ${GOAL_PRIORITY_LABELS[priority]}`}
    title={`Priority: ${GOAL_PRIORITY_LABELS[priority]}`}
  >
    {GOAL_PRIORITY_LABELS[priority]}
  </span>
);

interface GoalListItemProps {
  goal: Goal;
  progress: number;
  isSelected: boolean;
  isDeleting: boolean;
  onEdit?: (goal: Goal) => void;
  onDelete?: (id: number) => void;
  onSelect?: (goal: Goal) => void;
}

/**
 * Memoized row: re-renders only when this goal's own data, progress or
 * selection changes — not when a sibling row updates.
 */
const GoalListItem = React.memo<GoalListItemProps>(
  ({ goal, progress, isSelected, isDeleting, onEdit, onDelete, onSelect }) => {
    const handleSelect = useCallback(() => onSelect?.(goal), [onSelect, goal]);

    const handleEdit = useCallback(
      (event: React.MouseEvent) => {
        event.stopPropagation();
        onEdit?.(goal);
      },
      [onEdit, goal]
    );

    const handleDelete = useCallback(
      (event: React.MouseEvent) => {
        event.stopPropagation();
        onDelete?.(goal.id);
      },
      [onDelete, goal.id]
    );

    const handleKeyDown = useCallback(
      (event: React.KeyboardEvent) => {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          onSelect?.(goal);
        }
      },
      [onSelect, goal]
    );

    return (
      <div
        role="button"
        tabIndex={0}
        aria-pressed={isSelected}
        onClick={handleSelect}
        onKeyDown={handleKeyDown}
        className={`card goal-card mb-0 cursor-pointer p-3 transition-all ${
          isSelected ? 'selected' : 'hover:shadow-md'
        } ${isDeleting ? 'pointer-events-none opacity-50' : ''}`}
      >
        <div className="flex items-start justify-between gap-2">
          <h3 className="text-md flex min-w-0 items-center gap-2 font-medium text-[var(--text-primary)]">
            <GoalStatusDot active={goal.active} />
            <span className="truncate">{goal.name}</span>
          </h3>
          <div className="flex items-center gap-1">
            {onEdit ? (
              <button
                type="button"
                onClick={handleEdit}
                className="btn-icon text-blue-600 hover:text-blue-800 dark:text-blue-400 dark:hover:text-blue-300"
                title="Edit"
                aria-label={`Edit goal ${goal.name}`}
              >
                <PencilIcon />
              </button>
            ) : null}
            {onDelete ? (
              <button
                type="button"
                onClick={handleDelete}
                disabled={isDeleting}
                className="btn-icon text-red-600 hover:text-red-800 dark:text-red-400 dark:hover:text-red-300"
                title="Delete"
                aria-label={`Delete goal ${goal.name}`}
              >
                <TrashIcon />
              </button>
            ) : null}
          </div>
        </div>

        <div className="mt-2 flex flex-wrap gap-1.5">
          <PriorityBadge priority={goalPriority(goal)} />
          {goal.tags?.map((tag) => (
            <TagChip key={tag.id} tag={tag} />
          ))}
        </div>

        <div className="mt-2">
          <div
            className="progress-track h-2 w-full"
            role="progressbar"
            aria-valuenow={Math.round(progress)}
            aria-valuemin={0}
            aria-valuemax={100}
            aria-label={`${goal.name} progress`}
          >
            <div
              className={`h-2 rounded-full ${progressBarClass(progress)}`}
              style={{ width: `${Math.min(progress, 100)}%` }}
            />
          </div>
          <div className="mt-1 flex justify-between text-xs text-[var(--text-muted)]">
            <span>{formatPercent(progress, 0)}</span>
            <span>
              {formatNumber(effectiveGoalTarget(goal))} {goal.unit}
              {effectiveGoalPeriod(goal) ? ` (${periodLabel(effectiveGoalPeriod(goal))})` : ''}
            </span>
          </div>
        </div>
      </div>
    );
  }
);

GoalListItem.displayName = 'GoalListItem';

const GoalList: React.FC<GoalListProps> = ({
  goals,
  selectedGoalId,
  totalsByGoalId,
  weekTotalsByGoalId,
  onEdit,
  onDelete,
  onSelect,
  deletingGoalId = null,
  emptyTitle = 'No goals yet',
  emptyDescription = 'Create your first goal to start tracking progress.',
}) => {
  if (goals.length === 0) {
    return <EmptyState title={emptyTitle} description={emptyDescription} />;
  }

  return (
    <div className="space-y-4">
      {goals.map((goal) => {
        // Progress is the current week's actual vs. target; it is intentionally
        // NOT clamped to 100% and resets to 0 at the start of a new week.
        const total = weekTotalsByGoalId.get(goal.id) ?? 0;
        const target = effectiveGoalTarget(goal);
        const progress = target > 0 ? (total / target) * 100 : 0;

        return (
          <GoalListItem
            key={goal.id}
            goal={goal}
            progress={progress}
            isSelected={goal.id === selectedGoalId}
            isDeleting={deletingGoalId === goal.id}
            onEdit={onEdit}
            onDelete={onDelete}
            onSelect={onSelect}
          />
        );
      })}
    </div>
  );
};

export default React.memo(GoalList);
