import React, { useCallback, useMemo, useState } from 'react';
import type { Goal, GoalPeriod, TargetHistoryEntry } from '../../types';
import { GOAL_PERIODS, PERIOD_LABELS } from '../../types';
import { formatDate, isValidISODate } from '../../utils/date';
import { formatNumber } from '../../utils/format';
import { derivePeriodEquivalents, pauseStartAfterValidTo } from '../../utils/goalMath';
import { targetHistorySchema, validate } from '../../validation/schemas';
import { useConfirm } from '../ui/ConfirmProvider';
import DatePicker from '../DatePicker';
import FieldError from '../ui/FieldError';
import { CheckIcon, CloseIcon, PencilIcon, PlusIcon, TrashIcon } from '../ui/icons';

interface TargetHistoryInput {
  validFrom: string;
  validTo?: string | null;
  targetValue: number;
  period: GoalPeriod;
  relinkPrevious?: boolean;
}

interface GoalTargetHistoryProps {
  goal: Goal;
  onAdd: (input: TargetHistoryInput) => Promise<unknown>;
  onUpdate: (historyId: number, input: TargetHistoryInput) => Promise<unknown>;
  onDelete: (historyId: number) => Promise<unknown>;
  isMutating?: boolean;
}

interface FormState {
  validFrom: string;
  validTo: string;
  targetValue: string;
  period: GoalPeriod;
  relinkPrevious: boolean;
}

const EMPTY_FORM: FormState = {
  validFrom: '',
  validTo: '',
  targetValue: '',
  period: 'WEEK',
  relinkPrevious: true,
};

const GoalTargetHistory: React.FC<GoalTargetHistoryProps> = ({
  goal,
  onAdd,
  onUpdate,
  onDelete,
  isMutating = false,
}) => {
  const confirm = useConfirm();
  const [isAdding, setIsAdding] = useState(false);
  const [addForm, setAddForm] = useState<FormState>(EMPTY_FORM);
  const [addErrors, setAddErrors] = useState<Record<string, string>>({});

  const [editingId, setEditingId] = useState<number | null>(null);
  const [editForm, setEditForm] = useState<FormState>(EMPTY_FORM);
  const [editErrors, setEditErrors] = useState<Record<string, string>>({});

  const sortedHistory = useMemo(
    () =>
      [...(goal.targetHistory ?? [])].sort((a, b) => b.validFrom.localeCompare(a.validFrom)),
    [goal.targetHistory]
  );

  const closeAdd = useCallback(() => {
    setIsAdding(false);
    setAddForm(EMPTY_FORM);
    setAddErrors({});
  }, []);

  const handleAdd = useCallback(
    async (event: React.FormEvent) => {
      event.preventDefault();
      const result = validate(targetHistorySchema, addForm);
      if (!result.success) {
        setAddErrors(result.fieldErrors);
        return;
      }
      setAddErrors({});
      await onAdd(result.data);
      closeAdd();
    },
    [addForm, onAdd, closeAdd]
  );

  const startEdit = useCallback((entry: TargetHistoryEntry) => {
    setEditingId(entry.id);
    setEditForm({
      validFrom: entry.validFrom,
      validTo: entry.validTo ?? '',
        targetValue: String(entry.targetValue),
      period: entry.period ?? 'WEEK',
      relinkPrevious: true,
    });
    setEditErrors({});
  }, []);

  const cancelEdit = useCallback(() => {
    setEditingId(null);
    setEditErrors({});
  }, []);

  const submitEdit = useCallback(
    async (historyId: number) => {
      const result = validate(targetHistorySchema, editForm);
      if (!result.success) {
        setEditErrors(result.fieldErrors);
        return;
      }
      setEditErrors({});
      await onUpdate(historyId, result.data);
      setEditingId(null);
    },
    [editForm, onUpdate]
  );

  const handleDelete = useCallback(
    async (historyId: number) => {
      const confirmed = await confirm({
        title: 'Delete target change',
        message: 'Delete this target change? The period it covered becomes a pause (no target), and existing entries keep their target snapshots.',
        confirmLabel: 'Delete',
        destructive: true,
      });
      if (confirmed) await onDelete(historyId);
    },
    [confirm, onDelete]
  );

  const addPreview = useMemo(() => {
    const numeric = Number(addForm.targetValue);
    if (addForm.targetValue.trim() === '' || !Number.isFinite(numeric)) return null;
    return derivePeriodEquivalents(numeric, addForm.period);
  }, [addForm.targetValue, addForm.period]);

  // A validTo inserted inside/before existing later coverage leaves a
  // pause after it — the surrounding target does not resume on its own.
  const pauseWarning = (form: FormState, excludeId?: number): string | null => {
    if (!isValidISODate(form.validFrom) || !isValidISODate(form.validTo)) return null;
    const pauseStart = pauseStartAfterValidTo(
      goal.targetHistory,
      { validFrom: form.validFrom, validTo: form.validTo },
      excludeId
    );
    if (!pauseStart) return null;
    return (
      `Warning: after ${formatDate(form.validTo)} a pause follows — no target starts on ` +
      `${formatDate(pauseStart)}, and the surrounding target will not resume automatically. ` +
      'Add the next target yourself if coverage should continue.'
    );
  };
  const addPauseWarning = pauseWarning(addForm);
  const editPauseWarning = editingId !== null ? pauseWarning(editForm, editingId) : null;

  return (
    <div className="pane-detail mb-6">
      <div className="mb-2 flex items-center justify-between">
        <h3 className="text-lg font-medium text-[var(--text-primary)]">Target History</h3>
        <button
          type="button"
          onClick={() => setIsAdding(true)}
          className="btn btn-primary rounded-full"
          title="Add target change"
          aria-label="Add target change"
          disabled={isAdding}
        >
          <PlusIcon />
        </button>
      </div>

      {isAdding ? (
        <form
          onSubmit={handleAdd}
          className="surface-sunken mb-3 rounded-xl border border-[var(--border)] p-4"
        >
          <div className="grid grid-cols-1 gap-3 md:grid-cols-4">
            <div>
              <label className="form-label" htmlFor="target-valid-from">
                Valid From *
              </label>
              <DatePicker
                id="target-valid-from"
                value={addForm.validFrom}
                onChange={(value) => setAddForm((previous) => ({ ...previous, validFrom: value }))}
                className="mb-0"
                invalid={Boolean(addErrors.validFrom)}
              />
              <FieldError message={addErrors.validFrom} />
            </div>
            <div>
              <label className="form-label" htmlFor="target-valid-to">
                Valid To (optional)
              </label>
              <DatePicker
                id="target-valid-to"
                value={addForm.validTo}
                onChange={(value) => setAddForm((previous) => ({ ...previous, validTo: value }))}
                min={addForm.validFrom || undefined}
                className="mb-0"
                invalid={Boolean(addErrors.validTo)}
              />
              <FieldError message={addErrors.validTo} />
            </div>
            <div>
              <label className="form-label" htmlFor="target-value">
                New Value ({goal.unit}) *
              </label>
              <input
                id="target-value"
                type="number"
                step="0.01"
                value={addForm.targetValue}
                  onChange={(event) =>
                    setAddForm((previous) => ({ ...previous, targetValue: event.target.value }))
                  }
                className="form-input mb-0"
                aria-invalid={Boolean(addErrors.targetValue)}
              />
              <FieldError message={addErrors.targetValue} />
            </div>
            <div>
              <label className="form-label" htmlFor="target-period">
                Per
              </label>
              <select
                id="target-period"
                value={addForm.period}
                onChange={(event) =>
                  setAddForm((previous) => ({
                    ...previous,
                     period: event.target.value as GoalPeriod,
                  }))
                }
                className="form-input mb-0"
              >
                {GOAL_PERIODS.map((period) => (
                  <option key={period} value={period}>
                    {PERIOD_LABELS[period]}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {addPreview ? (
            <p className="mt-2 text-xs text-[var(--text-muted)]">
              Equals ≈ {formatNumber(addPreview.day)}/day, {formatNumber(addPreview.week)}/week,{' '}
              {formatNumber(addPreview.month)}/month, {formatNumber(addPreview.year)}/year
            </p>
          ) : null}

          {addPauseWarning ? (
            <p
              role="status"
              className="mt-2 rounded-md px-3 py-2 text-xs"
              style={{ backgroundColor: 'var(--warning-bg)', color: 'var(--warning-text)' }}
            >
              {addPauseWarning}
            </p>
          ) : null}

          <label className="mt-3 flex cursor-pointer items-center gap-2 text-sm text-[var(--text-secondary)]">
            <input
              type="checkbox"
              checked={addForm.relinkPrevious}
              onChange={(event) =>
                setAddForm((previous) => ({ ...previous, relinkPrevious: event.target.checked }))
              }
              className="rounded accent-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]"
            />
            End previous target the day before this one starts
          </label>

          <div className="mt-3 flex items-center gap-2">
            <button type="submit" className="btn btn-success" disabled={isMutating}>
              Save Change
            </button>
            <button type="button" onClick={closeAdd} className="btn btn-secondary">
              Cancel
            </button>
          </div>
          <p className="mt-2 text-xs text-[var(--text-muted)]">
            Valid To empty means open-ended. Setting Valid To ends or pauses the goal after that
            date — it then shows as inactive until a new target starts. Uncheck the box above to
            keep a pause gap between the previous target's Valid To and this target's start.
          </p>
        </form>
      ) : null}

      {sortedHistory.length === 0 ? (
        <p className="text-[var(--text-muted)]">No target changes recorded.</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="table">
            <thead>
              <tr>
                <th scope="col">Valid From</th>
                <th scope="col">Valid To</th>
                <th scope="col">Target</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {sortedHistory.map((entry) => {
                const isEditing = editingId === entry.id;
                const equivalents = derivePeriodEquivalents(
                  Number(entry.targetValue),
                  entry.period ?? 'WEEK'
                );

                if (isEditing) {
                  return (
                    <tr key={entry.id}>
                      <td className="whitespace-nowrap p-1 text-sm">
                        <DatePicker
                          value={editForm.validFrom}
                          onChange={(value) =>
                            setEditForm((previous) => ({ ...previous, validFrom: value }))
                          }
                          className="mb-0 w-full"
                          invalid={Boolean(editErrors.validFrom)}
                        />
                      </td>
                      <td className="whitespace-nowrap p-1 text-sm">
                        <DatePicker
                          value={editForm.validTo}
                          onChange={(value) =>
                            setEditForm((previous) => ({ ...previous, validTo: value }))
                          }
                          min={editForm.validFrom || undefined}
                          className="mb-0 w-full"
                          invalid={Boolean(editErrors.validTo)}
                        />
                        <label className="mt-1 flex cursor-pointer items-center gap-1 text-xs text-[var(--text-secondary)]">
                          <input
                            type="checkbox"
                            checked={editForm.relinkPrevious}
                            onChange={(event) =>
                              setEditForm((previous) => ({
                                ...previous,
                                relinkPrevious: event.target.checked,
                              }))
                            }
                            className="rounded accent-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]"
                          />
                          End previous target the day before this one starts
                        </label>
                        {editPauseWarning ? (
                          <p
                            role="status"
                            className="mt-1 max-w-56 whitespace-normal rounded-md px-2 py-1 text-xs"
                            style={{
                              backgroundColor: 'var(--warning-bg)',
                              color: 'var(--warning-text)',
                            }}
                          >
                            {editPauseWarning}
                          </p>
                        ) : null}
                      </td>
                      <td className="whitespace-nowrap p-1 text-sm">
                        <div className="flex gap-1">
                          <input
                            type="number"
                            step="0.01"
                            value={editForm.targetValue}
                            onChange={(event) =>
                              setEditForm((previous) => ({
                                ...previous,
                                targetValue: event.target.value,
                              }))
                            }
                            className="form-input mb-0 w-20"
                            aria-label="Target value"
                          />
                          <select
                            value={editForm.period}
                            onChange={(event) =>
                              setEditForm((previous) => ({
                                ...previous,
                                period: event.target.value as GoalPeriod,
                              }))
                            }
                            className="form-input mb-0"
                            aria-label="Target period"
                          >
                            {GOAL_PERIODS.map((period) => (
                              <option key={period} value={period}>
                                {PERIOD_LABELS[period]}
                              </option>
                            ))}
                          </select>
                        </div>
                      </td>
                      <td className="whitespace-nowrap text-sm">
                        <FieldError
                          message={editErrors.validFrom ?? editErrors.validTo ?? editErrors.targetValue}
                        />
                        <div className="flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => void submitEdit(entry.id)}
                            disabled={isMutating}
                            className="btn-icon text-green-600 hover:text-green-800 dark:text-green-400 dark:hover:text-green-300"
                            title="Accept"
                            aria-label="Accept changes"
                          >
                            <CheckIcon />
                          </button>
                          <button
                            type="button"
                            onClick={cancelEdit}
                            className="btn-icon text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
                            title="Cancel"
                            aria-label="Cancel changes"
                          >
                            <CloseIcon className="h-5 w-5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                }

                return (
                  <tr key={entry.id}>
                    <td className="whitespace-nowrap text-sm">{formatDate(entry.validFrom)}</td>
                    <td className="whitespace-nowrap text-sm">
                      {entry.validTo ? formatDate(entry.validTo) : 'Forever'}
                    </td>
                    <td className="whitespace-nowrap text-sm">
                      <div className="font-medium">
                        {formatNumber(entry.targetValue)} {goal.unit}/{PERIOD_LABELS[entry.period ?? 'WEEK']}
                      </div>
                      <div className="text-xs text-[var(--text-muted)]">
                        ≈ {formatNumber(equivalents.day)}/day · {formatNumber(equivalents.week)}/wk ·{' '}
                        {formatNumber(equivalents.month)}/mo · {formatNumber(equivalents.year)}/yr
                      </div>
                    </td>
                    <td className="whitespace-nowrap text-sm">
                      <div className="flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() => startEdit(entry)}
                          className="btn-icon text-blue-600 hover:text-blue-800 dark:text-blue-400 dark:hover:text-blue-300"
                          title="Edit"
                          aria-label="Edit target change"
                        >
                          <PencilIcon />
                        </button>
                        <button
                          type="button"
                          onClick={() => void handleDelete(entry.id)}
                          disabled={isMutating}
                          className="btn-icon text-red-600 hover:text-red-800 dark:text-red-400 dark:hover:text-red-300"
                          title="Delete"
                          aria-label="Delete target change"
                        >
                          <TrashIcon />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
};

export default React.memo(GoalTargetHistory);
