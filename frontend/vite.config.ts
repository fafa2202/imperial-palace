import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// O Spring Boot serve o site inteiro a partir de src/main/resources/static.
export default defineConfig({
  plugins: [react()],
  base: './',
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
  },
});
