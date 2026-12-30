package ru.wristgram.bridge;
public class StopPhraseTest {
 public static void main(String[] args){
  StopPhrase d=new StopPhrase("watch стоп");
  for(String s:new String[]{"Ваш стоп","Watch, стоп!","вотч стоп","уотч стоп","WATCH STOP","ВаШ Стоп."})
   if(!d.tail.matcher("Привет "+s).replaceFirst("").equals("Привет"))throw new AssertionError(s);
  StopPhrase p=new StopPhrase("конец диктовки");
  if(!p.tail.matcher("Ок. Конец диктовки!").find()||p.tail.matcher("конец диктовки позже").find()||
    p.tail.matcher("watch стоп").find()||StopPhrase.valid(".*")||StopPhrase.valid("")||d.tail.matcher("стоп").find())throw new AssertionError();
  System.out.println("Custom and default stop phrases PASS");
 }
}
