package ru.wristgram.bridge;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
public class ReadingTest {
 static void require(boolean v){if(!v)throw new AssertionError();}
 static void check(String msg)throws Exception{
  List<String> pages=Reader.pages(msg);
  StringBuilder all=new StringBuilder();int i=0;
  for(String p:pages){
   String[] lines=p.split("\n",-1);
   require(lines.length<=6);
   for(String l:lines)require(l.codePointCount(0,l.length())<=21);
   require(p.getBytes(StandardCharsets.UTF_8).length<=234);
   ByteArrayOutputStream data=new ByteArrayOutputStream();
   for(byte[] b:Reader.frames(pages,0,1,i++)){require(b.length<=89&&b[0]==0x34);data.write(b,9,b.length-9);}
   require(new String(data.toByteArray(),StandardCharsets.UTF_8).equals(p));all.append(p);
  }
  require(msg.replaceAll("\\s","").equals(all.toString().replaceAll("\\s","")));
 }
 public static void main(String[] args)throws Exception{
  String text="Сегодня проверяем чтение длинных сообщений. ".repeat(128)+"Конец сообщения.";
  for(String msg:List.of(text,"Й".repeat(4096),"abc 1234567890 ".repeat(4000),"🏔".repeat(2300),"первая\n\nвторая\n".repeat(215),"\n","","a","   ","Привет. ".repeat(10)))check(msg);
  List<String> pages=Reader.pages(text);
  List<String> out=new ArrayList<>();
  for(int n=0;n<3;n++)for(byte[] b:Reader.frames(pages,0,3,n))out.add(n+" "+Protocol.hex(b));
  Files.write(Path.of(args[0]),out);
  System.out.println("Full message + Unicode + byte/line limits PASS, "+text.length()+" chars / "+pages.size()+" pages");
  Route anon=new Route(22,7,"","Bluetooth"),anonIn=new Route(21,7,"","BT input");
  Route cmf=new Route(7,7,"11:22:33:44:55:66","CMF Watch 3 Pro");
  Route other=new Route(9,7,"77:22:33:44:55:66","Headphones");
  require(Route.choose(List.of(anon),"","")==null);
  require(Route.choose(List.of(cmf,other),"","")==cmf);
  require(Route.choose(List.of(anon),anon.token(),"")==anon);
  require(Route.choose(List.of(other),anon.token(),"")==null);
  require(Route.input(anon,List.of(anon),List.of(anonIn),true)==anonIn);
  require(Route.input(anon,List.of(anon),List.of(anonIn),false)==null);
  require(Route.input(anon,List.of(anon,other),List.of(anonIn),true)==null);
  require(Route.input(cmf,List.of(cmf),List.of(other),true)==null);
  require(Route.input(cmf,List.of(cmf),List.of(cmf),false)==cmf);
  System.out.println("Bluetooth selection, masked input, mismatch and ambiguity PASS");
 }
}
