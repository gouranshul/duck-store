import { useEffect, useState } from 'react';
import type { Duck, SortDirection } from '../../api/types';
import { Notice } from '../../components/Notice';
import { Pagination } from '../../components/Pagination';
import { formatCount, formatUsd } from '../../lib/format';
import { AddDuckDialog } from './AddDuckDialog';
import { DeleteDuckDialog } from './DeleteDuckDialog';
import { DuckTable } from './DuckTable';
import { EditDuckDialog } from './EditDuckDialog';
import { useDuckList } from './useDucks';

export const PAGE_SIZE = 20;

type Dialog = { kind: 'add' } | { kind: 'edit'; duck: Duck } | { kind: 'delete'; duck: Duck } | null;
type Message = { tone: 'success' | 'info'; text: string } | null;

function lotName(duck: Duck): string {
  return `${duck.color} ${duck.size} at ${formatUsd(duck.unitPrice)}`;
}

export function WarehousePage() {
  const [sort, setSort] = useState<SortDirection>('desc');
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [message, setMessage] = useState<Message>(null);
  const ducks = useDuckList({ sort, page, size: PAGE_SIZE });

  // After a delete empties the last page, step back to the new last page.
  const totalPages = ducks.data?.totalPages ?? 0;
  useEffect(() => {
    if (ducks.data && page > 0 && page >= totalPages) {
      setPage(Math.max(0, totalPages - 1));
    }
  }, [ducks.data, page, totalPages]);

  const close = () => setDialog(null);

  return (
    <main className="page">
      <header className="page-header">
        <h1>Duck Warehouse</h1>
        <button type="button" className="button button-primary" onClick={() => setDialog({ kind: 'add' })}>
          Add duck
        </button>
      </header>

      {message && (
        <Notice tone={message.tone} onDismiss={() => setMessage(null)}>
          {message.text}
        </Notice>
      )}

      {ducks.isPending && <p className="muted" role="status">Loading ducks…</p>}

      {ducks.isError && (
        <Notice tone="error">
          <span>Could not load the ducks: {ducks.error.message} </span>
          <button type="button" className="link-button" onClick={() => void ducks.refetch()}>
            Try again
          </button>
        </Notice>
      )}

      {ducks.data && ducks.data.items.length === 0 && (
        <div className="empty">
          <p>The warehouse is empty.</p>
          <button type="button" className="button button-primary" onClick={() => setDialog({ kind: 'add' })}>
            Add the first duck
          </button>
        </div>
      )}

      {ducks.data && ducks.data.items.length > 0 && (
        <>
          <DuckTable
            ducks={ducks.data.items}
            sort={sort}
            onToggleSort={() => {
              setSort((current) => (current === 'desc' ? 'asc' : 'desc'));
              setPage(0);
            }}
            onEdit={(duck) => setDialog({ kind: 'edit', duck })}
            onDelete={(duck) => setDialog({ kind: 'delete', duck })}
          />
          <Pagination
            page={ducks.data.page}
            totalPages={ducks.data.totalPages}
            totalItems={ducks.data.totalItems}
            onChange={setPage}
          />
        </>
      )}

      {dialog?.kind === 'add' && (
        <AddDuckDialog
          onClose={close}
          onAdded={(duck) => {
            close();
            setMessage({
              tone: 'success',
              text: duck.merged
                ? `Added to duck #${duck.id} (${lotName(duck)}): now ${formatCount(duck.quantity)} in stock.`
                : `Created duck #${duck.id}: ${lotName(duck)}, ${formatCount(duck.quantity)} in stock.`,
            });
          }}
        />
      )}

      {dialog?.kind === 'edit' && (
        <EditDuckDialog
          duck={dialog.duck}
          onClose={close}
          onSaved={(duck) => {
            close();
            setMessage({ tone: 'success', text: `Saved duck #${duck.id}: ${lotName(duck)}, ${formatCount(duck.quantity)} in stock.` });
          }}
          onGone={() => {
            close();
            setMessage({ tone: 'info', text: `Duck #${dialog.duck.id} was deleted by someone else.` });
          }}
        />
      )}

      {dialog?.kind === 'delete' && (
        <DeleteDuckDialog
          duck={dialog.duck}
          onClose={close}
          onDeleted={(duck) => {
            close();
            setMessage({ tone: 'success', text: `Deleted duck #${duck.id} (${lotName(duck)}).` });
          }}
        />
      )}
    </main>
  );
}
