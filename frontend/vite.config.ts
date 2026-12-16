import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// In development the API is proxied to the backend, so the browser only ever talks to one origin
// (no CORS). In Docker, NGINX does the same.
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: { '/api': backend },
  },
  preview: {
    port: 3000,
    proxy: { '/api': backend },
  },
});
