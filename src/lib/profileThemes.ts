import type { CSSProperties } from "react";

// Cosmetic themes are independent from roles, verification, marketplace
// entitlements and balances. Legacy Gold/Platinum remain verified-only;
// Nitro and the new color themes are free for all signed-in users.
const themes = [
  {
    id:"default",label:"Default",description:"Prangon's classic look",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,hsl(var(--muted)),hsl(var(--background)))",coverDark:"linear-gradient(135deg,hsl(var(--muted)),hsl(var(--background)))",
    accentLight:"hsl(var(--primary))",accentDark:"hsl(var(--primary))",nameLight:"hsl(var(--foreground))",nameDark:"hsl(var(--foreground))",
    swatch:["#f8e9e7","#ff746e","#f4f0ef"],
  },
  {
    id:"nitro",label:"Nitro",description:"Monochrome · animated ring",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#101319,#30343b,#080a0c)",coverDark:"linear-gradient(135deg,#101319,#30343b,#080a0c)",
    accentLight:"#252b34",accentDark:"#f4f6fa",nameLight:"#1b2028",nameDark:"#f3f4f8",
    swatch:["#0b0d10","#4b5059","#e9ecf0"],
  },
  {
    id:"ocean",label:"Ocean",description:"Cool blue and sea glass",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#d8f4f1 0%,#92ced1 53%,#d7e8f8 100%)",coverDark:"linear-gradient(135deg,#0b2c34,#164552,#263650)",
    accentLight:"#15738a",accentDark:"#83d9e5",nameLight:"#125569",nameDark:"#a5f3fc",
    swatch:["#d8f4f1","#69b8c5","#17586d"],
  },
  {
    id:"rosewood",label:"Rosewood",description:"Dusty rose and warm mauve",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#f9e6e3,#edb6b2,#ead1e7)",coverDark:"linear-gradient(135deg,#331d2c,#5b2e40,#402b42)",
    accentLight:"#a23c59",accentDark:"#ed9eba",nameLight:"#87384e",nameDark:"#fcc5d7",
    swatch:["#f9e6e3","#d79aab","#87384e"],
  },
  {
    id:"forest",label:"Forest",description:"Sage green and woodland",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#e6f1df,#b9d0ac,#eff3d9)",coverDark:"linear-gradient(135deg,#182e23,#284633,#39463a)",
    accentLight:"#346844",accentDark:"#a3dcad",nameLight:"#2d5b3d",nameDark:"#b7e4c4",
    swatch:["#e6f1df","#a8c49b","#346844"],
  },
  {
    id:"aurora",label:"Aurora",description:"Soft violet and cool mint",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#e6e8ff,#c6c8f1,#c8eef0)",coverDark:"linear-gradient(135deg,#1e2241,#343362,#1b4653)",
    accentLight:"#6153b0",accentDark:"#bfc5ff",nameLight:"#4a42a2",nameDark:"#d3d6ff",
    swatch:["#e6e8ff","#a59bdc","#74c6cf"],
  },
  {
    id:"yellow",label:"Gold",description:"Verified classic",verifiedOnly:true,
    coverLight:"linear-gradient(135deg,#fff3d4,#f9d78a,#fff6e8)",coverDark:"linear-gradient(135deg,#382710,#66501f,#47331e)",
    accentLight:"#c58a25",accentDark:"#f2c66d",nameLight:"#815200",nameDark:"#f9d78a",
    swatch:["#fff3d4","#e5b854","#986420"],
  },
  {
    id:"mono",label:"Platinum",description:"Verified silver monochrome",verifiedOnly:true,
    coverLight:"linear-gradient(135deg,#f1f1f4,#c9cbd3,#e9eaee)",coverDark:"linear-gradient(135deg,#24262d,#43454e,#21232a)",
    accentLight:"#68707e",accentDark:"#d0d5de",nameLight:"#424957",nameDark:"#e7e9ef",
    swatch:["#f1f1f4","#bfc4cf","#4a505e"],
  },
] as const;

export const PROFILE_THEMES=themes;
export type ProfileThemeId=typeof themes[number]["id"];
export type ProfileTheme=typeof themes[number];

export const getProfileTheme=(value:unknown):ProfileTheme => themes.find(theme=>theme.id===value)||themes[0];
export const resolveProfileTheme=(value:unknown,verified:boolean):ProfileTheme=>{
  const theme=getProfileTheme(value);
  return theme.verifiedOnly&&!verified?themes[0]:theme;
};
export const themeVars=(theme:ProfileTheme):CSSProperties=>({
  "--cosmetic-cover-light":theme.coverLight,
  "--cosmetic-cover-dark":theme.coverDark,
  "--cosmetic-accent-light":theme.accentLight,
  "--cosmetic-accent-dark":theme.accentDark,
  "--cosmetic-name-light":theme.nameLight,
  "--cosmetic-name-dark":theme.nameDark,
} as CSSProperties);
