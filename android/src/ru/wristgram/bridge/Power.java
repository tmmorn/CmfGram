package ru.wristgram.bridge;

/** Intervals in ms. BLE events always interrupt the wait immediately. */
final class Power {
 static boolean idle(long now,long last){return last==0||now-last>=30000;}
 static int ping(boolean idle,boolean eco,boolean stream,boolean image){
  if(stream)return 40;
  if(image)return 250;
  return idle?(eco?3000:2000):(eco?1200:650);
 }
 static int plugin(boolean idle,boolean eco,boolean locked){
  if(locked)return 3500;
  return idle?(eco?4500:2500):(eco?1600:1000);
 }
}
