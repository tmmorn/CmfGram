package ru.wristgram.bridge;
import java.nio.*;
class ExtrasTest {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  ok(Extras.valid(Extras.RULES));ok(!Extras.valid("broken"));ok(!Extras.valid("not = "));
  ok(Extras.replace("Это ВАЙ фай, блютуз",Extras.RULES).equals("Это Wi-Fi, Bluetooth"));
  ok(Extras.replace("Бот робот бот!","бот=$1").equals("$1 робот $1!"));
  ok(Extras.replace("а б а","а = б\nб = в\nа б = ав").equals("ав б"));
  byte[] pixels=Extras.pack("ff0000".repeat(256));ok(pixels.length==72&&pixels[1]==(byte)248);
  long tag=Extras.alias("test","0:1:2");ok(tag!=Extras.alias("test","0:2:2")&&tag!=0);
  ByteBuffer b=ByteBuffer.wrap(Extras.meta(7,tag,789,true,pixels)).order(ByteOrder.LITTLE_ENDIAN);
  ok(b.remaining()==88&&b.get()==88&&b.getInt()==7&&b.getLong()==tag&&b.getShort()==789&&b.get()==1);
  ok(Extras.meta(7,tag,0,false,Extras.pack("bad")).length==16);
  System.out.println("Corrections, alias isolation, photo and counters PASS");
 }
}
