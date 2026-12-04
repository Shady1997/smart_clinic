import { defineConfig, mergeConfig } from 'vitest/config';
import viteConfig from './vite.config.ts';

// Test settings live here since Vite 8's config type no longer accepts a `test` block.
export default mergeConfig(viteConfig, defineConfig({
  test: { environment: 'jsdom', include: ['tests/**/*.test.{ts,tsx}'], setupFiles: ['tests/setup.ts'], css: false },
}));
