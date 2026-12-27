package ru.wristgram.bridge;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Hard limits on both row width and the encoded bytes reassembled in watch RAM. */
final class Reader {
 static final int COLS=21, ROWS=6, BYTES=234;
 static List<String> pages(String raw){
  String text=raw.replace("\r\n","\n").replace('\r','\n').replace('\t',' ');
  List<String> pages=new ArrayList<>();
  StringBuilder page=new StringBuilder();
  int rows=0,bytes=0,start=0;
  while(start<text.length()){
   int end=start,lastSpace=-1;
   for(int i=0;i<COLS&&end<text.length();i++){
    int c=text.codePointAt(end);
    if(c=='\n')break;
    if(c==' ')lastSpace=end;
    end+=Character.charCount(c);
   }
   if(end<text.length()&&text.charAt(end)!='\n'&&text.charAt(end)!=' '&&lastSpace>start)end=lastSpace;
   String line=text.substring(start,end);
   int n=line.getBytes(StandardCharsets.UTF_8).length;
   if(rows==ROWS||bytes+n+1>BYTES){
    pages.add(page.toString());page.setLength(0);bytes=0;rows=0;
   }
   if(rows>0){page.append('\n');bytes++;}
   page.append(line);bytes+=n;rows++;
   start=end;
   if(start<text.length()&&(text.charAt(start)=='\n'||text.charAt(start)==' '))start++;
  }
  if(rows!=0||pages.isEmpty())pages.add(page.toString());
  return pages;
 }
 static byte[][] frames(List<String> pages,int index,int count,int page){
  if(page<0||page>=pages.size()||pages.size()>65535||index<0||index>=count||count>12)throw new IllegalArgumentException();
  byte[] b=pages.get(page).getBytes(StandardCharsets.UTF_8);
  int chunks=Math.max(1,(b.length+77)/78);
  byte[][] frames=new byte[chunks][];
  for(int i=0;i<chunks;i++){
   int n=Math.min(78,b.length-i*78);
   frames[i]=ByteBuffer.allocate(9+n).order(ByteOrder.LITTLE_ENDIAN).put((byte)0x34).put((byte)index).put((byte)count).put((byte)i).put((byte)chunks).putShort((short)page).putShort((short)pages.size()).put(b,i*78,n).array();
  }
  return frames;
 }
}
