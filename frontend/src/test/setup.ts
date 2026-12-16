import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterAll, afterEach, beforeAll } from 'vitest';
import { resetFake, server } from './fakeApi';

// The app calls the API relative to its own origin; in tests that is http://localhost:3000.
beforeAll(() => {
  window.history.replaceState(null, '', 'http://localhost:3000/');
  server.listen({ onUnhandledFrame: 'error' });
});

afterEach(() => {
  cleanup();
  server.resetHandlers();
  resetFake();
});

afterAll(() => server.close());
