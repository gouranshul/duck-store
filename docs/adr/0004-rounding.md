# 4. Exact amounts, one rounding of the total

**Status:** accepted

## Context
Totals are checked "to the cent", but the brief does not say when or how to round.

## Decision
- No rounding during the calculation. Breakdown amounts are exact (at most 4 decimals, because the base and every rate have 2).
- Only the final total is rounded to 2 decimals, HALF_UP.
- Money is `BigDecimal` everywhere and `NUMERIC(10,2)` in the database; it never passes through `double`.

## Alternatives considered
Rounding each line to the cent: 5 Small @ 2.49 to India by land gives 66.07 instead of the exact 66.0605 → **66.06**, and the error grows with more lines.
