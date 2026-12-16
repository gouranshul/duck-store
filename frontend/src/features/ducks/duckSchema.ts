import { z } from 'zod';
import { COLORS, SIZES, type Color, type Size } from '../../api/types';

/** Same limits as the backend (see backend/README and ADR 8). */
export const LIMITS = {
  maxUnitPrice: 99_999_999.99,
  maxAddQuantity: 1_000_000,
  maxStockQuantity: 2_147_483_647,
} as const;

/** Up to 8 digits, then optionally a dot and 1-2 decimals: 10, 10.5, 10.50. */
const PRICE_PATTERN = /^\d{1,8}(\.\d{1,2})?$/;
const WHOLE_NUMBER = /^\d+$/;

/** The form keeps text exactly as typed; numbers are produced only after validation. */
export interface DuckFormValues {
  color: string;
  size: string;
  unitPrice: string;
  quantity: string;
}

export interface ValidDuck {
  color: Color;
  size: Size;
  unitPrice: number;
  quantity: number;
}

const unitPrice = z
  .string()
  .trim()
  .min(1, 'Enter the price of one duck')
  .regex(PRICE_PATTERN, 'Use a number with at most 2 decimals, for example 12.50')
  .refine((value) => Number(value) > 0, 'Must be greater than 0')
  .refine((value) => Number(value) <= LIMITS.maxUnitPrice, 'Must be at most 99,999,999.99');

function quantity(min: number, max: number) {
  return z
    .string()
    .trim()
    .min(1, 'Enter a quantity')
    .regex(WHOLE_NUMBER, 'Use a whole number')
    .refine((value) => Number(value) >= min && Number(value) <= max,
      `Must be from ${min} to ${max.toLocaleString('en-US')}`);
}

/** Adding: every field. */
export const addDuckSchema = z.object({
  color: z.enum(COLORS, { error: 'Choose a color' }),
  size: z.enum(SIZES, { error: 'Choose a size' }),
  unitPrice,
  quantity: quantity(1, LIMITS.maxAddQuantity),
});

/** Editing: color and size are read-only, so only price and quantity are checked. */
export const editDuckSchema = z.object({
  color: z.string().optional(),
  size: z.string().optional(),
  unitPrice,
  quantity: quantity(0, LIMITS.maxStockQuantity),
});

export function toValidDuck(values: DuckFormValues): ValidDuck {
  return {
    color: values.color as Color,
    size: values.size as Size,
    unitPrice: Number(values.unitPrice.trim()),
    quantity: Number(values.quantity.trim()),
  };
}
