package ru.wristgram.bridge;
import android.media.*;
import java.io.*;
import java.nio.*;
/** Android Opus encoder, one packet per Ogg page. All buffers are in RAM. */
final class VoiceNote {
 static byte[] encode(byte[] pcm)throws Exception{
  MediaCodec enc=MediaCodec.createEncoderByType("audio/opus");
  try{
   MediaFormat format=MediaFormat.createAudioFormat("audio/opus",16000,1);
   format.setInteger(MediaFormat.KEY_BIT_RATE,24000);
   enc.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
   enc.start();
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   int serial=new java.security.SecureRandom().nextInt(),seq=0;
   page(out,ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN).put("OpusHead".getBytes("US-ASCII")).put((byte)1).put((byte)1).putShort((short)312).putInt(16000).putShort((short)0).put((byte)0).array(),serial,seq++,2,0);
   page(out,ByteBuffer.allocate(23).order(ByteOrder.LITTLE_ENDIAN).put("OpusTags".getBytes("US-ASCII")).putInt(7).put("CmfGram".getBytes("US-ASCII")).putInt(0).array(),serial,seq++,0,0);
   int pos=0,frames=0;boolean done=false;byte[] last=null;
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   long until=android.os.SystemClock.elapsedRealtime()+20000;
   while(true){
    if(Thread.interrupted()||android.os.SystemClock.elapsedRealtime()>until)throw new InterruptedIOException();
    if(!done){
     int i=enc.dequeueInputBuffer(2000);
     if(i>=0){
      ByteBuffer b=enc.getInputBuffer(i);b.clear();
      int n=Math.min(640,Math.max(0,pcm.length-pos));
      done=pos>=pcm.length+208;
      if(!done){if(n>0)b.put(pcm,pos,n);while(b.position()<640)b.put((byte)0);}
      enc.queueInputBuffer(i,0,done?0:640,pos*1000000L/32000,done?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
      pos+=640;
     }
    }
    int i=enc.dequeueOutputBuffer(info,done?5000:0);
    if(i<0)continue;
    if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
     if(last!=null)page(out,last,serial,seq++,0,++frames*960L);
     ByteBuffer b=enc.getOutputBuffer(i);b.position(info.offset);last=new byte[info.size];b.get(last);
    }
    enc.releaseOutputBuffer(i,false);
    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
   }
   if(last==null)throw new IOException();
   page(out,last,serial,seq,4,Math.max(frames*960L+1,Math.min((frames+1)*960L,pcm.length*3L/2+312)));
   if(out.size()>450000)throw new IOException();
   return out.toByteArray();
  }finally{enc.release();}
 }
 static void page(ByteArrayOutputStream o,byte[] a,int serial,int seq,int flags,long time)throws IOException{
  int n=a.length/255+1;
  ByteBuffer b=ByteBuffer.allocate(27+n+a.length).order(ByteOrder.LITTLE_ENDIAN);
  b.putInt(0x5367674f).put((byte)0).put((byte)flags).putLong(time).putInt(serial).putInt(seq).putInt(0).put((byte)n);
  for(int i=0;i<n;i++)b.put((byte)Math.min(255,a.length-255*i));
  b.put(a);int crc=0;
  for(byte z:b.array()){crc^=(z&255)<<24;for(int j=0;j<8;j++)crc=(crc<<1)^(crc<0?0x04c11db7:0);}
  b.putInt(22,crc);o.write(b.array());
 }
}
