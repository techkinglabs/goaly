import React, { useCallback, useMemo, useState } from 'react';
import { Pencil, Trash2 } from 'lucide-react';
import { useActivityMappings } from '../../hooks/useActivityMappings';
import { useAsyncAction } from '../../hooks/useAsyncAction';
import { getErrorMessage } from '../../lib/http';
import type { ActivityMapping, ActivityMappingPayload, Goal } from '../../types';
import { formatDate, isValidISODate, todayISO } from '../../utils/date';
import { formatNumber } from '../../utils/format';
import { useConfirm } from '../ui/ConfirmProvider';
import DatePicker from '../DatePicker';
import EmptyState from '../ui/EmptyState';
import FieldError from '../ui/FieldError';
import { ErrorState, LoadingState } from '../ui/StatusStates';
import Switch from '../ui/Switch';
import { SpinnerIcon } from '../ui/icons';

interface ActivityConfigurationViewProps {
  goals: Goal[];
}

interface MappingForm {
  sourceGoalId: string;
  targetGoalId: string;
  coefficient: string;
  validFrom: string;
  enabled: boolean;
  applyToExisting: boolean;
  description: string;
}

const emptyForm = (goals: Goal[]): MappingForm => ({
  sourceGoalId: goals.length > 0 ? String(goals[0].id) : '',
  targetGoalId: goals.length > 1 ? String(goals[1].id) : '',
  coefficient: '',
  validFrom: todayISO(),
  enabled: true,
  applyToExisting: true,
  description: '',
});

function countsMessage(mapping: ActivityMapping): string | null {
  return mapping.generatedCount != null
    ? `${formatNumber(mapping.generatedCount)} generated`
    : null;
}

/**
 * Conversion rules between goals: entries of a source goal (e.g. Ice
 * Skating, in kcal) automatically also count toward a target goal (e.g.
 * Physical Activity, in steps) via a coefficient on the entry value.
 */
const ActivityConfigurationView: React.FC<ActivityConfigurationViewProps> = ({ goals }) => {
  const {
    mappings,
    isLoading,
    error,
    refetch,
    createMapping,
    updateMapping,
    deleteMapping,
    isCreating,
    isUpdating,
    deletingId,
  } = useActivityMappings();
  const confirm = useConfirm();
  const runAction = useAsyncAction();

  const [form, setForm] = useState<MappingForm>(() => emptyForm(goals));
  const [editingId, setEditingId] = useState<number | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [lastResult, setLastResult] = useState<string | null>(null);

  const goalById = useMemo(() => {
    const map = new Map<number, Goal>();
    for (const goal of goals) map.set(goal.id, goal);
    return map;
  }, [goals]);
  const goalName = useCallback(
    (id: number) => goalById.get(id)?.name ?? 'Unknown Goal',
    [goalById]
  );

  const setField = useCallback(
    <K extends keyof MappingForm>(field: K, value: MappingForm[K]) => {
      setForm((previous) => ({ ...previous, [field]: value }));
      setFormError(null);
    },
    []
  );

  const resetForm = useCallback(() => {
    setEditingId(null);
    setForm(emptyForm(goals));
    setFormError(null);
  }, [goals]);

  const startEdit = useCallback((mapping: ActivityMapping) => {
    setEditingId(mapping.id);
    setForm({
      sourceGoalId: String(mapping.sourceGoalId),
      targetGoalId: String(mapping.targetGoalId),
      coefficient: String(mapping.coefficient),
      validFrom: mapping.validFrom,
      enabled: mapping.enabled,
      applyToExisting: true,
      description: mapping.description ?? '',
    });
    setFormError(null);
    setLastResult(null);
  }, []);

  const handleSubmit = useCallback(
    async (event: React.FormEvent) => {
      event.preventDefault();
      const sourceGoalId = Number(form.sourceGoalId);
      const targetGoalId = Number(form.targetGoalId);
      const coefficient = Number(form.coefficient);

      if (!sourceGoalId || !targetGoalId) {
        setFormError('Select a source and a target goal.');
        return;
      }
      if (sourceGoalId === targetGoalId) {
        setFormError('Source and target goal must be different.');
        return;
      }
      if (!form.coefficient.trim() || !Number.isFinite(coefficient) || coefficient <= 0) {
        setFormError('Coefficient must be a number greater than 0.');
        return;
      }
      if (!isValidISODate(form.validFrom)) {
        setFormError('Enter a valid date.');
        return;
      }

      const payload: ActivityMappingPayload = {
        sourceGoalId,
        targetGoalId,
        coefficient,
        validFrom: form.validFrom,
        enabled: form.enabled,
        applyToExisting: form.applyToExisting,
        // Empty string clears the description; null would mean unchanged.
        description: form.description.trim(),
      };

      const saved = await runAction(
        () =>
          editingId != null
            ? updateMapping({ id: editingId, payload })
            : createMapping(payload),
        {
          errorMessage: editingId != null ? 'Failed to update mapping' : 'Failed to create mapping',
          successMessage: editingId != null ? 'Mapping updated' : 'Mapping created',
        }
      );
      if (saved) {
        setLastResult(countsMessage(saved));
        resetForm();
      }
    },
    [form, editingId, runAction, createMapping, updateMapping, resetForm]
  );

  const handleToggle = useCallback(
    async (mapping: ActivityMapping) => {
      const enabling = !mapping.enabled;
      const saved = await runAction(
        () =>
          updateMapping({
            id: mapping.id,
            payload: {
              sourceGoalId: mapping.sourceGoalId,
              targetGoalId: mapping.targetGoalId,
                      coefficient: mapping.coefficient,
              validFrom: mapping.validFrom,
              enabled: enabling,
              // Enabling backfills existing entries; disabling just stops.
              applyToExisting: enabling,
              description: mapping.description ?? null,
            },
          }),
        { errorMessage: 'Failed to update mapping' }
      );
      if (saved) setLastResult(countsMessage(saved));
    },
    [runAction, updateMapping]
  );

  const handleDelete = useCallback(
    async (mapping: ActivityMapping) => {
      const confirmed = await confirm({
        title: 'Delete mapping',
        message: `Delete the mapping ${goalName(mapping.sourceGoalId)} → ${goalName(mapping.targetGoalId)}? Generated entries in ${goalName(mapping.targetGoalId)} will be removed.`,
        confirmLabel: 'Delete',
        destructive: true,
      });
      if (!confirmed) return;
      if (editingId === mapping.id) resetForm();
      await runAction(() => deleteMapping(mapping.id), {
        errorMessage: 'Failed to delete mapping',
        successMessage: 'Mapping deleted',
      });
    },
    [confirm, goalName, editingId, resetForm, runAction, deleteMapping]
  );

  const isMutating = isCreating || isUpdating;
  const sameGoal =
    form.sourceGoalId !== '' && form.sourceGoalId === form.targetGoalId;

  return (
    <div>
      <h2 className="mb-2 text-xl font-semibold">Activity Configuration</h2>
      <p className="mb-6 text-sm text-[var(--text-muted)]">
        Entries of a source goal automatically also count toward a target goal:
        the entry value, in the source goal's unit, is multiplied by the
        coefficient. For example, 1 kcal of ice skating = 20 steps in Physical
        Activity.
      </p>
      <p className="mb-6 text-sm text-[var(--text-muted)]">
        Disabling a mapping stops new entries from counting, but existing
        generated entries stay and keep syncing with their source entries.
        Enabling a mapping backfills existing source entries that do not
        count yet (entries that opted out stay out).
      </p>

      <form onSubmit={handleSubmit} className="card mb-6 p-4" noValidate>
        <h3 className="mb-4 text-lg font-medium text-[var(--text-primary)]">
          {editingId != null ? 'Edit mapping' : 'Add mapping'}
        </h3>

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label className="form-label" htmlFor="mapping-source-goal">
              Source goal *
            </label>
            <select
              id="mapping-source-goal"
              value={form.sourceGoalId}
              onChange={(event) => setField('sourceGoalId', event.target.value)}
              className="form-input"
            >
              <option value="">Select a goal</option>
              {goals.map((goal) => (
                <option key={goal.id} value={goal.id}>
                  {goal.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="form-label" htmlFor="mapping-target-goal">
              Counts toward *
            </label>
            <select
              id="mapping-target-goal"
              value={form.targetGoalId}
              onChange={(event) => setField('targetGoalId', event.target.value)}
              className="form-input"
              aria-invalid={sameGoal}
            >
              <option value="">Select a goal</option>
              {goals.map((goal) => (
                <option key={goal.id} value={goal.id}>
                  {goal.name}
                </option>
              ))}
            </select>
            {sameGoal ? (
              <FieldError message="Source and target goal must be different." />
            ) : null}
          </div>

          <div>
            <label className="form-label" htmlFor="mapping-coefficient">
              Coefficient *
            </label>
            <input
              id="mapping-coefficient"
              type="number"
              step="any"
              min="0"
              value={form.coefficient}
              onChange={(event) => setField('coefficient', event.target.value)}
              className="form-input"
              placeholder="e.g. 20"
            />
            <p className="mt-1 text-xs text-[var(--text-muted)]">
              Target units per one source unit (e.g. steps per kcal).
            </p>
          </div>

          <div>
            <label className="form-label" htmlFor="mapping-valid-from">
              Valid from *
            </label>
            <DatePicker
              id="mapping-valid-from"
              value={form.validFrom}
              onChange={(value) => setField('validFrom', value)}
              className="mb-0"
            />
          </div>

          <div className="sm:col-span-2">
            <label className="form-label" htmlFor="mapping-description">
              Description
            </label>
            <textarea
              id="mapping-description"
              value={form.description}
              onChange={(event) => setField('description', event.target.value)}
              className="form-input"
              rows={2}
              maxLength={1000}
              placeholder="How did you derive the coefficient? e.g. walking ~65 kcal/km and 1 km ~1 300 steps, so ~20 steps/kcal"
            />
          </div>

          <div className="flex flex-col justify-end gap-2 pb-1">
            <Switch
              checked={form.enabled}
              onChange={() => setField('enabled', !form.enabled)}
              label="Enabled"
            />
            <label className="inline-flex cursor-pointer items-center gap-2 text-sm text-[var(--text-secondary)]">
              <input
                type="checkbox"
                checked={form.applyToExisting}
                onChange={(event) => setField('applyToExisting', event.target.checked)}
              />
              Apply to existing entries
            </label>
          </div>
        </div>

        <FieldError message={formError ?? undefined} />
        {lastResult ? (
          <p className="mt-2 text-sm text-[var(--text-secondary)]" role="status">
            {lastResult}
          </p>
        ) : null}

        <div className="mt-4 flex justify-end gap-3">
          {editingId != null ? (
            <button
              type="button"
              className="btn btn-secondary"
              onClick={resetForm}
              disabled={isMutating}
            >
              Cancel
            </button>
          ) : null}
          <button
            type="submit"
            className="btn btn-primary"
            disabled={isMutating || goals.length < 2 || sameGoal}
          >
            {isMutating ? (
              <span className="flex items-center justify-center gap-2">
                <SpinnerIcon className="h-4 w-4" />
                Saving…
              </span>
            ) : editingId != null ? (
              'Update mapping'
            ) : (
              'Add mapping'
            )}
          </button>
        </div>
        {goals.length < 2 ? (
          <p className="mt-2 text-sm text-[var(--text-muted)]">
            Create at least two goals before adding a mapping.
          </p>
        ) : null}
      </form>

      {error ? (
        <ErrorState
          message={`Could not load mappings: ${getErrorMessage(error)}`}
          onRetry={() => void refetch()}
        />
      ) : isLoading ? (
        <LoadingState message="Loading mappings…" />
      ) : mappings.length === 0 ? (
        <EmptyState
          title="No activity mappings yet"
          description="Add a mapping above so entries of one goal also count toward another."
        />
      ) : (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th scope="col">Mapping</th>
                <th scope="col">Conversion</th>
                <th scope="col">Valid from</th>
                <th scope="col">Enabled</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {mappings.map((mapping) => {
                const counts = countsMessage(mapping);
                return (
                  <tr
                    key={mapping.id}
                    className={deletingId === mapping.id ? 'opacity-50' : undefined}
                  >
                    <td>
                      {goalName(mapping.sourceGoalId)} → {goalName(mapping.targetGoalId)}
                      {counts ? (
                        <div className="text-xs text-[var(--text-muted)]">{counts}</div>
                      ) : null}
                      {mapping.description ? (
                        <div className="mt-1 max-w-md whitespace-pre-wrap text-xs text-[var(--text-muted)]">
                          {mapping.description}
                        </div>
                      ) : null}
                    </td>
                    <td className="whitespace-nowrap">
                      1 {goalById.get(mapping.sourceGoalId)?.unit ?? 'unit'} ={' '}
                      {formatNumber(mapping.coefficient)}{' '}
                      {goalById.get(mapping.targetGoalId)?.unit ?? 'units'}
                    </td>
                    <td className="whitespace-nowrap">{formatDate(mapping.validFrom)}</td>
                    <td>
                      <Switch
                        checked={mapping.enabled}
                        onChange={() => void handleToggle(mapping)}
                        label={mapping.enabled ? 'On' : 'Off'}
                      />
                    </td>
                    <td className="whitespace-nowrap text-sm font-medium">
                      <button
                        type="button"
                        onClick={() => startEdit(mapping)}
                        aria-label={`Edit mapping ${goalName(mapping.sourceGoalId)} to ${goalName(mapping.targetGoalId)}`}
                        title="Edit"
                        className="btn-icon mr-3 text-indigo-600 hover:text-indigo-900 dark:text-indigo-400 dark:hover:text-indigo-300"
                      >
                        <Pencil size={18} />
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleDelete(mapping)}
                        disabled={deletingId === mapping.id}
                        aria-label={`Delete mapping ${goalName(mapping.sourceGoalId)} to ${goalName(mapping.targetGoalId)}`}
                        title="Delete"
                        className="btn-icon text-red-600 hover:text-red-900 dark:text-red-400 dark:hover:text-red-300"
                      >
                        <Trash2 size={18} />
                      </button>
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

export default ActivityConfigurationView;
