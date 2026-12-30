package ru.wristgram.bridge;
import java.util.*;
import java.util.regex.*;

final class Quick {
 private static final Pattern START=Pattern.compile("^(?:напиши|скажи|отправь|message|text|send to)[\\s,:.!?—-]+",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
 static String normal(String s){return s.trim().toLowerCase(Locale.ROOT).replace('ё','е').replaceAll("\\s+"," ");}
 static String[] parse(String speech,List<String> names){
  Matcher start=START.matcher(speech.trim());if(!start.find())return null;
  String rest=speech.trim().substring(start.end());int idx=-1;String body="";
  for(int i=0;i<names.size();i++){
   String name=normal(names.get(i));
   if(name.isEmpty())continue;
   String alt=name.replaceFirst("[ая]$","е");
   if(name.matches(".*[бвгджзклмнпрстфхцчшщ]$"))alt=name+"у";
   Matcher m=Pattern.compile("^(?:"+Pattern.quote(name)+"|"+Pattern.quote(alt)+")(?:[\\s,:.?!—-]+)(?:что\\s+)?(.+)$",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(rest.replace('ё','е').replace('Ё','Е'));
   if(m.matches()){
    if(idx!=-1)return new String[]{"-1",""};
    idx=i;body=rest.substring(m.start(1)).trim();
   }
  }
  return new String[]{String.valueOf(idx),body};
 }
}
