import { defineConfig, mergeConfig } from 'vitest/config';
import viteConfig from './vite.config.ts';

// Test settings live here since Vite 8's config type no longer accepts a `test` block.
export default mergeConfig(viteConfig, defineConfig({
  // Generous timeouts and fewer workers: the suite also runs on small test VMs (4 cores, 7 GB) next to the app.
  test: { environment: 'jsdom', include: ['tests/**/*.test.{ts,tsx}'], setupFiles: ['tests/setup.ts'], css: false, testTimeout: 30_000, maxWorkers: 4 },
}));
