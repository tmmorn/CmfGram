package ru.wristgram.bridge;

import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.os.*;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Process an already authorised, read-only file handle. No shared storage permission. */
final class Incoming {
 private static final AtomicBoolean active=new AtomicBoolean();
 private final ChatProvider.Job request;
 final boolean photo;
 volatile byte[] image;
 volatile String transcript="",failure="";
 volatile boolean done,cancelled;
 private Thread worker;
 Incoming(Context c,ChatProvider.Job j,boolean play){
  request=j;photo="photo".equals(j.op);
  if(!active.compareAndSet(false,true)){failure=Lang.t("Подожди и повтори","Please retry");j.close();done=true;return;}
  worker=new Thread(()->{
   try(ParcelFileDescriptor fd=j.file){
    if(fd==null||fd.getStatSize()<=0||fd.getStatSize()>(photo?16:5)*1024L*1024)throw new IOException();
    check();
    if(photo)image=picture(fd.getFileDescriptor());
    else if(play)Headphones.play(c,fd.getFileDescriptor(),this);
    else transcript=listen(c.getApplicationContext(),fd.getFileDescriptor());
    check();
   }catch(Exception|LinkageError|OutOfMemoryError e){failure=play?Lang.t("Проверь наушники","Check headphones"):photo?Lang.t("Открой фото в чате","Open photo in chat"):Lang.t("Не удалось распознать","Transcription failed");}
   finally{request.file=null;active.set(false);done=true;}
  },"CmfGram-media");
  worker.start();
 }
 void cancel(){cancelled=true;if(worker!=null)worker.interrupt();}
 void check()throws InterruptedException{
  if(cancelled||Thread.interrupted()||!ChatProvider.selected(request.peer))throw new InterruptedException();
 }
 static byte[] picture(FileDescriptor fd)throws Exception{
  BitmapFactory.Options opt=new BitmapFactory.Options();opt.inJustDecodeBounds=true;
  BitmapFactory.decodeFileDescriptor(fd,null,opt);
  int w=opt.outWidth,h=opt.outHeight;
  if(w<=0||h<=0||w>20000||h>20000)throw new IOException();
  opt.inJustDecodeBounds=false;opt.inSampleSize=1;
  while(Math.max(w,h)/opt.inSampleSize>360)opt.inSampleSize*=2;
  Bitmap src=BitmapFactory.decodeFileDescriptor(fd,null,opt);
  if(src==null)throw new IOException();
  final int s=MediaData.SIDE;
  Bitmap dest=Bitmap.createBitmap(s,s,Bitmap.Config.ARGB_8888);
  try{
   Canvas canvas=new Canvas(dest);
   float k=(float)s/Math.max(w,h),dx=(s-k*w)*.5f,dy=(s-k*h)*.5f;
   canvas.drawBitmap(src,null,new RectF(dx,dy,s-dx,s-dy),new Paint(Paint.FILTER_BITMAP_FLAG));
   int[] pixels=new int[s*s];dest.getPixels(pixels,0,s,0,0,s,s);
   return MediaData.thumbnail(pixels);
  }finally{dest.recycle();src.recycle();}
 }
 private String listen(Context context,FileDescriptor fd)throws Exception{
  MediaExtractor ext=new MediaExtractor();
  MediaCodec dec=null;
  try(LocalSpeech speech=new LocalSpeech(context)){
   ext.setDataSource(fd);
   int idx=0;
   while(idx<ext.getTrackCount()&&!ext.getTrackFormat(idx).getString(MediaFormat.KEY_MIME,"").startsWith("audio/"))idx++;
   if(idx>=ext.getTrackCount())throw new IOException();
   MediaFormat fmt=ext.getTrackFormat(idx);
   if(fmt.getLong(MediaFormat.KEY_DURATION,0)>180000000L){failure=Lang.t("Дольше 3 минут","Over 3 minutes");return "";}
   String mime=fmt.getString(MediaFormat.KEY_MIME);
   if(!"audio/opus".equals(mime)&&!"audio/mp4a-latm".equals(mime)&&!"audio/vorbis".equals(mime))throw new IOException();
   check();ext.selectTrack(idx);
   dec=MediaCodec.createDecoderByType(mime);dec.configure(fmt,null,null,0);dec.start();
   MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
   boolean eos=false;MediaData.PCM pcm=new MediaData.PCM();
   long until=SystemClock.elapsedRealtime()+85000;
   while(true){
    check();if(SystemClock.elapsedRealtime()>until)throw new IOException();
    if(!eos){
     int i=dec.dequeueInputBuffer(5000);
     if(i>=0){
      ByteBuffer input=dec.getInputBuffer(i);input.clear();
      int n=ext.readSampleData(input,0);eos=n<0;
      dec.queueInputBuffer(i,0,Math.max(n,0),eos?0:ext.getSampleTime(),eos?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
      if(!eos)ext.advance();
     }
    }
    int o=dec.dequeueOutputBuffer(info,5000);
    if(o<0)continue;
    try{
     if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
      MediaFormat format=dec.getOutputFormat(o);
      int enc=format.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT);
      if(enc!=AudioFormat.ENCODING_PCM_16BIT&&enc!=AudioFormat.ENCODING_PCM_FLOAT)throw new IOException();
      ByteBuffer buf=dec.getOutputBuffer(o);
      buf.limit(info.offset+info.size);buf.position(info.offset);
      byte[] data=pcm.convert(buf,format.getInteger(MediaFormat.KEY_SAMPLE_RATE),format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),enc==AudioFormat.ENCODING_PCM_FLOAT);
      speech.accept(data,data.length);
     }
    }finally{dec.releaseOutputBuffer(o,false);}
    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
   }
   String result=speech.finish();
   if(result.isEmpty())failure=Lang.t("Нет речи","No speech");
   return speech.lang==null?Speech.format(result):result;
  }finally{if(dec!=null)dec.release();ext.release();}
 }
}
