import { useMemo, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { Duck } from '../../api/types';
import { Modal } from '../../components/Modal';
import { Notice } from '../../components/Notice';
import { DuckForm } from './DuckForm';
import type { DuckFormValues } from './duckSchema';
import { useReloadDuck, useUpdateDuck } from './useDucks';

interface EditDuckDialogProps {
  duck: Duck;
  onClose: () => void;
  onSaved: (duck: Duck) => void;
  /** The duck no longer exists (deleted elsewhere). */
  onGone: () => void;
}

function valuesOf(duck: Duck): DuckFormValues {
  return {
    color: duck.color,
    size: duck.size,
    unitPrice: duck.unitPrice.toFixed(2),
    quantity: String(duck.quantity),
  };
}

/**
 * Edits price and quantity with optimistic locking: the save carries the version the form was
 * loaded from, and if someone changed the duck meanwhile the user is asked to reload instead of
 * silently overwriting their change.
 */
export function EditDuckDialog({ duck: initial, onClose, onSaved, onGone }: EditDuckDialogProps) {
  const [duck, setDuck] = useState(initial);
  const [error, setError] = useState<ApiError | null>(null);
  const [stale, setStale] = useState(false);
  const update = useUpdateDuck();
  const reload = useReloadDuck();
  const defaultValues = useMemo(() => valuesOf(duck), [duck]);
  // Set synchronously in the click handler: the form locks in the same event, before the request
  // starts, so a double click or a keystroke can never slip in between.
  const inFlight = useRef(false);
  const [locked, setLocked] = useState(false);
  const busy = locked;
  const start = () => {
    if (inFlight.current) {
      return false;
    }
    inFlight.current = true;
    setLocked(true);
    return true;
  };
  const finish = () => {
    inFlight.current = false;
    setLocked(false);
  };

  const reloadLatest = () => {
    if (!start()) {
      return;
    }
    reload.mutate(duck.id, {
      onSettled: finish,
      onSuccess: (latest) => {
        setDuck(latest);
        setStale(false);
        setError(null);
      },
      onError: (e) => (e.code === 'DUCK_NOT_FOUND' ? onGone() : setError(e)),
    });
  };

  const staleNotice = stale ? (
    <Notice tone="error">
      <span>This duck was changed by someone else since you opened it. </span>
      <button type="button" className="link-button" onClick={reloadLatest} disabled={busy}>
        Reload the latest values
      </button>
    </Notice>
  ) : null;

  return (
    <Modal title={`Edit duck #${duck.id}`} onClose={onClose} busy={busy}>
      {/* Keyed by version: a reload builds a fresh form from the latest values in the same render that
          unlocks it, so nothing typed in between can be overwritten. */}
      <DuckForm
        key={duck.version}
        mode="edit"
        defaultValues={defaultValues}
        submitting={busy}
        error={error}
        notice={staleNotice}
        onCancel={onClose}
        onSubmit={({ unitPrice, quantity }) => {
          if (!start()) {
            return;
          }
          setError(null);
          setStale(false);
          update.mutate(
            { id: duck.id, version: duck.version, changes: { unitPrice, quantity } },
            {
              onSettled: finish,
              onSuccess: onSaved,
              onError: (e) => {
                if (e.code === 'STALE_VERSION') {
                  setStale(true);
                } else if (e.code === 'DUCK_NOT_FOUND') {
                  onGone();
                } else if (e.code === 'DUPLICATE_LOT') {
                  setError(new ApiError({
                    status: e.status,
                    code: e.code,
                    detail: e.message,
                    errors: [{
                      field: 'unitPrice',
                      message: `Another ${duck.color} ${duck.size} duck already has this price. Add to that duck instead.`,
                    }],
                  }));
                } else {
                  setError(e);
                }
              },
            },
          );
        }}
      />
    </Modal>
  );
}
