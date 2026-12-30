package ru.wristgram.bridge;
import java.util.Locale;
import java.util.regex.Pattern;
final class StopPhrase {
 static final String DEFAULT="watch стоп";
 static String clean(String s){return s.toLowerCase(Locale.ROOT).replace('ё','е').trim().replaceAll("\\s+"," ");}
 static boolean valid(String s){return s.length()<=42&&clean(s).matches("(?:[а-я]+|watch|stop)(?: (?:[а-я]+|watch|stop)){0,5}");}
 static final String SEP="[\\s\\p{Punct}…«»—–]+";
 final Pattern tail;
 final String grammar;
 StopPhrase(String raw){
  String text=valid(raw)?clean(raw):DEFAULT;
  StringBuilder pattern=new StringBuilder("(?iu)(?:^|"+SEP+")");
  for(String word:text.split(" ")){
   if(word.equals("watch"))pattern.append("(?:watch|вотч|воч|вач|уотч|уоч|вот ч|вот же|вот|ваш|вот что|вот щас|вас)");
   else if(word.equals("стоп")||word.equals("stop"))pattern.append("(?:стоп|stop)");
   else pattern.append(word.replace("е","[её]"));
   pattern.append(SEP);
  }
  pattern.setLength(pattern.length()-SEP.length());
  tail=Pattern.compile(pattern+"(?:"+SEP+")?$");
  String ru=text.replace("stop","стоп");
  StringBuilder phrases=new StringBuilder("[");
  for(String w:new String[]{"вот","ваш","вот что","вот же","вас","вотч","уотч","воч"}){
   phrases.append('"').append(ru.replace("watch",w)).append("\",");
   if(!ru.contains("watch"))break;
  }
  grammar=phrases+"\"[unk]\"]";
 }
}
