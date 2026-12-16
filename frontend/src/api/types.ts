export const COLORS = ['Red', 'Green', 'Yellow', 'Black'] as const;
export const SIZES = ['XLarge', 'Large', 'Medium', 'Small', 'XSmall'] as const;

export type Color = (typeof COLORS)[number];
export type Size = (typeof SIZES)[number];
export type SortDirection = 'desc' | 'asc';

/** A duck as the API returns it. `unitPrice` is the price of one duck in USD. */
export interface Duck {
  id: number;
  color: Color;
  size: Size;
  unitPrice: number;
  quantity: number;
  /** Current version; sent back as If-Match when editing. */
  version: number;
  /** Only on the response to an add: true when the ducks were merged into an existing lot. */
  merged?: boolean;
}

export interface DuckPage {
  items: Duck[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  sort: string;
}

export interface NewDuck {
  color: Color;
  size: Size;
  unitPrice: number;
  quantity: number;
}

export interface DuckChanges {
  unitPrice: number;
  quantity: number;
}

/** One invalid field, as reported by the API. */
export interface FieldError {
  field: string;
  message: string;
}

/** RFC 9457 Problem Details, as every API error is returned. */
export interface Problem {
  type?: string;
  title?: string;
  status: number;
  detail?: string;
  code?: string;
  errors?: FieldError[];
  traceId?: string;
}
