# 2. One `duck` table; each row is a lot

**Status:** accepted

## Context
The brief defines one Duck entity (Id, Color, Size, Price, Quantity, Deleted). The merge rule makes each row the stock of one color and size at one unit price.

## Decision
A single `duck` table. Price is the **unit price** of one duck (brief 2a: "Unit price in USD"; pricing rule 1: total cost = quantity x price).

## Alternatives considered
- **Product (color + size) and inventory lot (price + quantity) tables.** Cleaner in theory, but the domain has no product attributes beyond color and size, so it adds a join and a seeded table for no behaviour.

## Consequences
If products gain attributes (SKU, name, images), splitting is one migration and the API does not change: it only ever exposes `{id, color, size, unitPrice, quantity, version}`.
