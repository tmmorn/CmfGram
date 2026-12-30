package ru.wristgram.bridge;

import java.nio.*;
import java.util.Arrays;

/** Wire format for thumbnails and metering, plus streaming PCM converter. */
final class MediaData {
 static final int SIDE=72, PIXELS=SIDE*SIDE, STEP=84;
 static String clean(String s){
  return s.replace("\ufe0f","").replace("\ufe0e","").replace("\u200d","").replaceAll("[\\x{1F3FB}-\\x{1F3FF}]","");
 }
 static byte[][] pages(java.util.List<String> pages,int index,int count,int page,boolean full,int kind){
  if(full){
   java.util.ArrayList<String> pairs=new java.util.ArrayList<>();
   for(int i=0;i<pages.size();i+=2){
    String a=pages.get(i);
    if(i+1<pages.size())a+="\n"+pages.get(i+1);
    pairs.add(a);
   }
   pages=pairs;
  }
  byte[][] frames=Reader.frames(pages,index,count,page);
  for(byte[] f:frames){if(full)f[0]=0x36;f[2]|=(byte)kind;}
  return frames;
 }
 // UTF-8 lead bytes start at C2. The unused range 80..C1 encodes Russian
 // letters at codepoint boundaries. Continuations in UTF-8 remain unmodified.
 static byte[] compact(String text){
  byte[] out=new byte[196];int at=0,safe=0;
  for(int i=0;i<text.length();){
   int cp=text.codePointAt(i);i+=Character.charCount(cp);
   if(at<=193)safe=at;
   int single=cp<128?cp:cp>=0x410&&cp<=0x44f?128+cp-0x410:cp==0x451?192:cp==0x401?193:-1;
   if(single>=0&&at<196){out[at++]=(byte)single;continue;}
   if(single<0){
    byte[] more=new String(Character.toChars(cp)).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    if(at+more.length<=196){System.arraycopy(more,0,out,at,more.length);at+=more.length;continue;}
   }
   Arrays.fill(out,safe,safe+3,(byte)'.');at=safe+3;break;
  }
  return Arrays.copyOf(out,at);
 }
 static byte[][] cached(int chat,int index,String text){
  byte[] raw=compact(text.replaceAll("[\\p{Cntrl}]+"," "));
  int count=(raw.length+79)/80;
  byte[][] out=new byte[count][];
  for(int i=0;i<count;i++){
   int n=Math.min(80,raw.length-80*i);
   out[i]=ByteBuffer.allocate(n+8).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x5e).putInt(chat)
    .put((byte)index).put((byte)i).put((byte)count).put(raw,80*i,n).array();
  }
  return out;
 }
 static int level(byte[] pcm,int n){
  long total=0;
  for(int i=0;i+1<n;i+=2){int v=(pcm[i]&255)|(pcm[i+1]<<8);total+=(long)v*v;}
  double rms=Math.sqrt(total/Math.max(1,n/2));
  return Math.min(255,(int)(Math.sqrt(Math.max(0,rms-30))*3));
 }
 static byte[] thumbnail(int[] pixels){
  if(pixels.length!=PIXELS)throw new IllegalArgumentException();
  byte[] out=new byte[PIXELS];
  for(int i=0;i<out.length;i++){
   int p=pixels[i];
   out[i]=(byte)(((((p>>>16)&255)*7+127)/255<<5)|((((p>>>8)&255)*7+127)/255<<2)|(((p&255)*3+127)/255));
  }
  return out;
 }
 static byte[] chunk(byte[] photo,int offset,int tag){
  if(photo.length!=PIXELS||offset<0||offset>=PIXELS)throw new IllegalArgumentException();
  int n=Math.min(STEP,PIXELS-offset);
  byte[] packed=new byte[STEP+4];
  int at=offset,size=4;
  while(at<PIXELS&&size<packed.length){
   int start=at++;
   while(at<PIXELS&&at-start<255&&photo[at]==photo[start])at++;
   packed[size++]=(byte)(at-start);packed[size++]=photo[start];
  }
  // A run frame must consume more pixels for the same or fewer bytes.
  if(at-offset>n||(at-offset==n&&size-4<n)){
   packed[0]=0x6b;packed[1]=(byte)tag;packed[2]=(byte)offset;packed[3]=(byte)(offset>>>8);
   return Arrays.copyOf(packed,size);
  }
  return ByteBuffer.allocate(n+4).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x67).put((byte)tag)
      .putShort((short)offset).put(photo,offset,n).array();
 }
 static int span(byte[] frame){
  if(frame[0]==0x67)return frame.length-4;
  int n=0;for(int i=4;i<frame.length;i+=2)n+=frame[i]&255;
  return n;
 }
 static String[] unpack(String line){
  String[] p=line.split("[|]",3);
  if(p.length==3&&p[2].length()>1&&p[2].charAt(1)=='|'&&"iode".indexOf(p[2].charAt(0))>=0)p[2]=p[2].substring(2);
  if(p.length==3&&(p[1].isEmpty()||p[1].equals("voice")||p[1].equals("photo")))return p;
  int sep=line.indexOf('|');return new String[]{"","",""+line.substring(sep+1)};
 }
 static final class PCM {
  private int phase;
  private long sum;
  private int samples;
  int seconds;
  byte[] convert(ByteBuffer b,int rate,int channels,boolean floats){
   if(rate<8000||rate>96000||channels<1||channels>2)throw new IllegalArgumentException();
   int frame=(floats?4:2)*channels;
   b.order(ByteOrder.LITTLE_ENDIAN);
   byte[] out=new byte[(int)((b.remaining()/frame*16000L/rate+2)*2)];
   int n=0;
   while(b.remaining()>=frame){
    int mixed=0;
    for(int i=0;i<channels;i++)mixed+=floats?(int)(Math.max(-1f,Math.min(1f,b.getFloat()))*32767f):b.getShort();
    sum+=mixed/channels;samples++;phase+=16000;
    if(phase>=rate){
     int v=(int)(sum/samples);
     do{out[n++]=(byte)v;out[n++]=(byte)(v>>8);phase-=rate;}while(phase>=rate);
     sum=0;samples=0;
    }
   }
   seconds+=n/2;
   if(seconds>180*16000)throw new IllegalArgumentException("duration");
   return Arrays.copyOf(out,n);
  }
 }
}
