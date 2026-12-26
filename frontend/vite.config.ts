import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwind from '@tailwindcss/vite'

export default defineConfig({
  plugins: [vue(), tailwind()],
  server: {proxy: {'/api': process.env.API_TARGET || 'http://127.0.0.1:8080'}}
})
