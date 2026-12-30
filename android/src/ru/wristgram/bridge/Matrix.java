package ru.wristgram.bridge;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.*;

final class Matrix extends View {
 static final int PAPER=0xffefefee,BLACK=0xff101011,RED=0xffff4036,GRAY=0xffaeaeaf;
 static final int WATCH=0,CLOCK=1,CHATS=2,VOICE=3;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
 private final Typeface type=Typeface.create("monospace",Typeface.NORMAL);
 private final Typeface plain=Typeface.create("sans-serif",Typeface.NORMAL);
 private final int kind;
 private int number;
 private boolean enabled;
 private long minute=-1;
 private final Calendar now=Calendar.getInstance();
 private String date="",time="",day="";
 private final Locale lang=new Locale(Lang.english?"en":"ru");
 private static final int[][] NUM={{14,17,17,17,17,17,14},{4,12,4,4,4,4,14},{14,17,1,2,4,8,31},{30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},{14,16,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},{14,17,17,15,1,1,14}};
 Matrix(Context context,int k){super(context);kind=k;p.setStrokeCap(Paint.Cap.ROUND);refresh(0,false);}
 void refresh(int n,boolean on){
   long clock=System.currentTimeMillis()/60000;
   if(minute==clock&&enabled==on&&number==n)return;
   enabled=on;number=n;
   if(minute!=clock){
     minute=clock;now.setTimeZone(TimeZone.getDefault());now.setTimeInMillis(clock*60000);
     date=new SimpleDateFormat("dd MMMM yyyy",lang).format(now.getTime()).toUpperCase(lang);
     day=new SimpleDateFormat("EEEE",lang).format(now.getTime()).toUpperCase(lang);
     time=new SimpleDateFormat("HH:mm",lang).format(now.getTime());
   }
   setContentDescription(kind==WATCH?"CMF Watch 3 Pro":kind==CLOCK?day+" "+date+" "+time:kind==CHATS?Lang.t("Чаты на часах, доступно ","Watch chats, available ")+n:Lang.t("Диктовка, ","Dictation, ")+(on?Lang.t("включена","on"):Lang.t("выключена","off")));invalidate();
 }
 void fill(int color){p.setColor(color);p.setStyle(Paint.Style.FILL);}
 void stroke(int color,float width){p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(width);}
 void word(Canvas c,String t,float x,float y,float size,int ink,boolean mono){
   fill(ink);p.setTypeface(mono?type:plain);p.setTextSize(size);c.drawText(t,x,y,p);
 }
 void number(Canvas c,String value,float x,float y,float d,int ink){
   fill(ink);
   for(int i=0;i<value.length();i++){
    char k=value.charAt(i);
    if(k==':'){c.drawCircle(x+.5f*d,y+2*d,d*.42f,p);c.drawCircle(x+.5f*d,y+4*d,d*.42f,p);x+=2.5f*d;continue;}
    if(k<'0'||k>'9') continue;
    int[] glyph=NUM[k-'0'];
    for(int row=0;row<7;row++)for(int col=0;col<5;col++)if((glyph[row]&(16>>col))!=0)c.drawCircle(x+col*d,y+row*d,d*.41f,p);
    x+=6*d;
   }
 }
 void arrow(Canvas c,int color){
   fill(color);
   for(int i=-2;i<=2;i++)c.drawCircle(155-4*Math.abs(i),25+4*i,1.42f,p);
 }
 void dial(Canvas c){
   c.save();c.translate(88,66);
   p.setShader(new LinearGradient(-25,0,25,0,new int[]{0xff222223,0xff48484a,0xff2e2e2e,0xff242425},null,Shader.TileMode.CLAMP));
   fill(0xffffffff);c.drawRoundRect(-24,-59,24,58,8,8,p);p.setShader(null);
   stroke(0xff171718,1);
   for(int k=-54;k<=54;k+=4)c.drawLine(-20,k,20,k,p);
   fill(0xff8a8a8a);c.drawRoundRect(44,-7,51,6,3,3,p);
   p.setShader(new LinearGradient(-35,-44,35,43,new int[]{0xfff0f0f0,0xff525254,0xffc7c7c8,0xff515151},null,Shader.TileMode.CLAMP));fill(0xffffffff);c.drawCircle(0,0,47,p);p.setShader(null);
   fill(0xff080808);c.drawCircle(0,0,44.5f,p);
   stroke(0xff454546,1);c.drawCircle(0,0,42,p);
   for(int i=0;i<60;i++){fill(i%5==0?PAPER:0xff707070);c.drawCircle(0,-37,i%5==0?1.7f:.72f,p);c.rotate(6);}
   int m=now.get(Calendar.MINUTE);
   c.save();c.rotate(now.get(Calendar.HOUR)*30+m*.5f);stroke(PAPER,4.2f);c.drawLine(0,1,0,-18,p);c.restore();
   c.save();c.rotate(m*6);stroke(PAPER,2.4f);c.drawLine(0,3,0,-30,p);c.restore();
   fill(RED);c.drawCircle(0,0,3,p);c.restore();
   word(c,"CMF WATCH 3 PRO",28,141,13,PAPER,true);
 }
 protected void onDraw(Canvas c){
   super.onDraw(c);c.save();
   float scale=Math.min(getWidth()/176f,getHeight()/(kind<2?158f:102f));
   c.translate((getWidth()-176*scale)/2,(getHeight()-(kind<2?158:102)*scale)/2);c.scale(scale,scale);
   if(kind==WATCH)dial(c);
   if(kind==CLOCK){
     word(c,day,10,31,12.5f,Color.WHITE,true);word(c,date,10,49,12.5f,Color.WHITE,true);
     number(c,time,12,70,6.1f,Color.WHITE);
     word(c,"C M F G R A M",10,137,12,Color.WHITE,true);fill(RED);c.drawCircle(159,133,4,p);
   }
   if(kind==CHATS||kind==VOICE){
     c.restore();c.save();
     float unit=Math.min(getWidth()/174f,getHeight()/141f);
     c.translate((getWidth()-174*unit)/2,(getHeight()-141*unit)/2);c.scale(unit,unit);
     boolean chat=kind==CHATS;
     if(chat){
       stroke(0xff424244,2.4f);c.drawCircle(45,42,26,p);
       stroke(PAPER,2.6f);c.drawArc(19,16,71,68,-90,Math.max(3,Math.min(number,6)*60),false,p);
       number(c,Integer.toString(Math.min(number,99)),number<10?38:29,32,3.2f,PAPER);
     }else{
       int[] wave={4,16,32,22,47,25,11,26,38,19,9,4};
       for(int i=0;i<wave.length;i++){
          float x=20+i*6f,h=wave[i]*.5f;
          stroke(i==4?RED:enabled?PAPER:0xffaeaeaf,3f);c.drawLine(x,42-h,x,42+h,p);
       }
     }
     stroke(GRAY,1.5f);c.drawLine(140,32,152,20,p);c.drawLine(140,20,152,20,p);c.drawLine(152,20,152,32,p);
     word(c,chat?Lang.t("Чаты","Chats"):Lang.t("Диктовка","Dictation"),17,103,19,PAPER,false);
     word(c,chat?(number==0?Lang.t("Выбрать чаты","Select chats"):number+Lang.t(" из 6 на часах"," of 6 on watch")):enabled?Lang.t("Включена","Enabled"):Lang.t("Выключена","Disabled"),17,124,13.4f,GRAY,false);
   }
   c.restore();
 }
 static final class Track extends View {
   final Paint p=new Paint(3);int step=-1;
   Track(Context context){super(context);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
   void set(int n){if(step!=n){step=n;invalidate();}}
   @Override protected void onDraw(Canvas c){
    float w=getWidth()/3f;
    for(int k=0;k<3;k++){
     float pitch=Math.min((w-8)/12f,getHeight()/4.6f);
     for(int i=0;i<12;i++)for(int j=0;j<4;j++){
      int tone=k<step?PAPER:0xff474749;
      if(k==step&&i<3)tone=i==2?RED:i==0?0xff73332e:0xffaf3a33;
      p.setColor(tone);c.drawCircle(k*w+w*.5f+(i-5.5f)*pitch,getHeight()/2f+(j-1.5f)*pitch,.228f*pitch,p);
     }
    }
   }
 }
 static class Icon extends Drawable {
   final Paint p=new Paint(3); final int i;
   Icon(int i,int ink,int size){this.i=i;setBounds(0,0,size,size);p.setColor(ink);p.setStrokeWidth(1.7f);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);}
   @Override public void draw(Canvas c){
    Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
    if(i==0){c.drawCircle(12,12,7,p);c.drawLine(12,8,12,12,p);c.drawLine(12,12,15,13,p);c.drawLine(9,2,15,2,p);c.drawLine(9,22,15,22,p);}
    if(i==1){c.drawRoundRect(9,2,15,14,3,3,p);c.drawArc(5,4,19,18,0,180,false,p);c.drawLine(12,18,12,22,p);}
    if(i==2){c.drawRoundRect(3,4,21,17,4,4,p);c.drawLine(7,17,7,21,p);c.drawLine(7,21,12,17,p);for(int x=8;x<=16;x+=4)c.drawPoint(x,11,p);}
    if(i==3){c.drawCircle(10,10,7,p);c.drawLine(15,15,21,21,p);}
    if(i==4){c.drawArc(3,3,21,21,-53,286,false,p);c.drawLine(12,1,12,11,p);}
    if(i==5){
     for(int n=0;n<8;n++){c.drawLine(12,2,12,4,p);c.rotate(45,12,12);}
     c.drawCircle(12,12,7.5f,p);c.drawCircle(12,12,2.7f,p);
    }
    if(i==6){c.drawLine(12,3,12,16,p);c.drawLine(7,11,12,16,p);c.drawLine(17,11,12,16,p);c.drawLine(4,21,20,21,p);}
    if(i==7){c.drawLine(6,18,18,6,p);c.drawLine(6,6,18,6,p);c.drawLine(18,18,18,6,p);}
    if(i==8){c.drawCircle(12,12,9.25f,p);c.drawArc(9,6.6f,15,12.4f,185,158,false,p);c.drawLine(14.86f,8.7f,15,9.5f,p);c.drawLine(15,9.5f,14.4f,11.1f,p);c.drawLine(14.4f,11.1f,12,13,p);c.drawLine(12,13,12,14,p);c.drawPoint(12,17.4f,p);}
    if(i==9){for(int j=0;j<2;j++){int x=7+10*j,y=15-7*j;c.drawLine(x,3,x,y-3,p);c.drawLine(x,y+3,x,21,p);c.drawCircle(x,y,2.9f,p);}}
    if(i==10){c.drawLine(7,10,12,15,p);c.drawLine(12,15,17,10,p);}
    if(i==11){c.drawLine(7,14,12,9,p);c.drawLine(12,9,17,14,p);}
    if(i==12){c.drawRoundRect(5,10,19,21,3,3,p);c.drawArc(8,3,16,12,180,180,false,p);c.drawLine(8,8,8,10,p);c.drawLine(16,8,16,10,p);c.drawLine(12,14,12,16,p);}
    if(i==13){for(int x=4;x<=14;x+=10)for(int y=4;y<=14;y+=10)c.drawRoundRect(x,y,x+6,y+6,1.7f,1.7f,p);}
    if(i==14){Path path=new Path();path.moveTo(12,20);path.cubicTo(10,18,-1,11,4,6);path.cubicTo(7,3,10,5,12,7);path.cubicTo(14,5,17,3,20,6);path.cubicTo(25,11,14,18,12,20);c.drawPath(path,p);}
    if(i==15){Path path=new Path();path.moveTo(3,11);path.lineTo(21,4);path.lineTo(17,21);path.lineTo(11,15);path.lineTo(16,10);path.lineTo(9,14);path.close();c.drawPath(path,p);}
    c.restore();
   }
   public void setAlpha(int a){p.setAlpha(a);}
   public void setColorFilter(ColorFilter f){p.setColorFilter(f);}
   public int getOpacity(){return PixelFormat.TRANSLUCENT;}
 }
}
