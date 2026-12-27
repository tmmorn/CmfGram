package ru.wristgram.bridge;
import java.nio.file.*;
import java.util.*;
public class PairingTest{
 public static void main(String[] args)throws Exception{
  byte[] template=Files.readAllBytes(Path.of(args[0]));
  for(int i=0;i<100;i++){if(!Pairing.pin().matches("[0-9]{4}")||Pairing.seed().length()!=32)throw new AssertionError();}
  String seed="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  byte[] out=Pairing.personalize(template,seed);
  if(Arrays.equals(out,template))throw new AssertionError();
  Files.write(Path.of(args[1]),out);
  template[83]^=1;
  try{Pairing.personalize(template,seed);throw new AssertionError("corrupt");}catch(IllegalArgumentException expected){}
  System.out.println("PIN and personalized package: PASS");
 }
}
