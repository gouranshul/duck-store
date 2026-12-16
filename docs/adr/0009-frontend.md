# 9. Frontend: React with server state in TanStack Query

**Status:** accepted

## Decision
- React 19 + TypeScript + Vite. TanStack Query holds server state; React Hook Form + Zod validate the form with the same limits as the backend.
- One `DuckForm` serves add and edit; color and size are locked in edit mode.
- The Add dialog creates one `Idempotency-Key` when it opens and reuses it for every retry and double click; the next opening gets a new key.
- Edits send `If-Match` with the version the form was loaded from. A 412 shows "Reload the latest values" rather than overwriting someone else's change.
- Vite (development) and NGINX (Docker) forward `/api` to the backend, so the browser only talks to one origin.

## Why
The brief asks for reusable components and shared logic, and grades behaviour under concurrent use. Client validation gives fast feedback, but the server stays the authority: its field errors are mapped back onto the form.

## Not built
A store UI (the brief says backend only), routing (one page), a component library (plain CSS keeps the bundle and the review small).
