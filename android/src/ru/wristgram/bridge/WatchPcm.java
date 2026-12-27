package ru.wristgram.bridge;
final class WatchPcm {
 private static final int[] STEP={
    7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97,
    107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
    876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871,
    5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623,
    27086, 29794, 32767,
}, DELTA={-1,-1,-1,-1,2,4,6,8};
 private int expected;
 boolean complete(byte[] b){return b.length==3&&expected==((b[1]&255)|((b[2]&255)<<8));}
 int decode(byte[] b,byte[] out){
  if(b.length!=89||b[0]!=97||(b[5]&255)>88||expected!=((b[1]&255)|((b[2]&255)<<8)))return -1;
  expected=(expected+1)&65535;
  int v=(b[3]&255)|(b[4]<<8),idx=b[5],n=0;
  for(int i=0;i<166;i++){
   int c=(b[6+i/2]>>((i&1)*4))&15,step=STEP[idx],d=step>>3;
   if((c&4)!=0)d+=step;if((c&2)!=0)d+=step>>1;if((c&1)!=0)d+=step>>2;
   idx=Math.max(0,Math.min(88,idx+DELTA[c&7]));
   int x=Math.max(-32768,Math.min(32767,v+((c&8)==0?d:-d))),mid=(x+v)/2;
   out[n++]=(byte)mid;out[n++]=(byte)(mid>>8);out[n++]=(byte)x;out[n++]=(byte)(x>>8);v=x;
  }
  return n;
 }
}
