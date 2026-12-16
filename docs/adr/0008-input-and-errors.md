# 8. Strict input and one error format

**Status:** accepted

## Decision
- JSON values must have the right type: `"10"` is not a number, `1.5` and `10.0` are not whole numbers, `5` is not a color. Unknown fields, duplicate keys and trailing content are rejected. Sending `color` or `size` in an edit is rejected (they are read-only).
- Labels are case-insensitive on input (`red`, `XLARGE`) and canonical on output (`Red`, `XLarge`).
- Country is an ISO 3166-1 alpha-2 code, case-insensitive; `USA` is accepted as `US`. Anything else is 400, so a typo is never priced as "other country".
- Limits: unit price 0.01-99,999,999.99 with at most 2 decimals; add and quote quantity 1-1,000,000; stored quantity at most 2,147,483,647 (a merge past it is 422 and changes nothing); request bodies at most 16 KB (413).
- Every error is RFC 9457 Problem Details with a stable `code`, every invalid field listed at once, and a `traceId` that matches the server log. No stack trace, SQL or class name ever reaches a client.
- Thresholds are strict: "more than 100" starts at 101, "exceeds 1000" at 1001. The air reduction applies to the whole air charge. One package type and one protection set per order.
