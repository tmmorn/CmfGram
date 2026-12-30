package ru.wristgram.bridge;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.*;
import java.util.*;
public class TimelineTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args)throws Exception {
  List<String> peers=Arrays.asList("Саша","Alex");
  check(Arrays.equals(Quick.parse("Напиши Саше, буду через пять минут",peers),new String[]{"0","буду через пять минут"}));
  check(Arrays.equals(Quick.parse("Message Alex: hello",peers),new String[]{"1","hello"}));
  check(Quick.parse("Напиши Саше, привет",Arrays.asList("Саша","Саша"))[0].equals("-1"));
  check(Quick.parse("Message Unknown go",peers)[0].equals("-1"));
  check(Quick.parse("Что напишешь?",peers)==null);
  String body="Да, читал | завтра - напомни";
  String line="48||e|15:22 Я - "+body;
  check(Timeline.body(line).equals(body));
  check(Timeline.allowed(line,48,Timeline.EDIT)&&Timeline.allowed(line,48,Timeline.DELETE));
  check(!Timeline.allowed(line,47,Timeline.EDIT));
  check(!Timeline.allowed("48||i|14:00 Я - сообщение",48,Timeline.DELETE));
  check(!Timeline.allowed("48||e|14:00 Я - "+"ж".repeat(118),48,Timeline.EDIT));
  check(!Timeline.allowed("48||d|14:00 Я - a",48,Timeline.EDIT));
  check(Timeline.allowed("48|photo|d|14:00 Я - Фото",48,Timeline.DELETE));
  check(Timeline.flags("12||13:32 Я - моя запись")==0);
  check(MediaData.unpack("12|photo|i|15:15 Вася - Привет")[1].equals("photo"));
  for(String item:new String[]{"41||i|15:15 Собеседник - Привет",line,
     "48||i|15:15 "+"😃".repeat(16)+" - "+"🐱😀".repeat(500),"68|voice|o|15:16 Я - голосовое"}){
   byte[] data=Timeline.frame(item,48,2,4,true,true);
   check(data.length<=89&&data[0]==0x72&&data[1]==2&&(data[2]&255)==132&&(data[3]&8)==8);
   String s=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data,8,data.length-8)).toString();
   check(s.contains("\n")&&!s.contains("Собеседник"));
  }
  check(Power.idle(90000,59999)&&!Power.idle(90000,60001));
  for(boolean eco:new boolean[]{true,false}){
   check(Power.ping(true,eco,false,false)>Power.ping(false,eco,false,false));
   check(Power.ping(false,eco,true,false)==40&&Power.ping(false,eco,false,true)==250);
   check(Power.plugin(true,eco,false)<9000);
  }
  List<String> frames=new ArrayList<>();
  String[] rows={"101||i|15:24 Собеседник - Давай! До встречи 👋","100||e|15:22 Я - Буду через 10 минут",
      "99||i|15:21 Собеседник - Встретимся у катка?","98||e|15:20 Я - Какой у нас план?","97||i|15:17 Собеседник - Привет 😊"};
  for(int i=0;i<rows.length;i++)frames.add(Protocol.hex(Timeline.frame(rows[i],101-i,i,rows.length,true,false)));
  Files.write(Paths.get(args[0]),frames);
  System.out.println("Feed bounds, UTF-8, ownership, stale IDs, idle and active media timing PASS");
 }
}
