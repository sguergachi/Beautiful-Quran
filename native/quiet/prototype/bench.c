/* CPU of the partial decode vs a full minimp3 decode.
 * cc -O2 -o bench bench.c fulldec.c ../src/quiet.c -I../include -I../third_party/minimp3 -lm
 * ./bench "$HOME/qasr/audio/Minshawy_Murattal_128kbps_002*.mp3" 100 */
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <time.h>
#include <glob.h>
int qs_levels(const uint8_t*,int,float*,int,int*,int,int*);
int full_decode(const uint8_t*,int);
static double now(){struct timespec t;clock_gettime(CLOCK_PROCESS_CPUTIME_ID,&t);return t.tv_sec+t.tv_nsec*1e-9;}
int main(int argc,char**argv){
  glob_t g; glob(argv[1],0,0,&g); int N=g.gl_pathc<atoi(argv[2])?g.gl_pathc:atoi(argv[2]);
  uint8_t**buf=malloc(N*sizeof*buf); int*len=malloc(N*sizeof*len);
  for(int i=0;i<N;i++){FILE*f=fopen(g.gl_pathv[i*(g.gl_pathc/N)],"rb");fseek(f,0,2);len[i]=ftell(f);rewind(f);buf[i]=malloc(len[i]);fread(buf[i],1,len[i],f);fclose(f);}
  float*o=malloc(4*400000); int r,t; double audio=0;
  double a=now(); for(int i=0;i<N;i++){int k=qs_levels(buf[i],len[i],o,400000,&r,4000,&t); audio+=k*576.0/r;} double qs=now()-a;
  a=now(); long s=0; for(int i=0;i<N;i++) s+=full_decode(buf[i],len[i]); double fd=now()-a;
  printf("%d files, %.0f s audio | partial: %.1f ms CPU (%.0fx realtime: %.2f ms per audio-minute) | full decode: %.1f ms (%.0fx realtime) | ratio %.1fx\n",
    N,audio,qs*1e3,audio/qs,qs*1e3/(audio/60),fd*1e3,audio/fd,fd/qs);
}
