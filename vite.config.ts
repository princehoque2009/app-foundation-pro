import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react-swc";
import path from "path";
import { componentTagger } from "lovable-tagger";

// Only the locally packaged Android build replaces remote font loading with
// identical bundled OFL font assets and removes third-party ad JavaScript.
// The public web build uses the unchanged website resources and styles.
const localAndroidAssets = (): Plugin => ({
  name:"prangon-local-android-assets",
  enforce:"pre",
  transform(code,id) {
    if(id.split("?")[0].endsWith("/src/index.css")) {
      const rule=/@import url\("https:\/\/fonts\.googleapis\.com\/css2[^"\n]+"\);/;
      const fontFaces=[
        '@font-face {font-family:Inter;src:url("/fonts/Inter-Variable.ttf") format("truetype");font-weight:400 800;font-style:normal;font-display:swap;}',
        '@font-face {font-family:Poppins;src:url("/fonts/Poppins-Medium.ttf") format("truetype");font-weight:500;font-style:normal;font-display:swap;}',
        '@font-face {font-family:Poppins;src:url("/fonts/Poppins-SemiBold.ttf") format("truetype");font-weight:600;font-style:normal;font-display:swap;}',
        '@font-face {font-family:Poppins;src:url("/fonts/Poppins-Bold.ttf") format("truetype");font-weight:700;font-style:normal;font-display:swap;}',
      ].join("\n");
      return code.replace(rule,fontFaces);
    }
  },
  transformIndexHtml(html) {
    return html.replace(/<script\b[^>]*src="https:\/\/pagead2\.googlesyndication\.com\/[^"]+"[^>]*>\s*<\/script>/gi,"");
  }
});
// https://vitejs.dev/config/
export default defineConfig(({ mode }) => ({
  server: {
    host: "::",
    port: 8080,
  },
  plugins: [mode === "android" && localAndroidAssets(), react(), mode === "development" && componentTagger()].filter(Boolean),
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
    },
  },
}));
