import { describe, expect, it } from 'vitest';
import { formatCount, formatUsd } from '../../lib/format';
import { newUuid } from '../../lib/uuid';
import { addDuckSchema, editDuckSchema, toValidDuck } from './duckSchema';

const valid = { color: 'Red', size: 'Large', unitPrice: '10.00', quantity: '100' };

describe('add schema', () => {
  it.each(['0.01', '1', '10.5', '10.50', '99999999.99', ' 12.30 '])('accepts price %s', (price) => {
    expect(addDuckSchema.safeParse({ ...valid, unitPrice: price }).success).toBe(true);
  });

  it.each(['', '0', '0.00', '-1', '10.005', '1e2', 'abc', '100000000', '1,000', '.5', '5.'])('rejects price %s', (price) => {
    expect(addDuckSchema.safeParse({ ...valid, unitPrice: price }).success).toBe(false);
  });

  it.each(['1', '1000000'])('accepts quantity %s', (quantity) => {
    expect(addDuckSchema.safeParse({ ...valid, quantity }).success).toBe(true);
  });

  it.each(['', '0', '-1', '1.5', '1000001', 'ten', '1e3'])('rejects quantity %s', (quantity) => {
    expect(addDuckSchema.safeParse({ ...valid, quantity }).success).toBe(false);
  });

  it('requires a known color and size', () => {
    expect(addDuckSchema.safeParse({ ...valid, color: 'Blue' }).success).toBe(false);
    expect(addDuckSchema.safeParse({ ...valid, size: '' }).success).toBe(false);
  });
});

describe('edit schema', () => {
  it('accepts quantity 0 and the INTEGER maximum, not beyond', () => {
    expect(editDuckSchema.safeParse({ ...valid, quantity: '0' }).success).toBe(true);
    expect(editDuckSchema.safeParse({ ...valid, quantity: '2147483647' }).success).toBe(true);
    expect(editDuckSchema.safeParse({ ...valid, quantity: '2147483648' }).success).toBe(false);
  });

  it('does not need color and size', () => {
    expect(editDuckSchema.safeParse({ unitPrice: '1', quantity: '1' }).success).toBe(true);
  });
});

describe('helpers', () => {
  it('converts validated text to numbers', () => {
    expect(toValidDuck({ color: 'Red', size: 'Large', unitPrice: ' 10.50 ', quantity: '7' }))
      .toEqual({ color: 'Red', size: 'Large', unitPrice: 10.5, quantity: 7 });
  });

  it('formats money and counts', () => {
    expect(formatUsd(200)).toBe('200.00 USD');
    expect(formatUsd(1234.5)).toBe('1,234.50 USD');
    expect(formatUsd(99999999.99)).toBe('99,999,999.99 USD');
    expect(formatCount(10000)).toBe('10,000');
  });

  it('creates v4 UUIDs, with or without crypto.randomUUID', () => {
    const pattern = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
    expect(newUuid()).toMatch(pattern);
    const original = crypto.randomUUID;
    try {
      Object.defineProperty(crypto, 'randomUUID', { value: undefined, configurable: true });
      const ids = new Set(Array.from({ length: 200 }, newUuid));
      expect(ids.size).toBe(200);
      ids.forEach((id) => expect(id).toMatch(pattern));
    } finally {
      Object.defineProperty(crypto, 'randomUUID', { value: original, configurable: true });
    }
  });
});
