package ru.wristgram.bridge;
final class Speech {
 static final String[] DEFAULT={"Да","Нет","Напишу позже","Уже в пути"};
 static String format(String input){
  StringBuilder out=new StringBuilder();boolean cap=true;
  String text=input.trim().replaceAll("(?i)(?<![а-яА-ЯёЁ])вопросительный знак(?![а-яА-ЯёЁ])","?").replaceAll("(?i)(?<![а-яА-ЯёЁ])восклицательный знак(?![а-яА-ЯёЁ])","!").replaceAll("(?i)(?<![а-яА-ЯёЁ])запятая(?![а-яА-ЯёЁ])",",").replaceAll("(?i)(?<![а-яА-ЯёЁ])точка(?![а-яА-ЯёЁ])",".").replaceAll("(?i)(?<!,) +(?=(но|потому что|чтобы) )",", ").replaceAll(" +([,.?!])","$1");
  for(String row:text.split("\\n")){
   row=row.trim();if(row.isEmpty())continue;
   if(out.length()>0)out.append(' ');
   for(int i=0;i<row.length();i++){
    char c=row.charAt(i);out.append(cap?Character.toUpperCase(c):c);
    if(Character.isLetterOrDigit(c))cap=false;
    if(".!?".indexOf(c)>=0)cap=true;
   }
   if(".,!?".indexOf(row.charAt(row.length()-1))<0){out.append('.');cap=true;}
  }
  return out.toString();
 }
}
