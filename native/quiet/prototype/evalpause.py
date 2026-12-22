"""Shared helpers: ffmpeg-decoded PCM and the app's EnglishPauses rules, in numpy."""
import numpy as np, subprocess
def pcm(path):
    raw=subprocess.run(['ffmpeg','-v','quiet','-i',path,'-ac','1','-ar','8000','-f','f32le','-'],capture_output=True).stdout
    return np.frombuffer(raw,dtype=np.float32)
QUIET=-20;MIN=180;BRIDGE=80;MED=70.0
def detect(db,hop):
    h=len(db)
    if h<4: return []
    half=max(1,int(MED/hop/2)); ref=np.sort(db)[int((h-1)*0.95)]
    pad=np.concatenate([np.full(half,db[0]),db,np.full(half,db[-1])])
    sm=np.array([np.median(pad[i:i+2*half+1]) for i in range(h)])-ref
    runs=[];i=0
    while i<h:
        if sm[i]<QUIET:
            j=i
            while j<h and sm[j]<QUIET: j+=1
            a=round(i*hop);b=round(j*hop)
            if runs and a-runs[-1][1]<=BRIDGE: runs[-1][1]=b
            else: runs.append([a,b])
            i=j
        else: i+=1
    return [r for r in runs if r[1]-r[0]>=MIN]
def pcm_db(x,hopn=160):
    h=len(x)//hopn; return 10*np.log10(np.mean(x[:h*hopn].reshape(h,hopn)**2,axis=1)+1e-12)
