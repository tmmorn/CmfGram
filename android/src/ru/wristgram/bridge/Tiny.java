package ru.wristgram.bridge;
import com.sun.jna.*;
import android.content.Context;
import java.io.*;
import java.util.zip.GZIPInputStream;
import org.json.*;

final class Tiny {
 public interface Api extends Library {
  Pointer tinyasr_load_file(String path,String vad,byte[] error,long len);
  void tinyasr_set_threads(Pointer model,int n);
  Pointer tinyasr_file_new(Pointer model,String lang,int beam,byte[] error,long len);
  void tinyasr_file_push(Pointer f,float[] pcm,long samples);
  void tinyasr_file_finish(Pointer f);
  Pointer tinyasr_file_next(Pointer f);
  void tinyasr_file_free(Pointer f);
 }
 private static Api api;
 private static Pointer model;
 static int choice(Context c){
  android.content.SharedPreferences p=c.getSharedPreferences("bridge",0);
  return p.getInt("engine",p.getBoolean("giga",true)?0:3);
 }
 private static String asset(Context c,String name)throws IOException{
  File file=new File(c.getCacheDir(),name+"-23");
  if(!file.isFile()){
   File tmp=File.createTempFile("asr",".part",c.getCacheDir());
   try{
    try(InputStream in=new GZIPInputStream(c.getAssets().open(name+".pack"));OutputStream out=new FileOutputStream(tmp)){
     byte[] block=new byte[65536];int n;
     while((n=in.read(block))>0)out.write(block,0,n);
    }
    if(!tmp.renameTo(file))throw new IOException(name);
   }finally{tmp.delete();}
  }
  return file.getPath();
 }
 static synchronized void load(Context c)throws IOException{
  if(model!=null)return;
  api=Native.load(new File(c.getApplicationInfo().nativeLibraryDir,"libtinyasr.so").getPath(),Api.class);
  byte[] error=new byte[512];
  model=api.tinyasr_load_file(asset(c,"tiny-ru-en"),asset(c,"tiny-vad"),error,error.length);
  if(model==null)throw new IOException(Native.toString(error));
  api.tinyasr_set_threads(model,2);
 }
 static synchronized String decode(String lang,float[] samples)throws Exception{
  byte[] error=new byte[512];
  Pointer f=api.tinyasr_file_new(model,lang,4,error,error.length);
  if(f==null)throw new IOException(Native.toString(error));
  try{
   api.tinyasr_file_push(f,samples,samples.length);
   api.tinyasr_file_finish(f);
   StringBuilder text=new StringBuilder();Pointer chunk;
   while((chunk=api.tinyasr_file_next(f))!=null){
    JSONArray parts=new JSONArray(chunk.getString(0,"UTF-8"));
    for(int i=0;i<parts.length();i++){
     JSONObject part=parts.getJSONObject(i);
     if(text.length()>0&&!part.optBoolean("join"))text.append(' ');
     text.append(part.optString("text"));
    }
   }
   return text.toString().trim();
  }finally{api.tinyasr_file_free(f);}
 }
}
