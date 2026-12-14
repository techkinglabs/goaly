/**
 * Form validation. Form state is always `string` (what the DOM gives us);
 * these schemas parse + validate on submit and emit typed domain payloads.
 *
 * This is what prevents the `Number('') === 0` family of bugs: an empty
 * numeric field fails validation instead of silently becoming 0 (which
 * previously produced targetValue=0 and division by zero downstream).
 */
import { z } from 'zod';
import { GOAL_PERIODS, GOAL_PRIORITIES, TARGET_PERIODS, type GoalPeriod, type GoalPriority } from '../types';
import { isValidISODate } from '../utils/date';

/**
 * True when the numeric string's value needs at most `max` decimal
 * places. Semantic, not textual: trailing zeros don't count
 * ("1.2300" is 2dp), and exponent notation is honoured ("1.234e2" is
 * 123.4, "1000e-3" is 1). Unparseable input returns true so the
 * "must be a number" check reports that problem instead.
 */
export function hasAtMostDecimalPlaces(value: string, max: number): boolean {
  const match = /^[+-]?(?:(\d+)(?:\.(\d*))?|\.(\d+))(?:[eE]([+-]?\d+))?$/.exec(value.trim());
  if (!match) return true;
  const [, intPart = '', fracPart = '', fracOnly = '', exponentPart] = match;
  const fraction = fracOnly || fracPart;
  // value = digits × 10^scale, with trailing zeros stripped from digits.
  let digits = (intPart + fraction).replace(/^0+/, '');
  if (digits === '') return true; // zero
  let scale = (exponentPart ? Number(exponentPart) : 0) - fraction.length;
  const trimmed = digits.replace(/0+$/, '');
  scale += digits.length - trimmed.length;
  digits = trimmed;
  const decimalPlaces = Math.max(0, -scale);
  return decimalPlaces <= max;
}

/** Required numeric string -> number. Rejects '', whitespace and non-numerics. */
function numericString(options: {
  fieldLabel: string;
  min?: number;
  minInclusive?: boolean;
  integer?: boolean;
  maxDecimalPlaces?: number;
}) {
  const { fieldLabel, min, minInclusive = true, integer = false, maxDecimalPlaces } = options;

  return z
    .string()
    .trim()
    .min(1, `${fieldLabel} is required`)
    .refine((value) => Number.isFinite(Number(value)), `${fieldLabel} must be a number`)
    .refine(
      (value) => maxDecimalPlaces === undefined || hasAtMostDecimalPlaces(value, maxDecimalPlaces),
      `${fieldLabel} must have at most ${maxDecimalPlaces} decimal places`
    )
    .transform((value) => Number(value))
    .superRefine((value, ctx) => {
      if (integer && !Number.isInteger(value)) {
        ctx.addIssue({ code: 'custom', message: `${fieldLabel} must be a whole number` });
      }
      if (min !== undefined) {
        const ok = minInclusive ? value >= min : value > min;
        if (!ok) {
          ctx.addIssue({
            code: 'custom',
            message: minInclusive
              ? `${fieldLabel} must be at least ${min}`
              : `${fieldLabel} must be greater than ${min}`,
          });
        }
      }
    });
}

/** Optional numeric string -> number | undefined. '' means "not provided". */
function optionalNumericString(options: {
  fieldLabel: string;
  min?: number;
  maxDecimalPlaces?: number;
}) {
  const { fieldLabel, min = 0, maxDecimalPlaces } = options;

  return z
    .string()
    .trim()
    .refine(
      (value) =>
        value === '' ||
        maxDecimalPlaces === undefined ||
        hasAtMostDecimalPlaces(value, maxDecimalPlaces),
      `${fieldLabel} must have at most ${maxDecimalPlaces} decimal places`
    )
    .transform((value) => (value === '' ? undefined : Number(value)))
    .superRefine((value, ctx) => {
      if (value === undefined) return;
      if (!Number.isFinite(value)) {
        ctx.addIssue({ code: 'custom', message: `${fieldLabel} must be a number` });
        return;
      }
      if (value < min) {
        ctx.addIssue({ code: 'custom', message: `${fieldLabel} must be at least ${min}` });
      }
    });
}

const isoDateString = z
  .string()
  .trim()
  .min(1, 'Date is required')
  .refine(isValidISODate, 'Enter a valid date');

const optionalIsoDateString = z
  .string()
  .trim()
  .transform((value) => (value === '' ? null : value))
  .refine((value) => value === null || isValidISODate(value), 'Enter a valid date');

/** Raw goal form state — every field is a string/boolean, never `number | ''`. */
export interface GoalFormValues {
  name: string;
  unit: string;
  customUnit: string;
  isCustomUnit: boolean;
  active: boolean;
  description: string;
  priority: GoalPriority;
  targetValue: string;
  period: GoalPeriod;
}

export function goalFormSchema(mode: 'create' | 'edit') {
  return z
  .object({
    name: z.string().trim().min(1, 'Name is required').max(255, 'Name is too long'),
    unit: z.string(),
    customUnit: z.string(),
    isCustomUnit: z.boolean(),
    active: z.boolean(),
    description: z.string().trim(),
    priority: z.enum(GOAL_PRIORITIES),
    // A new goal requires an initial target; editing never touches it.
    // Targets are stored at 2 decimal places, so reject finer input
    // instead of silently rounding it.
    targetValue:
      mode === 'create'
        ? numericString({
            fieldLabel: 'Target value',
            min: 0,
            minInclusive: false,
            maxDecimalPlaces: 2,
          })
        : optionalNumericString({ fieldLabel: 'Target value', maxDecimalPlaces: 2 }),
    period: z.enum(GOAL_PERIODS).optional(),
  })
  .transform((values, ctx) => {
    const resolvedUnit = (values.isCustomUnit ? values.customUnit : values.unit).trim();
    if (!resolvedUnit) {
      ctx.addIssue({
        code: 'custom',
        message: 'Unit is required',
        path: [values.isCustomUnit ? 'customUnit' : 'unit'],
      });
    }
    return {
      name: values.name,
      unit: resolvedUnit,
      active: values.active,
      description: values.description,
      priority: values.priority,
      initialTargetValue: values.targetValue,
      initialPeriod: values.period,
    };
  });
}

export type GoalFormOutput = z.output<ReturnType<typeof goalFormSchema>>;

/** Raw daily-entry form state. */
export interface DailyEntryFormValues {
  goalId: string;
  entryDate: string;
  actualValue: string;
  note: string;
}

export const dailyEntryFormSchema = z.object({
  goalId: numericString({ fieldLabel: 'Goal', min: 0, minInclusive: false, integer: true }),
  entryDate: isoDateString,
  actualValue: numericString({ fieldLabel: 'Actual value', min: 0 }),
  note: z
    .string()
    .trim()
    .transform((value) => (value === '' ? null : value)),
});

export type DailyEntryFormOutput = z.output<typeof dailyEntryFormSchema>;

/** Inline entry row (goal is implied by context). */
export const inlineEntrySchema = z.object({
  entryDate: isoDateString,
  actualValue: numericString({ fieldLabel: 'Value', min: 0 }),
  note: z
    .string()
    .trim()
    .transform((value) => (value === '' ? null : value)),
});

export type InlineEntryOutput = z.output<typeof inlineEntrySchema>;

/** Target-history row. */
export const targetHistorySchema = z
  .object({
    validFrom: isoDateString,
    validTo: optionalIsoDateString,
    targetValue: numericString({
      fieldLabel: 'Target value',
      min: 0,
      minInclusive: false,
      maxDecimalPlaces: 2,
    }),
    period: z.enum(TARGET_PERIODS),
    relinkPrevious: z.boolean().default(true),
  })
  .superRefine((values, ctx) => {
    if (values.validTo && values.validTo < values.validFrom) {
      ctx.addIssue({
        code: 'custom',
        message: '"Valid to" must not be before "valid from"',
        path: ['validTo'],
      });
    }
  });

export type TargetHistoryOutput = z.output<typeof targetHistorySchema>;

/** Flattens a ZodError into `{ field: firstMessage }` for inline display. */
export function toFieldErrors(error: z.ZodError): Record<string, string> {
  const result: Record<string, string> = {};
  for (const issue of error.issues) {
    const key = issue.path.length > 0 ? issue.path.join('.') : '_form';
    if (!result[key]) result[key] = issue.message;
  }
  return result;
}

export type ParseResult<T> =
  | { success: true; data: T }
  | { success: false; fieldErrors: Record<string, string> };

/** Schema-agnostic validate helper returning field errors instead of throwing. */
export function validate<S extends z.ZodType>(
  schema: S,
  values: unknown
): ParseResult<z.output<S>> {
  const result = schema.safeParse(values);
  if (result.success) return { success: true, data: result.data };
  return { success: false, fieldErrors: toFieldErrors(result.error) };
}
