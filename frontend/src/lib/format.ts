const usd = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const count = new Intl.NumberFormat('en-US');

/** 200 -> "200.00 USD", 1234.5 -> "1,234.50 USD" */
export function formatUsd(amount: number): string {
  return `${usd.format(amount)} USD`;
}

/** 10000 -> "10,000" */
export function formatCount(value: number): string {
  return count.format(value);
}
