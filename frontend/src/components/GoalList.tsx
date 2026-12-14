import React, { useCallback } from 'react';
import type { Goal, GoalPriority } from '../types';
import { GOAL_PRIORITY_LABELS } from '../types';
import { goalPriority, PRIORITY_FILLED_BARS } from '../utils/priority';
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
 * Signal-style priority indicator: three bars of rising height, filled
 * up to the level (Low 1, Medium 2, High 3). Monochrome, so colour
 * stays reserved for tags; the text level is in the tooltip/aria-label.
 */
const PRIORITY_BAR_HEIGHTS = ['h-1.5', 'h-2.5', 'h-3.5'] as const;

const PriorityBars: React.FC<{ priority: GoalPriority }> = ({ priority }) => (
  <span
    className="inline-flex shrink-0 items-end gap-[2px]"
    role="img"
    aria-label={`Priority: ${GOAL_PRIORITY_LABELS[priority]}`}
    title={`Priority: ${GOAL_PRIORITY_LABELS[priority]}`}
  >
    {PRIORITY_BAR_HEIGHTS.map((height, index) => (
      <span
        key={height}
        aria-hidden="true"
        className={`w-[3px] rounded-sm ${height} ${
          index < PRIORITY_FILLED_BARS[priority]
            ? 'bg-[var(--text-secondary)]'
            : 'bg-[var(--border)]'
        }`}
      />
    ))}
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
            <PriorityBars priority={goalPriority(goal)} />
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

        {goal.tags && goal.tags.length > 0 ? (
          <div className="mt-2 flex flex-wrap gap-1.5">
            {goal.tags.map((tag) => (
              <TagChip key={tag.id} tag={tag} />
            ))}
          </div>
        ) : null}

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
