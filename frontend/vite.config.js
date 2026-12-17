import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5199,
    strictPort: true,
    proxy: {
      '/api': {
        target: 'http://localhost:8090',
        changeOrigin: true,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq) => {
            // 开发环境中由 Vite 同源代理 API；移除浏览器 Origin，避免后端重复进行跨域校验。
            proxyReq.removeHeader('origin')
          })
        }
      }
    }
  }
})
