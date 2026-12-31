"""Original short instrumentals for the Prangon starter catalog.
All pitches, rhythms, arrangement, and synthesizer tones below were newly composed.
No samples, external audio or musical works are imported."""
import numpy as np, wave, subprocess, json, pathlib, math
P=pathlib.Path(__file__).parent
SR=24000
def freq(n): return 440*2**((n-69)/12)
tracks=[
 ("velvet-sky","Velvet Sky","Chill",84,57,[(0,3,7,10),(5,9,12,14),(8,12,15,19),(3,7,10,14)],"keys",[0,7,10,14,12,7,3,5],"#797FA8"),
 ("city-afterglow","City Afterglow","Upbeat",116,60,[(0,4,7,11),(9,12,16,19),(5,9,12,16),(7,11,14,17)],"pluck",[0,4,7,12,11,7,9,14],"#D97A74"),
 ("monsoon-window","Monsoon Window","Ambient",70,55,[(0,4,7,14),(5,9,12,16),(2,5,9,12),(7,11,14,16)],"pad",[0,7,14,9,12,7,4,2],"#488A93"),
 ("golden-hour","Golden Hour","Feel good",104,62,[(0,4,7,11),(4,7,11,14),(9,12,16,19),(5,9,12,16)],"mallet",[0,4,9,7,14,12,7,4],"#E5AC56"),
 ("moonlit-letters","Moonlit Letters","Romantic",78,58,[(0,3,7,10),(8,12,15,19),(3,7,10,14),(10,14,17,19)],"keys",[3,7,12,10,7,5,3,0],"#A9759E"),
 ("neon-bloom","Neon Bloom","Electronic",124,54,[(0,3,7,10),(10,14,17,21),(5,8,12,15),(8,12,15,19)],"pluck",[0,12,7,10,15,12,10,7],"#9674C7"),
 ("paper-planes","Paper Planes","Acoustic",98,60,[(0,4,7,14),(7,11,14,16),(9,12,16,19),(5,9,12,14)],"guitar",[0,7,4,12,9,7,5,4],"#719A79"),
 ("distant-lights","Distant Lights","Cinematic",76,55,[(0,3,7,14),(5,8,12,15),(8,12,15,19),(10,14,17,21)],"pad",[0,7,12,15,14,10,7,3],"#536B92")
]
def render(i,row):
 id,title,cat,bpm,root,prog,inst,motif,color=row
 rng=np.random.default_rng(14000+i); b=60/bpm; bars=10 if bpm<100 else 12
 dur=bars*4*b; N=int(SR*dur); mix=np.zeros((N,2),dtype=np.float64)
 def add(x,start,vol=1,pan=0):
  a=int(start*SR); z=min(N-a,len(x))
  if z>0:
   mix[a:a+z,0]+=x[:z]*vol*np.sqrt((1-pan)/2); mix[a:a+z,1]+=x[:z]*vol*np.sqrt((1+pan)/2)
 def tone(n,d,k):
  t=np.arange(int(SR*d))/SR; f=freq(n); p=2*np.pi*f*t
  if k=="pad":
   x=(np.sin(p)+.34*np.sin(2*np.pi*f*1.003*t)+.29*np.sin(2*np.pi*f*.996*t)+.08*np.sin(2*p))*(.76+.24*np.sin(2*np.pi*.55*t))
   env=np.minimum(t/.32,1)*np.minimum((d-t)/.45,1)
  elif k=="bass":
   x=np.sin(p)+.18*np.sin(2*p); env=np.minimum(t/.018,1)*np.minimum((d-t)/.09,1)*np.exp(-t*.52)
  elif k=="guitar":
   x=np.sin(p)+.36*np.sin(2*p)*np.exp(-4*t)+.18*np.sin(3*p)*np.exp(-9*t)+.11*np.sin(5*p)*np.exp(-17*t)
   env=np.minimum(t/.008,1)*np.exp(-t*3.8)*np.minimum((d-t)/.06,1)
  elif k=="mallet":
   x=np.sin(p)+.32*np.sin(2*p)*np.exp(-5*t)+.15*np.sin(3.01*p)*np.exp(-13*t)
   env=np.minimum(t/.015,1)*np.exp(-t*3)*np.minimum((d-t)/.09,1)
  elif k=="pluck":
   x=np.sin(p)+.28*np.sin(2*p)+.12*np.sin(3*p)+.07*np.sin(5*p)
   env=np.minimum(t/.014,1)*np.exp(-t*5)*np.minimum((d-t)/.075,1)
  else:
   x=np.sin(p)+.25*np.sin(2*p)*np.exp(-3*t)+.13*np.sin(3*p)*np.exp(-8*t)+.09*np.sin(4.01*p)*np.exp(-15*t)
   env=np.minimum(t/.014,1)*np.exp(-t*1.6)*np.minimum((d-t)/.08,1)
  return x*env
 def drum(kind):
  d=.28 if kind=="kick" else .17 if kind=="snare" else .08
  t=np.arange(int(SR*d))/SR
  if kind=="kick": return np.sin(2*np.pi*(51*t+6*(1-np.exp(-t*36))))*np.exp(-t*16)*np.minimum(t/.004,1)
  noise=rng.normal(0,1,len(t))
  if kind=="snare": return (.55*np.diff(noise,prepend=0)*.6+.45*np.sin(2*np.pi*174*t)*np.exp(-40*t))*np.exp(-t*23)
  return np.diff(noise,prepend=0)*.6*np.exp(-t*60)
 for bar in range(bars):
  c=prog[bar%4]; start=bar*4*b
  for j,n in enumerate(c):
   add(tone(root+n-12 if j==0 else root+n,4.05*b,"pad"),start+j*.012, .065 if inst!="pad" else .12,(-1)**j*.46)
  for beat in [0,2] if cat in ["Ambient","Cinematic","Romantic"] else [0,1.5,2.5]:
   add(tone(root+c[0]-24, min(1.3*b,(4-beat)*b),"bass"),start+beat*b,.25 if cat in ["Upbeat","Electronic"] else .15)
  # Original melodic phrases, varying rhythm, octave, direction and chord-relative transposition.
  sequence=[(0,.82),(1,.48),(1.75,.64),(2.5,.42),(3.1,.82)]
  if bar%4==1: sequence=[(.25,.55),(1.25,.35),(2,.95),(3.25,.45)]
  if bar%4==3: sequence=[(0,.65),(.75,.48),(1.6,.8),(3.2,.55)]
  if cat=="Ambient": sequence=[(.5,1.65),(2.75,1.15)]
  for j,(beat,length) in enumerate(sequence):
   m=motif[(j+2*bar)%len(motif)]
   n=root+c[0]+m+12
   while n>84: n-=12
   note=tone(n,min((4-beat)*b,length*b+(.35 if inst=="pad" else .2)),inst)
   add(note,start+beat*b,.18 if inst!="pad" else .12,(-1)**(j+bar)*.34)
   if inst in ["keys","pluck","mallet","guitar"]: add(note,start+(beat+.46)*b,.035,(-1)**(j+bar+1)*.5)
  if cat not in ["Ambient","Cinematic"]:
   for beat in ([0,1,2,3] if cat in ["Electronic","Upbeat"] else [0,2.5]):
    add(drum("kick"),start+beat*b,.38 if cat in ["Electronic","Upbeat"] else .25)
   for beat in [1,3]: add(drum("snare"),start+beat*b,.15 if cat in ["Electronic","Upbeat"] else .09,.10)
   for beat in np.arange(.5,4,.5): add(drum("hat"),start+beat*b,.055 if cat in ["Electronic","Upbeat"] else .032,(-1)**int(beat*2)*.35)
  if cat in ["Acoustic","Feel good","Chill"]:
   for j,n in enumerate(c):
    add(tone(root+n,1.1*b,"guitar" if cat=="Acoustic" else "keys"),start+j*.5*b,.11,(-1)**j*.26)
 # Light cross-channel room reflections.
 for seconds,scale in [(.032,.07),(.071,.045),(.137,.025)]:
  n=int(SR*seconds); mix[n:]+=mix[:-n,::-1]*scale
 fade=int(.18*SR); mix[:fade]*=np.linspace(0,1,fade)[:,None]; end=int(.55*SR); mix[-end:]*=np.linspace(1,0,end)[:,None]
 mix=np.tanh(1.6*mix); mix*=.88/max(np.max(np.abs(mix)),.01)
 w=P/(id+'.wav'); mp=P/(id+'.mp3')
 with wave.open(str(w),"wb") as out: out.setnchannels(2); out.setsampwidth(2); out.setframerate(SR); out.writeframes(np.int16(mix*32767).tobytes())
 subprocess.run(['ffmpeg','-loglevel','error','-y','-i',str(w),'-c:a','libmp3lame','-b:a','64k','-metadata',f'title={title}','-metadata','artist=Prangon Originals',str(mp)],check=True)
 w.unlink()
 return dict(id=id,title=title,artist="Prangon Originals",category=cat,durationMs=round(dur*1000),file=mp.name,color=color)
assets=[]
for i,row in enumerate(tracks):
 print("Rendering",row[1],flush=True); assets.append(render(i,row)); print("Ready",row[1],flush=True)
(P/'catalog.json').write_text(json.dumps(assets,indent=2)+'\n')
print(json.dumps(assets,indent=2))
