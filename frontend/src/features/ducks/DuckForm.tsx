import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useId, type ReactNode } from 'react';
import { useForm, type FieldPath } from 'react-hook-form';
import { ApiError } from '../../api/client';
import { COLORS, SIZES } from '../../api/types';
import { Notice } from '../../components/Notice';
import { addDuckSchema, editDuckSchema, toValidDuck, type DuckFormValues, type ValidDuck } from './duckSchema';

export type DuckFormMode = 'add' | 'edit';

interface DuckFormProps {
  mode: DuckFormMode;
  defaultValues: DuckFormValues;
  submitting: boolean;
  /** The last API error; its field errors are shown under the matching inputs. */
  error: ApiError | null;
  /** Shown above the buttons, e.g. a "this duck changed" prompt. */
  notice?: ReactNode;
  onSubmit: (duck: ValidDuck) => void;
  onCancel: () => void;
}

const FIELDS: ReadonlyArray<FieldPath<DuckFormValues>> = ['color', 'size', 'unitPrice', 'quantity'];

/**
 * The one form for adding and editing a duck. In edit mode color and size are shown but locked,
 * because the brief makes them read-only.
 */
export function DuckForm({ mode, defaultValues, submitting, error, notice, onSubmit, onCancel }: DuckFormProps) {
  const id = useId();
  const locked = mode === 'edit';
  const {
    register,
    handleSubmit,
    setError,
    reset,
    formState: { errors },
  } = useForm<DuckFormValues>({
    defaultValues,
    resolver: zodResolver(locked ? editDuckSchema : addDuckSchema) as never,
    mode: 'onTouched',
  });

  // New values from the server (e.g. after reloading a changed duck) replace what is in the form.
  useEffect(() => {
    reset(defaultValues);
  }, [defaultValues, reset]);

  // Server-side field errors go under the inputs they belong to.
  useEffect(() => {
    error?.fieldErrors.forEach(({ field, message }) => {
      if ((FIELDS as readonly string[]).includes(field)) {
        setError(field as FieldPath<DuckFormValues>, { type: 'server', message });
      }
    });
  }, [error, setError]);

  const unmatched = error?.fieldErrors.filter(({ field }) => !(FIELDS as readonly string[]).includes(field)) ?? [];
  const formLevelError = error && (error.fieldErrors.length === 0 || unmatched.length > 0) ? error : null;

  const fieldId = (name: string) => `${id}-${name}`;
  const errorId = (name: string) => `${id}-${name}-error`;
  const describe = (name: keyof DuckFormValues) =>
    errors[name] ? { 'aria-invalid': true as const, 'aria-describedby': errorId(name) } : {};

  return (
    <form className="duck-form" noValidate onSubmit={handleSubmit((values) => onSubmit(toValidDuck(values)))}>
      {/* Locked while saving or reloading, so nothing typed can be overwritten or sent half-way. */}
      <fieldset className="form-grid" disabled={submitting}>
        <div className="field">
          <label htmlFor={fieldId('color')}>Color</label>
          {locked ? (
            <input id={fieldId('color')} value={defaultValues.color} readOnly aria-readonly="true" className="locked" />
          ) : (
            <select id={fieldId('color')} {...register('color')} {...describe('color')}>
              <option value="">Choose…</option>
              {COLORS.map((color) => (
                <option key={color} value={color}>
                  {color}
                </option>
              ))}
            </select>
          )}
          <FieldMessage id={errorId('color')} message={errors.color?.message} />
        </div>

        <div className="field">
          <label htmlFor={fieldId('size')}>Size</label>
          {locked ? (
            <input id={fieldId('size')} value={defaultValues.size} readOnly aria-readonly="true" className="locked" />
          ) : (
            <select id={fieldId('size')} {...register('size')} {...describe('size')}>
              <option value="">Choose…</option>
              {SIZES.map((size) => (
                <option key={size} value={size}>
                  {size}
                </option>
              ))}
            </select>
          )}
          <FieldMessage id={errorId('size')} message={errors.size?.message} />
        </div>

        <div className="field">
          <label htmlFor={fieldId('unitPrice')}>Unit price (USD)</label>
          <input
            id={fieldId('unitPrice')}
            inputMode="decimal"
            autoComplete="off"
            placeholder="e.g. 12.50"
            {...register('unitPrice')}
            {...describe('unitPrice')}
          />
          <FieldMessage id={errorId('unitPrice')} message={errors.unitPrice?.message} />
        </div>

        <div className="field">
          <label htmlFor={fieldId('quantity')}>{locked ? 'Quantity in stock' : 'Quantity to add'}</label>
          <input
            id={fieldId('quantity')}
            inputMode="numeric"
            autoComplete="off"
            placeholder="e.g. 100"
            {...register('quantity')}
            {...describe('quantity')}
          />
          <FieldMessage id={errorId('quantity')} message={errors.quantity?.message} />
        </div>
      </fieldset>

      {locked && <p className="hint">Color and size cannot be changed.</p>}
      {!locked && (
        <p className="hint">Adding a duck with the same color, size and price adds to the existing quantity.</p>
      )}
      {formLevelError && <Notice tone="error">{formLevelError.message}</Notice>}
      {notice}

      <div className="modal-actions">
        <button type="button" className="button" onClick={onCancel} disabled={submitting}>
          Cancel
        </button>
        <button type="submit" className="button button-primary" disabled={submitting}>
          {submitting ? 'Saving…' : locked ? 'Save changes' : 'Add duck'}
        </button>
      </div>
    </form>
  );
}

function FieldMessage({ id, message }: { id: string; message: string | undefined }) {
  return message ? (
    <p className="field-error" id={id}>
      {message}
    </p>
  ) : null;
}
