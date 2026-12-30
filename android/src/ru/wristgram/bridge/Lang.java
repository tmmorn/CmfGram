package ru.wristgram.bridge;
import android.content.Context;

final class Lang {
 static final String[] replies={"Yes","No","I’ll text later","On my way"};
 static volatile boolean english;
 static void init(Context c){english=c.getSharedPreferences("bridge",0).getBoolean("english",false);}
 static String t(String ru,String en){return english?en:ru;}
}
