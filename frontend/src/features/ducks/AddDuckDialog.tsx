import { useMemo, useRef, useState } from 'react';
import { ApiError } from '../../api/client';
import type { Duck } from '../../api/types';
import { Modal } from '../../components/Modal';
import { newUuid } from '../../lib/uuid';
import { DuckForm } from './DuckForm';
import type { DuckFormValues } from './duckSchema';
import { useAddDuck } from './useDucks';

interface AddDuckDialogProps {
  onClose: () => void;
  onAdded: (duck: Duck) => void;
}

const EMPTY: DuckFormValues = { color: '', size: '', unitPrice: '', quantity: '' };

/**
 * Adds ducks. One Idempotency-Key per opening of the dialog: a double click or a retry after a lost
 * response sends the same key, so the server adds the ducks once.
 */
export function AddDuckDialog({ onClose, onAdded }: AddDuckDialogProps) {
  const [idempotencyKey, setIdempotencyKey] = useState(newUuid);
  const [error, setError] = useState<ApiError | null>(null);
  const add = useAddDuck();
  const defaultValues = useMemo(() => EMPTY, []);
  // Locks synchronously on submit, so a double click sends one request (the shared key would make a
  // second one harmless anyway).
  const inFlight = useRef(false);
  const [locked, setLocked] = useState(false);

  return (
    <Modal title="Add duck" onClose={onClose} busy={locked}>
      <DuckForm
        mode="add"
        defaultValues={defaultValues}
        submitting={locked}
        error={error}
        onCancel={onClose}
        onSubmit={(duck) => {
          if (inFlight.current) {
            return;
          }
          inFlight.current = true;
          setLocked(true);
          setError(null);
          add.mutate(
            { duck, idempotencyKey },
            {
              onSettled: () => {
                inFlight.current = false;
                setLocked(false);
              },
              onSuccess: onAdded,
              onError: (e) => {
                if (e.code === 'IDEMPOTENCY_KEY_REUSED') {
                  // An earlier attempt from this dialog already succeeded with other values.
                  setIdempotencyKey(newUuid());
                }
                setError(describeAddError(e));
              },
            },
          );
        }}
      />
    </Modal>
  );
}

function describeAddError(e: ApiError): ApiError {
  switch (e.code) {
    case 'QUANTITY_LIMIT':
      return new ApiError({
        status: e.status,
        code: e.code,
        detail: e.message,
        errors: [{ field: 'quantity', message: 'This would take the stock past the maximum of 2,147,483,647' }],
      });
    case 'IDEMPOTENCY_KEY_REUSED':
      return new ApiError({
        status: e.status,
        code: e.code,
        detail: 'Your earlier attempt was already saved. Check the list before adding again, or press Add duck to add these values as well.',
      });
    default:
      return e;
  }
}
