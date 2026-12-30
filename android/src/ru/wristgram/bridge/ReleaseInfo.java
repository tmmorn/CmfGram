package ru.wristgram.bridge;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Only a tag from the configured repository can become a navigation target. */
final class ReleaseInfo implements Comparable<ReleaseInfo> {
 static final String REPO="https://github.com/tmmorn/CmfGram/releases";
 static final String FEED="https://api.github.com/repos/tmmorn/CmfGram/releases";
 static final String FMC="https://fmc.tools/firmware";
 static final String COMPANION="https://fmc.tools/companion";
 private static final Pattern TAG=Pattern.compile("^[vV]?([0-9]{1,5})\\.([0-9]{1,5})\\.([0-9]{1,5})(?:-(alpha|beta|rc)[.-]?([0-9]{0,5}))?$",Pattern.CASE_INSENSITIVE);
 final String tag,version,notes;
 final boolean beta;
 private final int[] parts;
 private ReleaseInfo(Matcher m,String body,boolean pre){
  tag=m.group();version=tag.replaceFirst("^[vV]","");
  String phase=m.group(4);
  beta=pre||phase!=null;
  int order=phase==null?(pre?1:3):phase.equalsIgnoreCase("alpha")?0:phase.equalsIgnoreCase("beta")?1:2;
  String minor=m.group(5);
  parts=new int[]{Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)),order,
      minor==null||minor.isEmpty()?0:Integer.parseInt(minor)};
  String clean=body.substring(0,Math.min(8000,body.length()))
    .replaceAll("[\\p{Cf}\\r]","").replaceAll("(?m)^#{1,6} +","").replace("**","")
    .replaceAll("(?m)^[-*] +","• ").replaceAll("\\n{3,}","\n\n").trim();
  notes=clean.length()<=1800?clean:clean.substring(0,clean.offsetByCodePoints(0,Math.min(1790,clean.codePointCount(0,clean.length()))))+"…";
 }
 static final String LATEST=REPO+"/latest";
 static ReleaseInfo redirect(String location){
  if(location==null)return null;
  String path="/tmmorn/CmfGram/releases/tag/";
  String prefix=location.startsWith(path)?path:"https://github.com"+path;
  if(!location.startsWith(prefix))return null;
  ReleaseInfo r=parse(location.substring(prefix.length()),"",false);
  return r==null||r.beta?null:r;
 }
 boolean hasPackage(String html){
  // GitHub serves the attachment list separately from the release document.
  String base="/tmmorn/CmfGram/releases/download/"+tag+"/";
  return Pattern.compile("(?i)href=[\"'](?:https://github\\.com)?"+Pattern.quote(base)+"CmfGram[a-z0-9._+-]*\\.apk[\"']").matcher(html).find();
 }
 static long retryAt(long now,String seconds,String remaining,String reset){
  long delay=0;
  try{delay=Math.multiplyExact(1000L,Long.parseLong(seconds));}
  catch(RuntimeException ignored){
   if(seconds!=null)try{
    java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz",Locale.US);
    delay=date.parse(seconds).getTime()-now;
   }catch(java.text.ParseException ignoredDate){}
  }
  if("0".equals(remaining))try{delay=Math.max(delay,Math.multiplyExact(1000L,Long.parseLong(reset))-now);}
  catch(RuntimeException ignored){}
  return now+(delay<=0?600000L:Math.max(60000L,delay));
 }
 static ReleaseInfo parse(String tag,String notes,boolean beta){
  if(tag==null)return null;
  Matcher m=TAG.matcher(tag);
  return m.matches()?new ReleaseInfo(m,notes,beta):null;
 }
 public int compareTo(ReleaseInfo other){
  for(int i=0;i<parts.length;i++)if(parts[i]!=other.parts[i])return Integer.compare(parts[i],other.parts[i]);
  return 0;
 }
 String link(){return REPO+"/tag/"+tag;}
 boolean newerThan(String installed){
  ReleaseInfo current=parse(installed,"",false);
  return current!=null&&compareTo(current)>0;
 }
 static ReleaseInfo[] select(String json)throws JSONException{
  JSONArray releases=new JSONArray(json);
  ReleaseInfo[] best=new ReleaseInfo[2];
  for(int i=0;i<releases.length();i++){
   JSONObject entry=releases.optJSONObject(i);
   if(entry==null||entry.optBoolean("draft",true))continue;
   ReleaseInfo r=parse(entry.optString("tag_name",""),entry.isNull("body")?"":entry.optString("body",""),entry.optBoolean("prerelease",true));
   if(r==null)continue;
   JSONArray files=entry.optJSONArray("assets");
   boolean apk=false;
   for(int j=0;files!=null&&j<files.length();j++){
    JSONObject f=files.optJSONObject(j);
    if(f==null)continue;
    String name=f.optString("name","").toLowerCase(Locale.ROOT);
    if("uploaded".equals(f.optString("state",""))&&f.optLong("size",0)>0&&name.startsWith("cmfgram")&&name.endsWith(".apk")){
     apk=true;break;
    }
   }
   if(!apk)continue;
   int index=r.beta?1:0;
   if(best[index]==null||r.compareTo(best[index])>0)best[index]=r;
  }
  return best;
 }
 static ReleaseInfo choose(ReleaseInfo stable,ReleaseInfo preview,boolean includeBeta,String installed){
  ReleaseInfo best=includeBeta&&preview!=null&&(stable==null||preview.compareTo(stable)>0)?preview:stable;
  return best!=null&&best.newerThan(installed)?best:null;
 }
}
