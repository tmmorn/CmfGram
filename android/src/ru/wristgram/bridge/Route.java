package ru.wristgram.bridge;
import java.util.*;
/** Match a Bluetooth call endpoint. BLE control and call audio need not use the same address.
 * Never infer an anonymous device from "only one" unless the user chose that endpoint. */
final class Route {
 final int id,type; final String addr,label;
 Route(int id,int type,String addr,String label){
  this.id=id;this.type=type;this.addr=normalize(addr);
  this.label=label==null?"":label.trim();
 }
 static String normalize(String s) {
  if(s==null)return "";
  String v=s.trim().replace(":","").replace("-","").toUpperCase(Locale.ROOT);
  if(!v.matches("[0-9A-F]{12}")||v.equals("000000000000")||v.equals("020000000000")||v.equals("FFFFFFFFFFFF"))return "";
  return v;
 }
 static String name(String value){return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9а-я]+","");}
 boolean watch(){
  String n=name(label);return (n.contains("cmf")&&n.contains("watch"))||n.contains("watch3pro")&&n.contains("cmf")||n.equals("cmf3pro")||n.equals("cmfpro3");
 }
 String token(){return type+"@"+(addr.isEmpty()?"id"+id+"/"+name(label):addr);}
 static final String PHONE="builtin/phone";
 static String pinFor(String userChoice){
  return userChoice.startsWith("call/")?userChoice.substring(5):userChoice;
 }
 // Compare an input to an explicitly identified headset. Never guess based on a missing address alone.
 static Route separateInput(Route headset,List<Route> connected,List<Route> inputs){
  if(headset==null||headset.addr.isEmpty()||connected.size()!=1||!headset.samePort(connected.get(0)))return null;
  Route match=null;
  for(Route in:inputs){
   if(in.type!=headset.type)continue;
   boolean same=in.addr.isEmpty()?in.watch()&&name(headset.label).equals(name(in.label)):headset.addr.equals(in.addr);
   if(same){if(match!=null)return null;match=in;}
  }
  return match;
 }
 static Route choose(List<Route> list,String pin,String ble){
  if(pin!=null&&!pin.isEmpty()){
   for(Route r:list)if(r.token().equals(pin))return r;
   return null;
  }
  String norm=normalize(ble);
  if(!norm.isEmpty())for(Route r:list)if(norm.equals(r.addr))return r;
  Route match=null;
  for(Route r:list)if(r.watch()){if(match!=null)return null;match=r;}
  return match;
 }
 boolean samePort(Route r){
  if(r==null||r.type!=type)return false;
  if(!addr.isEmpty()&&!r.addr.isEmpty())return addr.equals(r.addr);
  return id==r.id&&name(label).equals(name(r.label));
 }
 static Route input(Route out,List<Route> outputs,List<Route> inputs,boolean manual){
  if(out==null)return null;
  Route plausible=null;int n=0,outs=0;
  for(Route r:outputs)if(r.type==out.type)outs++;
  for(Route r:inputs){
   if(r.type!=out.type)continue;
   if(!out.addr.isEmpty()&&!r.addr.isEmpty()){
    if(out.addr.equals(r.addr))return r;
    continue;
   }
   plausible=r;n++;
  }
  if(n!=1||outs!=1)return null;
  if(manual || (out.watch()&&plausible.watch()&&name(out.label).equals(name(plausible.label))))return plausible;
  return null;
 }
}
