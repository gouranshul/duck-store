# 3. Every percentage is taken from the base cost

**Status:** accepted

## Context
Rules 2-9 say "add X% of the total cost". Rule 1 defines total cost as quantity x price. The brief does not say whether later rules use that figure or the running total after earlier rules.

## Decision
**Fixed base.** Every percentage (volume discount, package, destination) is taken from the base cost, and the adjustments are added up. Shipping (rules 10-12) is a flat charge added last; no percentage applies to it.

## Why
- Rule 1 defines "total cost", and no later rule redefines it.
- The rules become independent: their order cannot change the total (a property test checks this on thousands of random orders).

## Alternatives considered
| Reading | 150 Large @ 10.00, Air, India |
|---|---|
| **Fixed base (chosen)** | **6,060.00** |
| Each % on the running total | 5,999.40 |
| Discount first, then other % on the discounted cost | 5,988.00 |
