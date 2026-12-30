package ru.wristgram.bridge;
import java.util.*;
import java.util.regex.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

final class Extras {
 static final String[] EMOJI={"👍","❤","🔥","😂","👏","👎","remove","😍","🎉","🤔","😱","😭","🙏","👌","💯","🤝","⚡","💔"};
 static final String RULES="экстра грамм = exteraGram\nси эм эф грам = CmfGram\nтелеграмм = Telegram\nвай фай = Wi-Fi\nблютуз = Bluetooth";
 static String replace(String text,String rules){
   Map<String,String> words=new LinkedHashMap<>();
   for(String line:rules.split("\\n")){
     int i=line.indexOf('=');
     if(i<1)continue;
     String k=line.substring(0,i).trim().toLowerCase(Locale.ROOT),v=line.substring(i+1).trim();
     if(!k.isEmpty()&&!v.isEmpty()&&k.length()<=80&&v.length()<=100&&words.size()<64)words.put(k,v);
   }
   if(words.isEmpty())return text;
   List<String> keys=new ArrayList<>(words.keySet());keys.sort((a,b)->b.length()-a.length());
   StringBuilder pattern=new StringBuilder("(?<![\\p{L}\\p{N}_])(?:");
   for(String k:keys)pattern.append(Pattern.quote(k)).append('|');
   pattern.setLength(pattern.length()-1);pattern.append(")(?![\\p{L}\\p{N}_])");
   Matcher m=Pattern.compile(pattern.toString(),Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(text);
   StringBuffer result=new StringBuffer();
   while(m.find()){
     String val=words.get(m.group().toLowerCase(Locale.ROOT));
     m.appendReplacement(result,Matcher.quoteReplacement(val==null?m.group():val));
   }
   m.appendTail(result);return result.toString();
 }
 static boolean valid(String rules){
  int count=0;for(String line:rules.split("\\n")){
    if(line.trim().isEmpty())continue;
    int i=line.indexOf('=');if(i<1||++count>64)return false;
    String k=line.substring(0,i).trim(),v=line.substring(i+1).trim();
    if(k.isEmpty()||v.isEmpty()||k.length()>80||v.length()>100)return false;
  }return true;
 }
 static long alias(String seed,String id){
   try{return ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(("chat/"+seed+"/"+id).getBytes(StandardCharsets.UTF_8))).getLong()|1L;}
   catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 static int light(int c){return (c>>16)*3+((c>>8)&255)*6+(c&255);}
 // 16 x 16 thumbnail, four per-image RGB565 colours and 2 bits per pixel.
 static byte[] pack(String hex){
   if(hex.length()!=1536)return new byte[0];
   try{
    Integer[] pixels=new Integer[256];
    for(int i=0;i<256;i++)pixels[i]=Integer.parseInt(hex.substring(i*6,i*6+6),16);
    Integer[] sorted=pixels.clone();Arrays.sort(sorted,(a,b)->light(a)-light(b));
    byte[] data=new byte[72];int[] colors=new int[4];
    for(int k=0;k<4;k++){
     int r=0,g=0,b=0;
     for(int j=0;j<64;j++){int c=sorted[k*64+j];r+=c>>16;g+=(c>>8)&255;b+=c&255;}
     r/=64;g/=64;b/=64;colors[k]=(r<<16)|(g<<8)|b;
     int v=((r>>3)<<11)|((g>>2)<<5)|(b>>3);
     data[2*k]=(byte)v;data[2*k+1]=(byte)(v>>8);
    }
    for(int i=0;i<256;i++){
     int best=0,min=Integer.MAX_VALUE,c=pixels[i];
     for(int k=0;k<4;k++){int t=colors[k],r=(t>>16)-(c>>16),g=((t>>8)&255)-((c>>8)&255),b=(t&255)-(c&255);
      int score=r*r+g*g+b*b;if(score<min){min=score;best=k;}}
     data[8+i/4]|=(byte)(best<<((i%4)*2));
    }return data;
   }catch(RuntimeException invalid){return new byte[0];}
 }
 static byte[] meta(int id,long alias,int unread,boolean draft,byte[] face){
  return ByteBuffer.allocate(16+face.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x58).putInt(id).putLong(alias)
   .putShort((short)Math.min(65535,Math.max(0,unread))).put((byte)(draft?1:0)).put(face).array();
 }
}
