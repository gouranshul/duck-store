import type { Duck, SortDirection } from '../../api/types';
import { formatCount, formatUsd } from '../../lib/format';

interface DuckTableProps {
  ducks: Duck[];
  sort: SortDirection;
  onToggleSort: () => void;
  onEdit: (duck: Duck) => void;
  onDelete: (duck: Duck) => void;
}

/** The warehouse listing: ID, Color, Size, Price, Quantity, and edit / delete per row. */
export function DuckTable({ ducks, sort, onToggleSort, onEdit, onDelete }: DuckTableProps) {
  return (
    <div className="table-wrap">
      <table className="duck-table">
        <thead>
          <tr>
            <th scope="col">ID</th>
            <th scope="col">Color</th>
            <th scope="col">Size</th>
            <th scope="col" className="num">
              Price
            </th>
            <th scope="col" className="num" aria-sort={sort === 'desc' ? 'descending' : 'ascending'}>
              <button
                type="button"
                className="sort-button"
                onClick={onToggleSort}
                title={sort === 'desc' ? 'Sorted by quantity, largest first' : 'Sorted by quantity, smallest first'}
              >
                Quantity <span aria-hidden="true">{sort === 'desc' ? '▼' : '▲'}</span>
                <span className="visually-hidden">
                  {sort === 'desc' ? ', largest first. Sort smallest first' : ', smallest first. Sort largest first'}
                </span>
              </button>
            </th>
            <th scope="col" className="actions-col">
              Actions
            </th>
          </tr>
        </thead>
        <tbody>
          {ducks.map((duck) => (
            <tr key={duck.id}>
              <td>{duck.id}</td>
              <td>
                <span className={`swatch swatch-${duck.color.toLowerCase()}`} aria-hidden="true" />
                {duck.color}
              </td>
              <td>{duck.size}</td>
              <td className="num">{formatUsd(duck.unitPrice)}</td>
              <td className="num">{formatCount(duck.quantity)}</td>
              <td className="actions-col">
                <button type="button" className="link-button" onClick={() => onEdit(duck)}
                        aria-label={`Edit duck ${duck.id}`}>
                  Edit
                </button>
                <span aria-hidden="true"> / </span>
                <button type="button" className="link-button link-danger" onClick={() => onDelete(duck)}
                        aria-label={`Delete duck ${duck.id}`}>
                  Delete
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
