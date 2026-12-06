import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

// 开发期由 Vite 代理 /api 到后端，避免跨域配置散落在各处
const backend = process.env.VITE_PROXY_TARGET || 'http://localhost:8080'

export default defineConfig({
  plugins: [
    vue(),
    // 按需引入：只把模板里真正用到的 el-* 组件与样式打进来。
    // 之前全量 app.use(ElementPlus) + 全量图标，首屏 gzip 396 KB，
    // 目标用户是仓库里的老电脑和手机热点，这个体积不能接受。
    AutoImport({
      imports: ['vue', 'vue-router', 'pinia'],
      resolvers: [ElementPlusResolver()],
      dts: false
    }),
    Components({
      resolvers: [ElementPlusResolver()],
      dts: false
    })
  ],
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
    chunkSizeWarningLimit: 800,
    rollupOptions: {
      output: {
        // 框架与业务分开：业务代码改动不会让用户重下 vue / axios
        manualChunks: {
          vendor: ['vue', 'vue-router', 'pinia', 'axios'],
          // 图表库单独成块：只有报表页用，改业务代码不该让它重新下载
          echarts: ['echarts/core', 'echarts/charts', 'echarts/components', 'echarts/renderers']
        }
      }
    }
  }
})