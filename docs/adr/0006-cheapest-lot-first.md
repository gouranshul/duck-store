# 6. Several prices for one color and size: cheapest lot first

**Status:** accepted

## Context
The merge rule only merges equal prices, so Red Large can be stocked at 10.00 and at 12.00. An order carries no price.

## Decision
Fill the order from the cheapest active lot first, then the next cheapest (ties broken by id). Base cost = sum of (lot quantity x lot unit price). The order cannot choose a lot: like price, lot selection is not customer input (brief 3a), and a `duckId` in the request is rejected as an unknown field. Behind a `LotAllocationStrategy` interface, so the policy is replaceable by one class.

## Alternatives considered
- **Oldest lot first (FIFO).** Merging new stock into an existing row makes its creation date meaningless, and the customer cannot predict the price.
- **Best-fit single lot.** Needs a tie-break and a fallback when no lot fits alone, and the price jumps (100 ducks cost 1,000.00 but 101 cost 1,212.00).
- **Average price, highest price, or reject the order.** Charge a price that is not stored, overcharge, or fail orders that stock can cover.
