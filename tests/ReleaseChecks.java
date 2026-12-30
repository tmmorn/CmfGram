package ru.wristgram.bridge;
import java.nio.file.*;
import org.json.*;

public class ReleaseChecks {
 static void require(boolean ok){if(!ok)throw new AssertionError();}
 static JSONObject release(String name)throws Exception{
  JSONObject a=new JSONObject().put("state","uploaded").put("name","CmfGram-"+name+".apk").put("size",214244000);
  return new JSONObject().put("tag_name",name).put("draft",false).put("prerelease",false)
    .put("body","## Обновление\n- Новые часы").put("html_url","https://example.com/").put("assets",new JSONArray().put(a));
 }
 public static void main(String[] args)throws Exception{
  JSONArray payload=new JSONArray().put(release("v0.4.2")).put(release("v0.4.10")).put(release("v0.4.1"))
     .put(release("v4.0.0").put("draft",true)).put(release("v2.0.1").put("assets",new JSONArray()))
     .put(release("v1.0.0-beta.1")).put(release("v2.0.0").put("prerelease",true)).put(release("v9.1.2/../../other"))
     .put(release("https://example.com/")).put(release("v10.0.0").put("assets",new JSONArray().put(new JSONObject().put("name","CmfGram.plugin"))));
  ReleaseInfo[] r=ReleaseInfo.select(payload.toString());
  require(r[0].version.equals("0.4.10")&&r[1].version.equals("2.0.0")&&r[1].beta);
  require(r[0].link().equals("https://github.com/tmmorn/CmfGram/releases/tag/v0.4.10"));
  require(ReleaseInfo.choose(r[0],r[1],false,"0.4.1")==r[0]);
  require(ReleaseInfo.choose(r[0],r[1],true,"0.4.1")==r[1]);
  require(ReleaseInfo.choose(r[0],r[1],false,"0.4.10")==null);
  require(ReleaseInfo.choose(r[0],r[1],true,"2.0.0")==null);
  require(!ReleaseInfo.parse("v2.0.0-beta.1","",false).newerThan("2.0.0-rc.1"));
  require(ReleaseInfo.parse("v2.0.0-beta.12","",false).newerThan("2.0.0-beta.2"));
  require(ReleaseInfo.select("[]")[0]==null);
  require(ReleaseInfo.select("[{}]")[0]==null);
  try{ReleaseInfo.select("error");throw new AssertionError();}catch(JSONException ok){}
  System.out.println("Release checks: versions, no APK, beta opt-in, drafts, downgrade and fixed host PASS");
  if(args.length>0){
   r=ReleaseInfo.select(Files.readString(Path.of(args[0])));
   System.out.println("Live GitHub response, stable "+(r[0]==null?"none":r[0].version)+"; update offered = "+(ReleaseInfo.choose(r[0],r[1],false,"4.0.0")!=null));
  }
 }
}
