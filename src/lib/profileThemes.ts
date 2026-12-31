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
    id:"nitro",label:"Nitro",description:"Monochrome · crisp contrast ring",verifiedOnly:false,
    coverLight:"linear-gradient(135deg,#101319,#30343b,#080a0c)",coverDark:"linear-gradient(135deg,#101319,#30343b,#080a0c)",
    accentLight:"#252b34",accentDark:"#f4f6fa",nameLight:"#1b2028",nameDark:"#f3f4f8",
    swatch:["#0b0d10","#4b5059","#e9ecf0"],
  },
  {
    id:"ocean",label:"Jolchhobi",description:"River silk · moonlit ripples",verifiedOnly:false,
    coverLight:"repeating-radial-gradient(ellipse at 105% 118%,transparent 0 20px,#eefeff65 21px 22px,transparent 23px 33px),radial-gradient(ellipse at 18% 12%,#edfff2 0%,transparent 42%),linear-gradient(150deg,#bce9e1 0%,#69b6bb 50%,#176d90 100%)",
    coverDark:"repeating-radial-gradient(ellipse at 105% 118%,transparent 0 20px,#a6fcf335 21px 22px,transparent 23px 33px),radial-gradient(ellipse at 18% 12%,#d3ffcc70 0%,transparent 42%),linear-gradient(150deg,#183e46 0%,#135c6b 54%,#082a54 100%)",
    accentLight:"#14788b",accentDark:"#7fe5df",nameLight:"#125a70",nameDark:"#94f0e8",
    swatch:["#d5f8e9","#55bbb8","#14547b"],
  },
  {
    id:"rosewood",label:"Rongchithi",description:"Love letter · terracotta ink",verifiedOnly:false,
    coverLight:"repeating-linear-gradient(135deg,transparent 0 17px,#fff7e862 18px 19px,transparent 20px 35px),radial-gradient(ellipse at 82% 24%,#fff0c6 0%,transparent 40%),linear-gradient(115deg,#aa3c4a 0%,#dc7767 43%,#f7c6a8 100%)",
    coverDark:"repeating-linear-gradient(135deg,transparent 0 17px,#f9c7a834 18px 19px,transparent 20px 35px),radial-gradient(ellipse at 82% 24%,#ffd58965 0%,transparent 40%),linear-gradient(115deg,#55243a 0%,#a14a55 52%,#bf795d 100%)",
    accentLight:"#a13b4e",accentDark:"#ffc1a3",nameLight:"#8e2b42",nameDark:"#ffc3b6",
    swatch:["#973d57","#d57368","#f9d3aa"],
  },
  {
    id:"forest",label:"Bonolota",description:"Wild vine · botanical print",verifiedOnly:false,
    coverLight:"repeating-radial-gradient(ellipse at 0% 100%,transparent 0 13px,#eaf3cf60 14px 15px,transparent 16px 26px),repeating-radial-gradient(ellipse at 100% 0%,transparent 0 20px,#275b4650 21px 23px,transparent 24px 39px),linear-gradient(122deg,#234f3f,#7f9f66 54%,#dce6a8)",
    coverDark:"repeating-radial-gradient(ellipse at 0% 100%,transparent 0 13px,#d2ed9f40 14px 15px,transparent 16px 26px),repeating-radial-gradient(ellipse at 100% 0%,transparent 0 20px,#c3ecb030 21px 23px,transparent 24px 39px),linear-gradient(122deg,#123c30,#365d3d 54%,#8ca361)",
    accentLight:"#416d3a",accentDark:"#bce58e",nameLight:"#2f6537",nameDark:"#c0eaa0",
    swatch:["#244f3f","#7c9b68","#e3edb4"],
  },
  {
    id:"aurora",label:"Nishiprahar",description:"After midnight · star atlas",verifiedOnly:false,
    coverLight:"radial-gradient(circle at 72% 28%,#fff 0 1px,transparent 2px),radial-gradient(circle at 38% 57%,#fff 0 1px,transparent 2px),radial-gradient(circle at 90% 68%,#ffedb7 0 2px,transparent 3px),repeating-radial-gradient(ellipse at 74% 49%,transparent 0 24px,#f8e9ff5c 25px 26px,transparent 27px 45px),radial-gradient(ellipse at 80% 45%,#f1bceb 0%,transparent 43%),linear-gradient(130deg,#3e316d,#8271b8 58%,#bfb3f4)",
    coverDark:"radial-gradient(circle at 72% 28%,#fff 0 1px,transparent 2px),radial-gradient(circle at 38% 57%,#fff 0 1px,transparent 2px),radial-gradient(circle at 90% 68%,#ffedb7 0 2px,transparent 3px),repeating-radial-gradient(ellipse at 74% 49%,transparent 0 24px,#d5b5ff50 25px 26px,transparent 27px 45px),radial-gradient(ellipse at 80% 45%,#ab79c5 0%,transparent 43%),linear-gradient(130deg,#1c173b,#4e397e 58%,#6251a4)",
    accentLight:"#6650a6",accentDark:"#e0c6ff",nameLight:"#534095",nameDark:"#e0c6ff",
    swatch:["#39316d","#9f7ac0","#edc1dd"],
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
