import React, { useCallback, useMemo, useState } from 'react';
import { useActivityMappings } from '../../hooks/useActivityMappings';
import { useGoals } from '../../hooks/useGoals';
import type { DailyEntry, Goal } from '../../types';
import { conversionPreview, enabledMappingForGoal } from '../../utils/activity';
import { formatNumber } from '../../utils/format';
import { formatDate, todayISO } from '../../utils/date';
import { inlineEntrySchema, validate } from '../../validation/schemas';
import DatePicker from '../DatePicker';
import FieldError from '../ui/FieldError';
import Pagination from '../ui/Pagination';
import { getErrorMessage } from '../../lib/http';
import { CheckIcon, CloseIcon, FlashIcon, PencilIcon, PlusIcon, TrashIcon } from '../ui/icons';

export interface InlineEntryValues {
  entryDate: string;
  actualValue: number;
  note: string | null;
  countTowardTarget?: boolean;
}

interface GoalEntriesTableProps {
  goal: Goal;
  /** One server-side page of entries, newest first. */
  entries: DailyEntry[];
  page: number;
  pageSize: number;
  totalPages: number;
  totalElements: number;
  onPageChange: (page: number) => void;
  onCreate: (values: InlineEntryValues) => void | Promise<unknown>;
  onUpdate?: (entry: DailyEntry, values: InlineEntryValues) => void | Promise<unknown>;
  onDelete?: (id: number) => void | Promise<unknown>;
  onQuickAdd?: () => void | Promise<unknown>;
  /** Today's quick-add amount; 0 disables the button (pause/off day). */
  quickAddAmount?: number;
  isMutating?: boolean;
  deletingEntryId?: number | null;
  loadError?: unknown;
  onRetryLoad?: () => void;
}

interface RowForm {
  entryDate: string;
  value: string;
  note: string;
  countTowardTarget: boolean;
}

const emptyRow = (): RowForm => ({
  entryDate: todayISO(),
  value: '',
  note: '',
  countTowardTarget: true,
});

/**
 * Keyboard affordance for the inline rows: Enter commits, Escape cancels.
 * Enter inside a textarea still inserts a newline.
 */
function useRowKeyDown(onEnter: () => void, onEscape: () => void) {
  return useCallback(
    (event: React.KeyboardEvent) => {
      if (event.key === 'Escape') {
        event.preventDefault();
        onEscape();
        return;
      }
      if (event.key === 'Enter' && (event.target as HTMLElement).tagName !== 'TEXTAREA') {
        event.preventDefault();
        onEnter();
      }
    },
    [onEnter, onEscape]
  );
}

const GoalEntriesTable: React.FC<GoalEntriesTableProps> = ({
  goal,
  entries,
  page,
  pageSize,
  totalPages,
  totalElements,
  onPageChange,
  onCreate,
  onUpdate,
  onDelete,
  onQuickAdd,
  quickAddAmount = 0,
  isMutating = false,
  deletingEntryId = null,
  loadError = null,
  onRetryLoad,
}) => {
  const [isAdding, setIsAdding] = useState(false);
  const [addForm, setAddForm] = useState<RowForm>(emptyRow);
  const [addErrors, setAddErrors] = useState<Record<string, string>>({});

  const [editingId, setEditingId] = useState<number | null>(null);
  const [editForm, setEditForm] = useState<RowForm>(emptyRow);
  const [editErrors, setEditErrors] = useState<Record<string, string>>({});

  // The server returns the page newest first; no client sorting.
  const recentEntries = entries;

  const { mappings } = useActivityMappings();
  const { goals: allGoals } = useGoals('all');
  const mapping = useMemo(() => enabledMappingForGoal(mappings, goal.id), [mappings, goal.id]);
  const targetGoal = useMemo(
    () => allGoals.find((candidate) => candidate.id === mapping?.targetGoalId),
    [allGoals, mapping]
  );
  const targetGoalName = targetGoal?.name;
  const previewLabel = (form: RowForm): string | null => {
    const converted = conversionPreview(mapping, form.value, form.countTowardTarget);
    return converted == null
      ? null
      : `= ${formatNumber(converted)}${targetGoal ? ` ${targetGoal.unit}` : ''}`;
  };

  const startAdd = useCallback(() => {
    setAddForm(emptyRow());
    setAddErrors({});
    setIsAdding(true);
  }, []);

  const cancelAdd = useCallback(() => {
    setIsAdding(false);
    setAddErrors({});
  }, []);

  const commitAdd = useCallback(() => {
    const result = validate(inlineEntrySchema, {
      entryDate: addForm.entryDate,
      actualValue: addForm.value,
      note: addForm.note,
    });
    if (!result.success) {
      setAddErrors(result.fieldErrors);
      return;
    }
    setAddErrors({});
    // Close only on success; runAction resolves undefined on failure, so
    // typed values survive a server error.
    void Promise.resolve(
      onCreate({
        ...result.data,
        ...(mapping
          ? { countTowardTarget: addForm.countTowardTarget }
          : {}),
      })
    ).then((created) => {
      if (created !== undefined) setIsAdding(false);
    });
  }, [addForm, onCreate, mapping]);

  const startEdit = useCallback((entry: DailyEntry) => {
    setEditingId(entry.id);
    setEditForm({
      entryDate: entry.entryDate,
      value: String(entry.actualValue),
      note: entry.note ?? '',
      countTowardTarget: entry.countTowardTarget ?? true,
    });
    setEditErrors({});
  }, []);

  const cancelEdit = useCallback(() => {
    setEditingId(null);
    setEditErrors({});
  }, []);

  const commitEdit = useCallback(
    (entry: DailyEntry) => {
      const result = validate(inlineEntrySchema, {
        entryDate: editForm.entryDate,
        actualValue: editForm.value,
        note: editForm.note,
      });
      if (!result.success) {
        setEditErrors(result.fieldErrors);
        return;
      }
      setEditErrors({});
      void Promise.resolve(
        onUpdate?.(entry, {
          ...result.data,
          ...(mapping ? { countTowardTarget: editForm.countTowardTarget } : {}),
        })
      ).then((updated) => {
        if (updated !== undefined) setEditingId(null);
      });
    },
    [editForm, onUpdate, mapping]
  );

  const addRowKeyDown = useRowKeyDown(commitAdd, cancelAdd);
  const editingEntry = recentEntries.find((entry) => entry.id === editingId);
  const editRowKeyDown = useRowKeyDown(
    useCallback(() => {
      if (editingEntry) commitEdit(editingEntry);
    }, [editingEntry, commitEdit]),
    cancelEdit
  );

  const addError = addErrors.entryDate ?? addErrors.actualValue;
  const editError = editErrors.entryDate ?? editErrors.actualValue;

  return (
    <div className="pane-detail">
       <div className="mb-4 flex items-center justify-between">
         <h3 className="text-lg font-medium text-[var(--text-primary)]">Recent Entries</h3>
         <div className="flex items-center gap-2">
           {onQuickAdd ? (
             <button
               type="button"
               onClick={() => void onQuickAdd()}
               className="btn btn-ghost rounded-full"
               title={
                 quickAddAmount > 0
                   ? `Quick add ${formatNumber(quickAddAmount)} ${goal.unit} (one day's target)`
                   : 'Quick add unavailable today: no target for today (paused or off day)'
               }
               aria-label={
                 quickAddAmount > 0
                   ? `Quick add ${formatNumber(quickAddAmount)} ${goal.unit}`
                   : 'Quick add unavailable today'
               }
               disabled={isMutating || quickAddAmount <= 0}
             >
               <FlashIcon />
               {quickAddAmount > 0 ? (
                 <span>+{formatNumber(quickAddAmount)}</span>
               ) : null}
             </button>
           ) : null}
           <button
             type="button"
             onClick={startAdd}
             className="btn btn-primary rounded-full"
             title="Add Entry"
             aria-label="Add entry"
             disabled={isAdding}
           >
             <PlusIcon />
          </button>
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Date</th>
              <th scope="col">Actual Value</th>
              <th scope="col">Note</th>
              <th scope="col">Actions</th>
            </tr>
          </thead>
          <tbody>
            {isAdding ? (
              <tr onKeyDown={addRowKeyDown}>
                <td className="p-2 align-top text-sm">
                  <DatePicker
                    value={addForm.entryDate}
                    onChange={(value) => setAddForm((previous) => ({ ...previous, entryDate: value }))}
                    className="mb-0 w-full"
                    autoFocus
                    invalid={Boolean(addErrors.entryDate)}
                  />
                </td>
                <td className="p-2 align-top text-sm">
                  <input
                    type="number"
                    value={addForm.value}
                    onChange={(event) =>
                      setAddForm((previous) => ({ ...previous, value: event.target.value }))
                    }
                    className="form-input mb-0 w-full"
                    placeholder={goal.unit}
                    aria-label="Actual value"
                    aria-invalid={Boolean(addErrors.actualValue)}
                  />
                </td>
                <td className="p-2 align-top text-sm">
                  <textarea
                    value={addForm.note}
                    onChange={(event) =>
                      setAddForm((previous) => ({ ...previous, note: event.target.value }))
                    }
                    className="form-input mb-0 w-full"
                    rows={3}
                    placeholder="Add a note…"
                    aria-label="Note"
                  />
                  {mapping ? (
                    <div className="mt-1 flex flex-wrap items-center gap-2">
                      <label className="inline-flex cursor-pointer items-center gap-1 text-xs text-[var(--text-secondary)]">
                        <input
                          type="checkbox"
                          checked={addForm.countTowardTarget}
                          onChange={(event) =>
                            setAddForm((previous) => ({
                              ...previous,
                              countTowardTarget: event.target.checked,
                            }))
                          }
                        />
                        Count toward {targetGoalName ?? 'target goal'}
                      </label>
                      {previewLabel(addForm) ? (
                        <span className="text-xs text-[var(--text-muted)]">
                          {previewLabel(addForm)}
                        </span>
                      ) : null}
                    </div>
                  ) : null}
                </td>
                <td className="p-2 align-top text-sm">
                  <FieldError message={addError} />
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={commitAdd}
                      disabled={isMutating}
                      className="btn-icon text-green-600 hover:text-green-800 dark:text-green-400 dark:hover:text-green-300"
                      title="Accept"
                      aria-label="Accept new entry"
                    >
                      <CheckIcon />
                    </button>
                    <button
                      type="button"
                      onClick={cancelAdd}
                      className="btn-icon text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
                      title="Reject"
                      aria-label="Reject new entry"
                    >
                      <CloseIcon className="h-5 w-5" />
                    </button>
                  </div>
                </td>
              </tr>
            ) : null}

            {loadError ? (
              <tr>
                <td colSpan={4} className="py-6 text-center text-[var(--text-muted)]">
                  Could not load entries: {getErrorMessage(loadError)}
                  {onRetryLoad ? (
                    <button type="button" className="btn btn-secondary ml-3" onClick={onRetryLoad}>
                      Retry
                    </button>
                  ) : null}
                </td>
              </tr>
            ) : recentEntries.length === 0 && !isAdding ? (
              <tr>
                <td colSpan={4} className="py-6 text-center text-[var(--text-muted)]">
                  No entries yet for this goal
                </td>
              </tr>
            ) : null}

            {recentEntries.map((entry) => {
              const isEditing = editingId === entry.id;

              if (isEditing) {
                return (
                  <tr
                    key={entry.id}
                    onKeyDown={editRowKeyDown}
                  >
                    <td className="whitespace-nowrap p-1 text-sm">
                      <DatePicker
                        value={editForm.entryDate}
                        onChange={(value) =>
                          setEditForm((previous) => ({ ...previous, entryDate: value }))
                        }
                        className="mb-0 w-full"
                        invalid={Boolean(editErrors.entryDate)}
                      />
                    </td>
                    <td className="p-2 align-top text-sm">
                      <input
                        type="number"
                        value={editForm.value}
                        onChange={(event) =>
                          setEditForm((previous) => ({ ...previous, value: event.target.value }))
                        }
                        className="form-input mb-0 w-full"
                        aria-label="Actual value"
                        aria-invalid={Boolean(editErrors.actualValue)}
                      />
                    </td>
                    <td className="p-2 align-top text-sm">
                      <textarea
                        value={editForm.note}
                        onChange={(event) =>
                          setEditForm((previous) => ({ ...previous, note: event.target.value }))
                        }
                        className="form-input mb-0 w-full"
                        rows={3}
                        placeholder="Add a note…"
                        aria-label="Note"
                      />
                  {mapping ? (
                    <div className="mt-1 flex flex-wrap items-center gap-2">
                      <label className="inline-flex cursor-pointer items-center gap-1 text-xs text-[var(--text-secondary)]">
                        <input
                          type="checkbox"
                          checked={editForm.countTowardTarget}
                          onChange={(event) =>
                            setEditForm((previous) => ({
                              ...previous,
                              countTowardTarget: event.target.checked,
                            }))
                          }
                        />
                        Count toward {targetGoalName ?? 'target goal'}
                      </label>
                      {previewLabel(editForm) ? (
                        <span className="text-xs text-[var(--text-muted)]">
                          {previewLabel(editForm)}
                        </span>
                      ) : null}
                    </div>
                  ) : null}
                    </td>
                    <td className="p-2 align-top text-sm">
                      <FieldError message={editError} />
                      <div className="flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() => commitEdit(entry)}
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
                          title="Reject"
                          aria-label="Reject changes"
                        >
                          <CloseIcon className="h-5 w-5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              }

              return (
                <tr key={entry.id} className={deletingEntryId === entry.id ? 'opacity-50' : undefined}>
                  <td className="p-2 align-top text-sm">{formatDate(entry.entryDate)}</td>
                  <td className="p-2 align-top text-sm">
                    {formatNumber(entry.actualValue)} {goal.unit}
                  </td>
                  <td className="p-2 align-top text-sm text-[var(--text-secondary)]">
                    {entry.generated ? (
                      <span
                        className="badge badge-info mr-2"
                        title="Generated from a source entry. Edit the source entry to change or delete this."
                      >
                        Calculated
                      </span>
                    ) : null}
                    {entry.note || (
                      <span className="text-[var(--text-muted)]">—</span>
                    )}
                    {entry.generated ? (
                      <div className="mt-1 text-xs text-[var(--text-muted)]">
                        Edit the source entry to change this.
                      </div>
                    ) : null}
                  </td>
                  <td className="p-2 align-top text-sm">
                    <div className="flex items-center gap-1">
                      {!entry.generated && onUpdate ? (
                        <button
                          type="button"
                          onClick={() => startEdit(entry)}
                          className="btn-icon text-blue-600 hover:text-blue-800 dark:text-blue-400 dark:hover:text-blue-300"
                          title="Edit"
                          aria-label="Edit entry"
                        >
                          <PencilIcon />
                        </button>
                      ) : null}
                      {!entry.generated && onDelete ? (
                        <button
                          type="button"
                          onClick={() => void onDelete(entry.id)}
                          disabled={deletingEntryId === entry.id}
                          className="btn-icon text-red-600 hover:text-red-800 dark:text-red-400 dark:hover:text-red-300"
                          title="Delete"
                          aria-label="Delete entry"
                        >
                          <TrashIcon />
                        </button>
                      ) : null}
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      <Pagination
        page={page}
        pageSize={pageSize}
        totalPages={totalPages}
        totalElements={totalElements}
        shownCount={entries.length}
        onPageChange={onPageChange}
      />
    </div>
  );
};

export default React.memo(GoalEntriesTable);
