import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api/v1/gateway': 'http://localhost:8081',
      '/gw': 'http://localhost:8081',
      '/api/v1/scenarios': 'http://localhost:8082',
      '/api/v1/ledger': 'http://localhost:8083',
      '/api/v1/evaluations': 'http://localhost:8084'
    }
  }
});
