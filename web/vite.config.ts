import { defineConfig } from 'vitest/config';

// The page is built into the Spring Boot static folder, so the monitor serves it
// itself: one deployable, same origin as the API (no CORS).
export default defineConfig({
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
  server: {
    // npm run dev: the page on Vite, the API on a local monitor.
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    environment: 'node',
  },
});
