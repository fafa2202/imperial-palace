import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// O Spring Boot serve o site inteiro a partir de src/main/resources/static.
//
// Desenvolvimento (dois terminais):
//   1) backend:  SERVER_PORT=8081 ./mvnw spring-boot:run   (na raiz)
//   2) frontend: cd frontend && npm run dev                (http://localhost:5173)
// O proxy abaixo encaminha /api do Vite para o backend em 8081, então o
// `npm run dev` funciona com a API de verdade (antes ele servia só a tela).
// Para apontar para outro backend: VITE_API_PROXY_TARGET=http://localhost:8080 npm run dev
const apiProxyTarget = process.env.VITE_API_PROXY_TARGET ?? 'http://localhost:8081';

// Base dos assets compilados. Padrão './' (relativo): funciona na raiz e
// em subpasta. Para publicar numa subpasta fixa, ex.:
//   VITE_BASE_PATH=/imperial/ npm run build
// Atenção: chamadas absolutas no código do front ('/api/...', '/media/...',
// '/fonts/...') NÃO passam pela base — em subpasta elas ainda apontam para
// a raiz do domínio. Corrigir isso exige mexer em frontend/src (outro dono).
const base = process.env.VITE_BASE_PATH ?? './';

export default defineConfig({
  plugins: [react()],
  base,
  server: {
    proxy: {
      '/api': { target: apiProxyTarget, changeOrigin: true },
    },
  },
  preview: {
    proxy: {
      '/api': { target: apiProxyTarget, changeOrigin: true },
    },
  },
  build: {
    outDir: '../src/main/resources/static',
    emptyOutDir: true,
    rollupOptions: {
      output: {
        // Separa as bibliotecas do código do hotel: o navegador guarda
        // react/qrcode em cache entre deploys e só rebaixa o que mudou.
        // (O chunk principal continua grande — quebrar por tela exige
        // React.lazy em frontend/src, fora deste arquivo.)
        manualChunks(id: string) {
          if (id.includes('node_modules/react') || id.includes('node_modules/scheduler')) {
            return 'vendor-react';
          }
          if (id.includes('node_modules/qrcode')) {
            return 'vendor-qrcode';
          }
          return undefined;
        },
      },
    },
  },
});
