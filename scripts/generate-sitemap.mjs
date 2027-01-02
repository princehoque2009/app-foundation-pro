// Index only pages visitors can use without logging in.
import { readFileSync, writeFileSync } from "node:fs";
const pages = JSON.parse(readFileSync(new URL("../src/data/public-seo.json", import.meta.url), "utf8"));
const base = "https://prangon.lovable.app";
const xml = [
  '<?xml version="1.0" encoding="UTF-8"?>',
  '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">',
  ...Object.keys(pages).map(path => `  <url><loc>${base}${path}</loc></url>`),
  '</urlset>',
  '',
].join("\n");
writeFileSync(new URL("../public/sitemap.xml", import.meta.url), xml);
console.log(`sitemap.xml written (${Object.keys(pages).length} public pages)`);
