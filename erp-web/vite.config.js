import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发期由 Vite 代理 /api 到后端，避免跨域配置散落在各处
const backend = process.env.VITE_PROXY_TARGET || 'http://localhost:8080'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    host: '0.0.0.0',
    proxy: {
      '/api': {
        target: backend,
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1500
  }
})