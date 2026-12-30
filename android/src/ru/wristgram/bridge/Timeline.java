package ru.wristgram.bridge;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** One encrypted packet per preview. A separate request retrieves unabridged text. */
final class Timeline {
 static final int OUT=1, EDIT=2, DELETE=4;
 static int flags(String line){
  String[] p=line.split("[|]",4);
  if(p.length<4)return 0;
  switch(p[2]){
   case "e":return OUT|EDIT|DELETE;
   case "d":return OUT|DELETE;
   case "o":return OUT;
   default:return 0;
  }
 }
 static String body(String line){
  String s=MediaData.unpack(line)[2];
  int start=s.indexOf(" - ");
  return start<0?"":s.substring(start+3);
 }
 static boolean allowed(String line,int id,int action){
  if(id<=0||!line.startsWith(id+"|")||(flags(line)&action)==0)return false;
  if(action==DELETE)return true;
  String s=body(line);
  return action==EDIT&&!s.trim().isEmpty()&&s.getBytes(StandardCharsets.UTF_8).length<=234&&s.codePointCount(0,s.length())<=147;
 }
 static String trim(String s,int chars,int bytes){
  if(s.codePointCount(0,s.length())<=chars&&s.getBytes(StandardCharsets.UTF_8).length<=bytes)return s;
  return new String(Protocol.utf8(s.substring(0,s.offsetByCodePoints(0,Math.min(chars-3,s.codePointCount(0,s.length())))),bytes-3),StandardCharsets.UTF_8)+"...";
 }
 static byte[] frame(String line,int id,int i,int count,boolean first,boolean newestEdge){
  String raw=MediaData.clean(MediaData.unpack(line)[2]).replaceAll("\\s+"," ");
  int dash=raw.indexOf(" - ");
  String title=dash<0?"":raw.substring(0,dash);
  if(title.endsWith(" Собеседник"))title=title.substring(0,title.length()-" Собеседник".length());
  title=trim(title,17,30);
  String text=dash<0?raw:raw.substring(dash+3);
  String snippet=title+"\n"+trim(text,36,80-title.getBytes(StandardCharsets.UTF_8).length);
  byte[] data=snippet.getBytes(StandardCharsets.UTF_8);
  return ByteBuffer.allocate(8+data.length).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x72)
    .put((byte)i).put((byte)(count|(newestEdge?128:0))).put((byte)(flags(line)|(first?8:0)))
    .putInt(id).put(data).array();
 }
}
