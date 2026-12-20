import ctypes, numpy as np, subprocess, sys, random, os, glob, time
from evalpause import detect, pcm, pcm_db
# Desktop build: cmake -S native/quiet -B build/quiet && cmake --build build/quiet
LIB=os.environ.get('QUIET_LIB', os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../build/quiet/libquiet.so'))
lib=ctypes.CDLL(LIB)
def levels(path, band=4000):
    d=open(path,'rb').read(); out=(ctypes.c_float*400000)(); rate=ctypes.c_int(); trim=ctypes.c_int()
    n=lib.qs_levels(d,len(d),out,400000,ctypes.byref(rate),band,ctypes.byref(trim))
    levels.trim=trim.value/rate.value*1000
    return np.frombuffer(out,dtype=np.float32,count=n).copy(), rate.value
AUD=os.path.expanduser('~/qasr/audio'); random.seed(int(sys.argv[3]) if len(sys.argv)>3 else 7)
OFF=float(sys.argv[4]) if len(sys.argv)>4 else 0.0
if sys.argv[1]=='offset':
    # find best time offset (ms) of granule series vs PCM 20ms dB
    for r in ['Minshawy_Murattal_128kbps','Husary_64kbps','Alafasy_128kbps','Hani_Rifai_192kbps']:
        res=[]
        for f in random.sample(sorted(glob.glob(f'{AUD}/{r}_*.mp3')),6):
            q,rate=levels(f); hop=576/rate*1000; ref=pcm_db(pcm(f))
            t=np.arange(len(ref))*20+10
            best=None
            for off in range(-80,81,5):
                qi=np.interp(t,np.arange(len(q))*hop+hop/2+off-levels.trim,q)
                c=np.corrcoef(qi,ref)[0,1]
                if best is None or c>best[0]: best=(c,off)
            res.append(best)
        print(r,[f"{c:.3f}@{o}" for c,o in res])
    sys.exit()
tot=[0,0,0]
for r in sys.argv[1].split(','):
    rt=[0,0,0]; rerr=[]
    for f in random.sample(sorted(glob.glob(f'{AUD}/{r}_*.mp3')),int(sys.argv[2])):
        q,rate=levels(f); hop=576/rate*1000
        A=detect(pcm_db(pcm(f)),20.0)
        B=[[a+0.8*hop-levels.trim,b+0.8*hop-levels.trim] for a,b in detect(q,hop)]
        rt[0]+=len(A); rt[1]+=len(B)
        for a in A:
            m=[b for b in B if b[0]<a[1] and b[1]>a[0]]
            if m:
                rt[2]+=1; b=min(m,key=lambda b:abs(b[0]-a[0])); rerr+=[b[0]-a[0],b[1]-a[1]]
    e=np.abs(rerr) if rerr else np.array([0])
    print(f"{r:30s} ref={rt[0]} new={rt[1]} matched={rt[2]} recall={rt[2]/max(1,rt[0]):.2f} prec~={rt[2]/max(1,rt[1]):.2f} edge err med={np.median(e):.0f}ms p90={np.percentile(e,90):.0f}ms bias={np.mean(rerr) if rerr else 0:.0f}ms")
