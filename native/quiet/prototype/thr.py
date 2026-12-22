import sys,random,glob,os,numpy as np
sys.argv=['x','none','0']
import evalq, evalpause
from evalpause import pcm,pcm_db
AUD=os.path.expanduser('~/qasr/audio')
R='Minshawy_Murattal_128kbps,Husary_64kbps,Alafasy_128kbps,Hani_Rifai_192kbps,Abdul_Basit_Murattal_64kbps,Saood_ash-Shuraym_128kbps,Abdurrahmaan_As-Sudais_192kbps'.split(',')
data=[]
for r in R:
    random.seed(23); 
    for f in random.sample(sorted(glob.glob(f'{AUD}/{r}_*.mp3')),30):
        evalpause.QUIET=-20; A=evalpause.detect(pcm_db(pcm(f)),20.0)
        q,rate=evalq.levels(f,4000); data.append((r,A,q,rate,evalq.levels.trim))
for thr in (-20,-19,-18.5,-18):
    evalpause.QUIET=thr; out=[]
    for r in R:
        t=h=g=0
        for rr,A,q,rate,trim in data:
            if rr!=r: continue
            hop=576/rate*1000; sh=0.8*hop-trim
            B=[[a+sh,b+sh] for a,b in evalpause.detect(q,hop)]
            # ignore verse-opening silence (before first voice) in scoring
            A2=[a for a in A if a[0]>300]; B2=[b for b in B if b[0]>300]
            t+=len(A2); g+=len(B2); h+=sum(1 for a in A2 if any(b[0]<a[1] and b[1]>a[0] for b in B2))
        out.append(f"{r[:8]} R{h/max(1,t):.2f}/P{h/max(1,g):.2f}")
    print(thr, '  '.join(out))
