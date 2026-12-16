interface PaginationProps {
  page: number;
  totalPages: number;
  totalItems: number;
  onChange: (page: number) => void;
}

/** Previous / next paging with a "page X of Y" label. Hidden when everything fits on one page. */
export function Pagination({ page, totalPages, totalItems, onChange }: PaginationProps) {
  if (totalPages <= 1) {
    return null;
  }
  return (
    <nav className="pagination" aria-label="Pagination">
      <button type="button" className="button" onClick={() => onChange(page - 1)} disabled={page <= 0}>
        Previous
      </button>
      <span>
        Page {page + 1} of {totalPages} · {totalItems} ducks
      </span>
      <button type="button" className="button" onClick={() => onChange(page + 1)} disabled={page >= totalPages - 1}>
        Next
      </button>
    </nav>
  );
}
