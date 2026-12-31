import {defineConfig} from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwind from '@tailwindcss/vite'
import {copyFileSync,mkdirSync,readdirSync,readFileSync,writeFileSync} from 'node:fs'
import {createRequire} from 'node:module'
import {dirname,join} from 'node:path'
import {fileURLToPath} from 'node:url'

const pkg=dirname(createRequire(import.meta.url).resolve('kuromoji/package.json'))
const assets=fileURLToPath(new URL('./public/kuromoji/',import.meta.url))
// Kuromoji decompresses the files itself. Avoid automatic HTTP decoding of .gz.
mkdirSync(assets,{recursive:true})
for(const file of readdirSync(join(pkg,'dict'))){
  copyFileSync(join(pkg,'dict',file),join(assets,file.replace('.dat.gz','.dat.bin')))
}
const browserBundle=join(dirname(pkg),'kuromoji-browser.cjs')
writeFileSync(browserBundle,readFileSync(join(pkg,'build/kuromoji.js'),'utf8').replaceAll('.dat.gz','.dat.bin'))
for(const name of ['NOTICE.md','LICENSE-2.0.txt'])copyFileSync(join(pkg,name),join(assets,name))

export default defineConfig({
  resolve: {alias: {kuromoji: browserBundle}},
  plugins: [vue(), tailwind()],
  server: {proxy: {'/api': process.env.API_TARGET || 'http://127.0.0.1:8080'}}
})
