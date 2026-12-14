import React, { useCallback, useState } from 'react';
import type { Goal, GoalPayload, GoalPeriod, GoalPriority } from '../types';
import { PREDEFINED_UNITS, GOAL_PERIODS, GOAL_PRIORITIES, GOAL_PRIORITY_LABELS } from '../types';
import { goalFormSchema, validate, type GoalFormValues } from '../validation/schemas';
import FieldError from './ui/FieldError';
import TagPicker from './TagPicker';
import { SpinnerIcon } from './ui/icons';

export type GoalFormMode = 'create' | 'edit';

interface GoalFormProps {
  mode: GoalFormMode;
  /** Required for `mode='edit'`; seeds the initial values. */
  goal?: Goal;
  onSubmit: (payload: GoalPayload) => void | Promise<void>;
  onCancel?: () => void;
  isSubmitting?: boolean;
}

function buildInitialValues(goal?: Goal): GoalFormValues {
  if (!goal) {
    return {
      name: '',
      unit: '',
      customUnit: '',
      isCustomUnit: false,
      active: true,
      description: '',
      priority: 'MEDIUM',
      targetValue: '',
      period: 'WEEK' as GoalPeriod,
    };
  }

  const isPredefined = (PREDEFINED_UNITS as readonly string[]).includes(goal.unit);
  return {
    name: goal.name,
    unit: isPredefined ? goal.unit : '',
    customUnit: isPredefined ? '' : goal.unit,
    isCustomUnit: !isPredefined,
    // Seed from the stored manual switch: goal.active is derived and is
    // false for a paused goal, which would archive it on save.
    active: goal.manualActive ?? goal.active,
    description: goal.description ?? '',
    // Seed from the stored priority so saving an edit without touching
    // the selector sends the same value back instead of resetting it.
    priority: goal.priority ?? 'MEDIUM',
    targetValue: '',
    period: 'WEEK' as GoalPeriod,
  };
}

/**
 * One form for both creating and editing a goal (previously two ~80% identical
 * components). Validation happens on submit via zod, so an empty numeric field
 * is a validation error rather than a silent `Number('') === 0`.
 */
const GoalForm: React.FC<GoalFormProps> = ({
  mode,
  goal,
  onSubmit,
  onCancel,
  isSubmitting = false,
}) => {
  // Remount-on-goal-change is handled by the caller via `key`, so deriving the
  // initial state once here is correct and avoids a sync effect.
  const [values, setValues] = useState<GoalFormValues>(() => buildInitialValues(goal));
  // Seeded from the goal's current tags, so saving an edit without
  // touching the picker sends the same set back instead of wiping it.
  const [selectedTagIds, setSelectedTagIds] = useState<number[]>(
    () => goal?.tags?.map((tag) => tag.id) ?? []
  );
  const [errors, setErrors] = useState<Record<string, string>>({});

  const setField = useCallback(
    <K extends keyof GoalFormValues>(field: K, value: GoalFormValues[K]) => {
      setValues((previous) => ({ ...previous, [field]: value }));
      setErrors((previous) => {
        if (!previous[field as string]) return previous;
        const next = { ...previous };
        delete next[field as string];
        return next;
      });
    },
    []
  );

  const handleUnitChange = useCallback(
    (event: React.ChangeEvent<HTMLSelectElement>) => {
      const selected = event.target.value;
      if (selected === 'custom') {
        setValues((previous) => ({ ...previous, isCustomUnit: true, unit: '' }));
      } else {
        setValues((previous) => ({ ...previous, isCustomUnit: false, unit: selected }));
      }
      setErrors((previous) => ({ ...previous, unit: '', customUnit: '' }));
    },
    []
  );

  const handleSubmit = useCallback(
    async (event: React.FormEvent) => {
      event.preventDefault();
      const result = validate(goalFormSchema(mode), values);

      if (!result.success) {
        setErrors(result.fieldErrors);
        return;
      }

      setErrors({});
      await onSubmit({
        name: result.data.name,
        unit: result.data.unit,
        active: result.data.active,
        description: result.data.description,
        priority: result.data.priority,
        initialTargetValue: result.data.initialTargetValue,
        initialPeriod: result.data.initialPeriod,
        tagIds: selectedTagIds,
      });

      if (mode === 'create') {
        setValues(buildInitialValues());
        setSelectedTagIds([]);
      }
    },
    [values, onSubmit, mode, selectedTagIds]
  );

  const submitLabel = mode === 'create' ? 'Create Goal' : 'Update Goal';
  const unitSelectValue = values.isCustomUnit ? 'custom' : values.unit;

  return (
    <form onSubmit={handleSubmit} className="w-full" noValidate>
      <div className="mb-4">
        <label className="form-label" htmlFor="goal-name">
          Name *
        </label>
        <input
          id="goal-name"
          type="text"
          value={values.name}
          onChange={(event) => setField('name', event.target.value)}
          className="form-input"
          aria-invalid={Boolean(errors.name)}
          aria-describedby={errors.name ? 'goal-name-error' : undefined}
        />
        <FieldError id="goal-name-error" message={errors.name} />
      </div>

      <div className="mb-4">
        <label className="form-label" htmlFor="goal-unit">
          Unit *
        </label>
        <select
          id="goal-unit"
          value={unitSelectValue}
          onChange={handleUnitChange}
          className="form-input"
          aria-invalid={Boolean(errors.unit)}
          aria-describedby={errors.unit ? 'goal-unit-error' : undefined}
        >
          <option value="">Select a unit</option>
          {PREDEFINED_UNITS.map((unit) => (
            <option key={unit} value={unit}>
              {unit}
            </option>
          ))}
          <option value="custom">Custom…</option>
        </select>
        <FieldError id="goal-unit-error" message={errors.unit} />

        {values.isCustomUnit ? (
          <>
            <input
              type="text"
              value={values.customUnit}
              onChange={(event) => setField('customUnit', event.target.value)}
              placeholder="Enter custom unit"
              className="form-input mt-2"
              aria-label="Custom unit"
              aria-invalid={Boolean(errors.customUnit)}
              aria-describedby={errors.customUnit ? 'goal-custom-unit-error' : undefined}
            />
            <FieldError id="goal-custom-unit-error" message={errors.customUnit} />
          </>
        ) : null}
      </div>

      {mode === 'create' ? (
        <>
          <div className="mb-4">
            <label className="form-label" htmlFor="goal-target-value">
              Target Value *
            </label>
            <input
              id="goal-target-value"
              type="number"
              step="0.01"
              min="0"
              value={values.targetValue}
              onChange={(event) => setField('targetValue', event.target.value)}
              className="form-input"
              placeholder="e.g. 5"
              aria-invalid={Boolean(errors.targetValue)}
              aria-describedby={errors.targetValue ? 'goal-target-value-error' : undefined}
            />
            <FieldError id="goal-target-value-error" message={errors.targetValue} />
          </div>

          <div className="mb-4">
            <label className="form-label" htmlFor="goal-period">
              Period *
            </label>
            <select
              id="goal-period"
              value={values.period}
              onChange={(event) => setField('period', event.target.value as GoalPeriod)}
              className="form-input"
            >
              {GOAL_PERIODS.map((period) => (
                <option key={period} value={period}>
                  {period}
                </option>
              ))}
            </select>
          </div>
        </>
      ) : null}

      <div className="mb-4">
        <label className="form-label" htmlFor="goal-priority">
          Priority
        </label>
        <select
          id="goal-priority"
          value={values.priority}
          onChange={(event) => setField('priority', event.target.value as GoalPriority)}
          className="form-input"
        >
          {GOAL_PRIORITIES.map((priority) => (
            <option key={priority} value={priority}>
              {GOAL_PRIORITY_LABELS[priority]}
            </option>
          ))}
        </select>
        <p className="mt-1 text-xs text-[var(--text-muted)]">
          The goal list sorts High first, then Medium, then Low.
        </p>
      </div>

      <div className="mb-4">
        <span className="form-label">Tags</span>
        <TagPicker selectedTagIds={selectedTagIds} onChange={setSelectedTagIds} />
        <p className="mt-1 text-xs text-[var(--text-muted)]">
          A goal can have several tags at once, e.g. Health and Outdoor.
        </p>
      </div>

      <div className="mb-4">
        <label className="flex items-center">
          <input
            type="checkbox"
            checked={values.active}
            onChange={(event) => setField('active', event.target.checked)}
            className="mr-2 rounded accent-[var(--accent)] focus:ring-2 focus:ring-[var(--accent)]"
          />
          <span className="text-sm text-[var(--text-secondary)]">Active Goal</span>
        </label>
        <p className="mt-1 text-xs text-[var(--text-muted)]">
          Manual switch: unchecking archives the goal. A goal also shows as inactive while its
          target is paused or ended (Valid To in the past), even when this stays checked.
        </p>
      </div>

      <div className="mb-4">
        <label className="form-label" htmlFor="goal-description">
          Description
        </label>
        <textarea
          id="goal-description"
          value={values.description}
          onChange={(event) => setField('description', event.target.value)}
          className="form-input"
          rows={3}
        />
      </div>

      <FieldError message={errors._form} />

      <div className={mode === 'edit' ? 'flex justify-end gap-3' : ''}>
        {onCancel ? (
          <button
            type="button"
            onClick={onCancel}
            className="btn btn-secondary"
            disabled={isSubmitting}
          >
            Cancel
          </button>
        ) : null}
        <button
          type="submit"
          className={mode === 'edit' ? 'btn btn-primary' : 'btn btn-primary w-full'}
          disabled={isSubmitting}
        >
          {isSubmitting ? (
            <span className="flex items-center justify-center gap-2">
              <SpinnerIcon className="h-4 w-4" />
              Saving…
            </span>
          ) : (
            submitLabel
          )}
        </button>
      </div>
    </form>
  );
};

export default GoalForm;
