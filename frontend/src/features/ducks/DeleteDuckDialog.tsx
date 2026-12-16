import type { Duck } from '../../api/types';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { formatCount, formatUsd } from '../../lib/format';
import { useDeleteDuck } from './useDucks';

interface DeleteDuckDialogProps {
  duck: Duck;
  onClose: () => void;
  onDeleted: (duck: Duck) => void;
}

/** Confirms, then deletes logically. A duck already deleted elsewhere counts as deleted. */
export function DeleteDuckDialog({ duck, onClose, onDeleted }: DeleteDuckDialogProps) {
  const remove = useDeleteDuck();
  const error = remove.error && remove.error.code !== 'DUCK_NOT_FOUND' ? remove.error.message : null;

  return (
    <ConfirmDialog
      title="Delete duck?"
      destructive
      confirmLabel="Delete"
      busy={remove.isPending}
      error={error}
      onCancel={onClose}
      onConfirm={() =>
        remove.mutate(duck.id, {
          onSuccess: () => onDeleted(duck),
          onError: (e) => {
            if (e.code === 'DUCK_NOT_FOUND') {
              onDeleted(duck);
            }
          },
        })
      }
      message={
        <p>
          Delete duck #{duck.id}: {duck.color} {duck.size} at {formatUsd(duck.unitPrice)}, {formatCount(duck.quantity)} in
          stock? It will no longer appear in the warehouse.
        </p>
      }
    />
  );
}
