# 5. The store endpoint is a quote; it never changes stock

**Status:** accepted

## Context
The brief calls the store module "an order-pricing API" and specifies a response of package type, protections, total and breakdown. Nothing says to reduce stock.

## Decision
`POST /api/v1/store/quotes` reads warehouse stock and prices the order. It changes nothing, so it is safe to call any number of times. It still returns 409 when active stock is short, so a quote is never for ducks that do not exist.

## If real orders were needed
`POST /api/v1/orders` would reduce stock in one transaction with a conditional update per lot (`UPDATE duck SET quantity = quantity - :q WHERE id = :id AND quantity >= :q`), rolling back with 409 if any lot changed.
