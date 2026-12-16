# 1. Java 21, Spring Boot 4 and PostgreSQL 16

**Status:** accepted

## Context
The brief suggests React with Express or Nest on MongoDB or MySQL, and allows any modern stack.

## Decision
Spring Boot 4.1 on Java 21 for the backend and PostgreSQL 16 for storage. React for the warehouse UI.

## Why
- `NUMERIC(10,2)` stores prices exactly, so the merge rule's price comparison is reliable.
- A partial unique index (`WHERE NOT deleted`) lets the database itself enforce "one active lot per color, size and price" while keeping deleted rows as history.
- `INSERT ... ON CONFLICT DO UPDATE` makes merge-or-create one atomic statement, which is what makes the merge rule hold under concurrent requests.
- `BigDecimal` gives exact money arithmetic end to end.

## Consequences
Reviewers need Docker (to run everything) or JDK 21 + Maven (to run the tests). Both paths are in the README.
