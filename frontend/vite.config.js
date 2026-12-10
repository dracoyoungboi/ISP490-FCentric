import fs from "fs"
import path from "path"
import react from "@vitejs/plugin-react"
import tailwindcss from "@tailwindcss/vite"
import { defineConfig } from "vite"

// Máy chủ fcentric.net chuyển MỌI đường dẫn có chữ "api" (ở bất kỳ đâu) sang backend, nên tệp build mà tên lỡ chứa
// "api" (vd. command-MYrapiPw.js, 10/12) bị trả 404 JSON và trang báo "Không tải được trang này".
// Mã băm chỉ dùng chữ số hệ 16 (0–9, a–f: không có "p", "i") và đổi "api" trong tên module thành "a-p-i".
const boApi = (ten) => String(ten ?? "tep").replace(/api/gi, "a-p-i")

// Chốt chặn: còn tệp đầu ra hay tệp trong public/ có chữ "api" thì dừng build, không để lọt bản hỏng lên máy chủ.
const chanTenApi = {
  name: "chan-ten-api",
  apply: "build",
  buildStart() {
    const thuMuc = path.resolve(__dirname, "public")
    const duyet = (d) => fs.readdirSync(d, { withFileTypes: true }).flatMap((m) =>
      m.isDirectory() ? duyet(path.join(d, m.name)) : [path.relative(thuMuc, path.join(d, m.name))])
    const sai = fs.existsSync(thuMuc) ? duyet(thuMuc).filter((f) => f.includes("api")) : []
    if (sai.length) this.error(`Tệp trong public/ có chữ "api" (máy chủ sẽ chuyển sang backend): ${sai.join(", ")}`)
  },
  generateBundle(_, bundle) {
    const sai = Object.keys(bundle).filter((f) => f.includes("api"))
    if (sai.length) this.error(`Tệp build có chữ "api" (máy chủ sẽ chuyển sang backend): ${sai.join(", ")}`)
  },
}

export default defineConfig({
  plugins: [react(), tailwindcss(), chanTenApi],
  build: {
    rollupOptions: {
      output: {
        hashCharacters: "hex",
        entryFileNames: (tep) => `assets/${boApi(tep.name)}-[hash].js`,
        chunkFileNames: (tep) => `assets/${boApi(tep.name)}-[hash].js`,
        assetFileNames: (tep) => `assets/${boApi(path.parse(tep.names?.[0] ?? tep.name ?? "tep").name)}-[hash][extname]`,
      },
    },
  },
  server: {
    host: "localhost",
    port: 5173,
    strictPort: true,
  },
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
})
