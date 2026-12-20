import ctypes, numpy as np, subprocess, sys, random, os, glob
lib = ctypes.CDLL(os.path.abspath('libsideinfo.so'))
def side(path):
    d=open(path,'rb').read(); buf=(ctypes.c_int*(10*200000))()
    n=lib.qs_sideinfo(d,len(d),buf,200000)
    return np.frombuffer(buf,dtype=np.int32,count=n*10).reshape(n,10).copy()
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
def side_db(s, mode):
    gg=np.maximum(s[:,4],s[:,7]).astype(float)
    return 1.5*gg
AUD=os.path.expanduser('~/qasr/audio'); random.seed(int(sys.argv[3]) if len(sys.argv)>3 else 7)
tot=dict(ref=0,got=0,hit=0); errs=[]
for r in sys.argv[1].split(','):
    rt=dict(ref=0,got=0,hit=0); rerr=[]
    for f in random.sample(sorted(glob.glob(f'{AUD}/{r}_*.mp3')),int(sys.argv[2])):
        s=side(f)
        if len(s)<8: continue
        hop=576/s[0,2]*1000
        A=detect(pcm_db(pcm(f)),20.0); B=detect(side_db(s,0),hop)
        rt['ref']+=len(A); rt['got']+=len(B)
        for a in A:
            m=[b for b in B if b[0]<a[1] and b[1]>a[0]]
            if m:
                rt['hit']+=1; b=min(m,key=lambda b:abs(b[0]-a[0])); rerr += [b[0]-a[0], b[1]-a[1]]
    errs+=rerr
    for k in tot: tot[k]+=rt[k]
    e=np.abs(rerr) if rerr else np.array([0])
    print(f"{r:30s} pauses ref={rt['ref']} side={rt['got']} matched={rt['hit']}  recall={rt['hit']/max(1,rt['ref']):.2f} prec~={rt['hit']/max(1,rt['got']):.2f}  edge err median={np.median(e):.0f}ms p90={np.percentile(e,90):.0f}ms")
