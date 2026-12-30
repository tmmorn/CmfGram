package ru.wristgram.bridge;
import android.Manifest;import android.media.AudioManager;import android.annotation.SuppressLint;import android.app.*;import android.bluetooth.*;import android.bluetooth.le.*;import android.content.*;import android.content.pm.PackageManager;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.*;import java.util.*;
@SuppressLint("MissingPermission") public class MainActivity extends Activity {
 private static final int BG=0xff09090a,PANEL=0xff1c1c1e,FG=0xfff7f7f7,MUTED=0xffb2b2b6,PAPER=0xffeeeeee;
 private boolean askingMic,syncVoice;private Button micTest,chooseMic,openPermissions;private TextView testLabel;private Voice testing;
 private String roster="";private LinearLayout peersView;private TextView ble;
 private int[] offsets=new int[4];
 private android.graphics.drawable.Drawable surface(int color,int r){
   GradientDrawable base=rounded(color,r);
   return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(color==PAPER?0x44000000:0x33ffffff),base,null);
 }
 private LinearLayout details(LinearLayout parent,String name){
   LinearLayout body=column();
   Button toggle=button(name,false,()->{});
   toggle.setBackground(surface(PANEL,19));toggle.setMinHeight(dp(55));
   toggle.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);toggle.setPadding(dp(18),dp(10),dp(15),dp(10));
   toggle.setCompoundDrawables(null,null,new Matrix.Icon(10,MUTED,dp(22)),null);
   toggle.setOnClickListener(v->{
     boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);
     toggle.setCompoundDrawables(null,null,new Matrix.Icon(open?11:10,open?Matrix.RED:MUTED,dp(22)),null);
     toggle.setStateDescription(open?Lang.t("Развёрнуто","Expanded"):Lang.t("Свёрнуто","Collapsed"));
     if(open)toggle.post(()->toggle.requestRectangleOnScreen(new android.graphics.Rect(0,0,toggle.getWidth(),toggle.getHeight()+Math.min(body.getHeight(),dp(130))),false));
   });
   add(parent,toggle,12);add(parent,body,0);body.setVisibility(View.GONE);return body;
 }
 private LinearLayout[] pages;private Button[] tabs;private ScrollView viewport;private int selectedTab;private Matrix[] widgets=new Matrix[4];private Button findWatch;private TextView empty;private LinearLayout nav;
 private Matrix.Track track;
 private Switch requirePin;
 private TextView pinHint,setupText,versionStatus,versionHelp;
 private Button inspectWatch;private Boolean prevLink;
 private Button regenerate;
 private boolean binding;private String appVersion;private ReleaseInfo bundle;
 private final Runnable hideDigits=()->{revealed=false;updateCode();};
private Boolean prevRunning;private Button install;private TextView installState;private Switch plugin,voice;private TextView voiceState;private SharedPreferences prefs; private final Handler h=new Handler(Looper.getMainLooper());private final LinkedHashMap<String,BluetoothDevice> devices=new LinkedHashMap<>();private final ArrayList<String> addresses=new ArrayList<>();private ArrayAdapter<String> adapter;private Spinner spinner;private TextView state,notif,code;private Button start,show;private boolean revealed=false;private BluetoothLeScanner scanner;private ScanCallback scanCallback;
 private final Runnable tick=new Runnable(){public void run(){refreshState();if(updateDue())Updates.notifyOnce(MainActivity.this);if(updatesBusy!=Updates.checking()||updateDue())refreshUpdates();h.postDelayed(this,testing!=null||BridgeService.installing||Updates.checking()||scanCallback!=null?550:Usage.eco(MainActivity.this)?3500:1700);}};
 int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
 TextView label(String t,int size,int color){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(2),1f);return v;}
 TextView heading(String t){TextView v=label(t.toUpperCase(new Locale("ru")),12,MUTED);v.setTypeface(Typeface.MONOSPACE);v.setLetterSpacing(.055f);v.setAccessibilityHeading(true);return v;}
 void divider(LinearLayout l){
   View d=new View(this){final android.graphics.Paint ink=new android.graphics.Paint(1);
    protected void onDraw(android.graphics.Canvas c){ink.setColor(0xff717174);float pitch=dp(6);
    for(float i=dp(1);i<getWidth();i+=pitch)c.drawCircle(i,getHeight()/2f,dp(.8f),ink);}};
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(3));lp.topMargin=dp(12);l.addView(d,lp);
 }
 void pair(LinearLayout root,View left,View right,int height){
    LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout.LayoutParams a=new LinearLayout.LayoutParams(0,height,1),b=new LinearLayout.LayoutParams(0,height,1);
    b.leftMargin=dp(10);row.addView(left,a);row.addView(right,b);add(root,row,10);
 }
 boolean compact(){return getResources().getConfiguration().screenHeightDp<715;}
 LinearLayout dashboard(){
    LinearLayout board=column();
    for(int i=2;i<4;i++){
     Matrix m=new Matrix(this,i);widgets[i]=m;
     m.setBackground(rounded(PANEL,29));
     int dest=i==2?2:1;m.setOnClickListener(v->selectTab(dest));m.setForeground(surface(0,29));
    }
    int height=Math.min(142,(getResources().getConfiguration().screenWidthDp-42)*38/100);
    if(compact())height=Math.min(height,98);
    pair(board,widgets[2],widgets[3],dp(height));
    return board;
 }
 LinearLayout section(LinearLayout page,String title){
   LinearLayout body=details(page,title);
   body.setPadding(dp(17),dp(9),dp(17),dp(17));body.setBackground(rounded(PANEL,20));return body;
 }
 LinearLayout preference(String name,int at){
   LinearLayout page=pages[3],panel=section(page,name);
   View toggle=page.getChildAt(page.getChildCount()-2);
   page.removeView(toggle);page.removeView(panel);page.addView(toggle,at);page.addView(panel,at+1);
   return panel;
 }
 void guide(int index){
   LinearLayout content=column();content.setPadding(dp(20),dp(16),dp(20),dp(22));
   content.setBackground(rounded(PANEL,26));
   TextView n=heading("CmfGram    /    0"+(index+1)+"   —   06");
   n.setTextColor(0xffff665c);add(content,n,4);
   LinearLayout steps=new LinearLayout(this);
   for(int i=0;i<6;i++){
    View dot=new View(this);dot.setBackground(rounded(i<=index?Matrix.RED:0xff484849,2));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(4),1);
    lp.rightMargin=dp(5);steps.addView(dot,lp);
   }
   add(content,steps,13);
   String[] titles={Lang.t("Подключи часы","Connect your watch"),Lang.t("Выбери чаты","Select chats"),Lang.t("Лента и реакции","Feed and reactions"),Lang.t("Голос или текст","Voice or text"),Lang.t("Настрой часы","Personalize"),Lang.t("Если нет связи","Troubleshooting")};
   String[] help={
    Lang.t("На вкладке «Часы» найди Watch 3 Pro и запусти мост. Когда Bluetooth готов, установи CmfGram на часы через FMC App Loader.","In Watch, find Watch 3 Pro and start the bridge. Once Bluetooth connects, install CmfGram using FMC App Loader."),
    Lang.t("Установи CmfGram.plugin в exteraGram. В нужном диалоге открой ⋮ → Плагины → CmfGram.","Install CmfGram.plugin in exteraGram. Open a chat and select ⋮ → Plugins → CmfGram."),
    Lang.t("На часах крути колёсико или листай вверх и вниз. Проведи по сообщению вбок, чтобы ответить.","Turn the crown or swipe vertically to scroll. Swipe a message sideways to reply."),
    Lang.t("«Голос» превращает речь в текст. Включи остановку по фразе и нажми на неё для замены. Скажи «конец диктовки», если выбрал этот вариант.","Voice converts speech to text. Enable the stop phrase and tap it to edit."),
    Lang.t("Открой «Часы и переписка» → «Цвет и размер сообщений». Нажми «Применить» и дождись подтверждения. Размер виден в ленте.","Open Watch and messages → Color and message size. Apply and wait for confirmation. Check text size in the feed."),
    Lang.t("Включи Bluetooth, закрой другие мосты и запусти мост CmfGram. Если PIN выключен, оставайся на экране «Жду телефон».","Enable Bluetooth, close other bridges and start CmfGram. If PIN is off, stay on Waiting for phone.")};
   String[] hint={
    Lang.t("Если PIN включён, нажми «Ввести PIN» на часах. Нажми «Показать PIN» на телефоне и введи четыре цифры на часах. Запрос можно отключить в настройках.","If enabled, tap Enter PIN on the watch, then Show PIN on your phone and enter four digits on your watch. You can turn this off in Settings."),
    Lang.t("Нажми звезду на часах или рядом с именем на вкладке «Чаты». После обновления списка любимые чаты появятся сверху.","Tap the star on the watch or next to a name under Chats. Refresh to see pinned chats first."),
    Lang.t("Нажми на пузырёк → «Реакции» → выбери эмодзи и подтверди. Свои сообщения можно удалить у всех, а короткий текст ещё и исправить.","Tap a bubble to read or dictate. You can delete your messages for everyone and edit short texts."),
    Lang.t("«Аудио» записывает голосовое до 90 секунд. Нажми «Стоп» вручную, проверь получателя и подтверди отправку.","Audio records up to 90 seconds. Tap Stop manually and confirm the recipient."),
    Lang.t("В «Четыре реакции» выбери позицию и эмодзи. В «Отправка» задай от 1 до 10 секунд на отмену.","Choose slots in Four reactions. Sending allows 1–10 seconds for undo."),
    Lang.t("В «Совместимость и журнал» проверь все три сборки. Если часы устарели, выбери «Переустановить на часы» даже при той же версии 4.0.0.","Check all builds in Compatibility and log. Reinstall the watch app even if the version still reads 4.0.0.")};
   TextView title=label(titles[index],26,FG);title.setTypeface(Typeface.create("sans-serif-medium",0));
   add(content,title,21);add(content,label(help[index],16,FG),11);add(content,label(hint[index],15,MUTED),14);
   ScrollView body=new ScrollView(this);body.addView(content);
   AlertDialog dialog=new AlertDialog.Builder(this).setView(body).create();
   Runnable done=()->{prefs.edit().putBoolean("tutorial50",true).apply();dialog.dismiss();};
   add(content,button(index==5?Lang.t("Готово","Done"):Lang.t("Далее","Next"),true,()->{
     if(index==5){done.run();return;}dialog.dismiss();guide(index+1);
   }),22);
   add(content,button(index==0?Lang.t("Пропустить","Skip"):Lang.t("Назад","Back"),false,()->{
     if(index==0){done.run();return;}dialog.dismiss();guide(index-1);
   }),8);
   dialog.setOnCancelListener(v->done.run());dialog.show();
   dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
 }
 boolean favorite(String id){return prefs.getBoolean("fav."+id,false);}
 void star(ChatProvider.Peer peer){
   if(!ChatProvider.selected(peer.id))return;
   boolean next=!favorite(peer.id);
   prefs.edit().putBoolean("fav."+peer.id,next).apply();
   refreshState();toast((next?Lang.t("Закреплено","Pinned"):Lang.t("Откреплено","Unpinned"))+Lang.t(" · обнови список на часах"," · refresh your watch"));
 }
 Button tool(int glyph,String hint,Runnable action){
   Button t=button("",false,action);t.setPadding(0,dp(9),0,0);
   t.setMinWidth(0);t.setMinimumWidth(0);t.setContentDescription(hint);t.setTooltipText(hint);
   t.setBackground(surface(0xff242426,26));
   t.setCompoundDrawables(null,new Matrix.Icon(glyph,FG,dp(24)),null,null);return t;
 }
 void pageTitle(LinearLayout root,String title){
   LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
   TextView name=label(title,33,FG);name.setTypeface(Typeface.create("sans-serif-medium",0));name.setLetterSpacing(-.038f);name.setAccessibilityHeading(true);
   name.setSingleLine(true);name.setAutoSizeTextTypeUniformWithConfiguration(22,34,1,android.util.TypedValue.COMPLEX_UNIT_SP);
   top.addView(name,new LinearLayout.LayoutParams(0,dp(52),1));
   boolean home=root==pages[0];
   if(home)top.addView(tool(9,Lang.t("Настройки","Settings"),()->selectTab(3)),new LinearLayout.LayoutParams(dp(44),dp(44)));
   LinearLayout.LayoutParams b=new LinearLayout.LayoutParams(dp(44),dp(44));b.leftMargin=dp(8);
   top.addView(tool(8,Lang.t("Как пользоваться CmfGram","Using CmfGram"),()->guide(0)),b);
   add(root,top,compact()?2:9);
 }
 void tintSwitch(Switch sw){
    int[][] states={{android.R.attr.state_checked},{}};
    sw.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{0xffff453b,0xffa3a3a5}));
    sw.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{0xffaaaaaa,0xff727274}));
 }
 GradientDrawable rounded(int c,int radius){GradientDrawable d=new GradientDrawable();if(c==PANEL||c==0xff242426){
   d.setColors(new int[]{0xff242426,c==PANEL?0xff19191b:0xff222224});d.setOrientation(GradientDrawable.Orientation.TL_BR);
   d.setStroke(Math.max(1,dp(.65f)),0xff47474a);
  }else d.setColor(c);
  d.setCornerRadius(dp(radius));return d;}
 LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 void add(LinearLayout parent,View child,int top){
 if(child instanceof Switch){Switch sw=(Switch)child;tintSwitch(sw);sw.setTextSize(15);sw.setTextColor(FG);sw.setMinHeight(dp(48));sw.setSwitchPadding(dp(12));}
 if(child instanceof EditText){EditText e=(EditText)child;e.setTextColor(FG);e.setTextSize(15);e.setPadding(dp(15),dp(11),dp(15),dp(11));e.setBackground(rounded(0xff222223,16));}
LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);parent.addView(child,lp);}
 void paper(LinearLayout group){
  group.setBackground(rounded(PAPER,20));
  for(int i=0;i<group.getChildCount();i++){
    View v=group.getChildAt(i);
    if(v instanceof Button && !(v instanceof Switch))continue;
    if(v instanceof TextView){TextView label=(TextView)v;label.setTextColor(label.getCurrentTextColor()==MUTED?0xff454549:BG);}
  }
 }
 LinearLayout card(LinearLayout root,String title){
   LinearLayout p=column();p.setPadding(dp(18),dp(17),dp(18),dp(18));p.setBackground(rounded(PANEL,25));add(root,p,12);add(p,heading(title),0);return p;
 }
 Button button(String t,boolean primary,Runnable cb){Button b=new Button(this);b.setText(t);b.setTextColor(primary?0xff101011:FG);b.setTextSize(15);b.setAllCaps(false);b.setBackground(surface(primary?PAPER:0xff29292a,24));b.setMinHeight(dp(48));b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setLetterSpacing(0);b.setStateListAnimator(null);b.setPadding(dp(12),0,dp(12),0);b.setOnClickListener(v->cb.run());return b;}
 @Override public void onCreate(Bundle b){super.onCreate(b);Lang.init(this);appVersion=Updates.installed(this);bundle=ReleaseInfo.parse(appVersion,"",false);prefs=getSharedPreferences("bridge",MODE_PRIVATE);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);LinearLayout shell=column();shell.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff101011,0xff070708,0xff030303}));
 shell.setOnApplyWindowInsetsListener((v,insets)->{
    android.graphics.Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
    v.setPadding(pad.left+dp(16),pad.top+dp(5),pad.right+dp(16),pad.bottom+dp(9));return insets;});
 nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER);nav.setPadding(dp(5),dp(2),dp(5),dp(2));nav.setBackground(rounded(PANEL,38));tabs=new Button[4];String[] captions={Lang.t("Часы","Watch"),Lang.t("Голос","Voice"),Lang.t("Чаты","Chats"),Lang.t("Настройки","Settings")};
 for(int i=0;i<tabs.length;i++){final int index=i;
   Button t=button("",false,()->selectTab(index));t.setContentDescription(captions[i]);t.setMinWidth(0);t.setMinimumWidth(0);t.setPadding(0,dp(7),0,dp(6));t.setText(captions[i]);t.setTextSize(11);t.setSingleLine(true);
   t.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);t.setCompoundDrawablePadding(dp(3));
   LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(60),i==3?1.24f:1f);if(i>0)params.leftMargin=dp(4);nav.addView(t,params);tabs[i]=t;}
 viewport=new ScrollView(this);viewport.setFillViewport(true);viewport.setClipToPadding(false);viewport.setVerticalScrollBarEnabled(false);
 LinearLayout root=column();root.setPadding(0,0,0,dp(14));viewport.addView(root);shell.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));buildBanner(shell);add(shell,nav,4);setContentView(shell);
 pages=new LinearLayout[]{column(),column(),column(),column()};for(LinearLayout page:pages)add(root,page,0);
 pageTitle(pages[0],"CmfGram");pageTitle(pages[1],Lang.t("Голос","Voice"));pageTitle(pages[2],Lang.t("Чаты","Chats"));buildUpdateSettings();
 LinearLayout pairing=column();pairing.setPadding(dp(16),dp(compact()?9:13),dp(16),dp(15));pairing.setBackground(rounded(PANEL,24));add(pages[0],pairing,compact()?8:11);
 versionStatus=label("",15,compact()?MUTED:FG);if(!compact())add(pairing,versionStatus,0);
 install=button(Lang.t("Установить на часы","Install on watch"),true,()->new AlertDialog.Builder(this).setTitle(Lang.t("Установить CmfGram?","Install CmfGram?")).setMessage(Lang.t("Вернись к циферблату и закрой меню приложений на часах. Установится CmfGram 4.0.0. Держи часы рядом до завершения установки.","Return to the watch face and close Apps. Keep your watch nearby until CmfGram 4.0.0 is installed.")).setNegativeButton(Lang.t("Отмена","Cancel"),null).setPositiveButton(Lang.t("Установить","Install"),(d,w)->{if(!BridgeService.requestInstall())toast(Lang.t("Сначала запусти мост и дождись Bluetooth","Start the bridge and wait for Bluetooth"));}).show());add(pairing,install,compact()?0:8);
 if(compact())add(pairing,versionStatus,8);
 installState=label("",15,FG);add(pairing,installState,8);
 inspectWatch=button(Lang.t("Проверить версию на часах","Check watch version"),false,()->{
   if(BridgeService.queue(BridgeService.READ_VERSION))refreshState();
   else toast(Lang.t("Дождись подключения и заверши диктовку","Wait for connection and finish dictating"));
 });
 add(pairing,inspectWatch,8);
 versionHelp=label("",14,MUTED);add(pairing,versionHelp,6);
 Button loaderGuide=button(Lang.t("Как установить FMC?","How to install FMC"),false,this::fmcGuide);
 add(pairing,loaderGuide,8);
 LinearLayout extra=details(pairing,Lang.t("Установка вручную","Manual installation"));
 add(extra,button(Lang.t("Сохранить .wp2app отдельно","Save .wp2app separately"),false,()->exportFile()),8);
 add(extra,label(Lang.t("Запасной способ. Файл содержит личный ключ. Не пересылай его и удали после ручной установки.","Backup method. This file contains your private key. Never share it. Delete it after installation."),13,MUTED),7);
 LinearLayout chats=card(pages[2],Lang.t("Чаты exteraGram","exteraGram chats"));
 plugin=new Switch(this);plugin.setText(Lang.t("Использовать плагин","Use plugin"));plugin.setChecked(prefs.getBoolean("plugin",true));
 plugin.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("plugin",on).apply());
 notif=label("",15,FG);add(chats,notif,10);
 peersView=column();add(chats,peersView,8);
 add(chats,label(Lang.t("Открой чат в exteraGram → ⋮ → Плагины → CmfGram. Можно выбрать до 6 чатов.","In exteraGram, open a chat → ⋮ → Plugins → CmfGram. Select up to 6 chats."),14,MUTED),10);
 add(chats,label(Lang.t("Звезда закрепляет чат. Нажми на имя для настройки ответов.","Tap the star to pin. Tap the name to set replies."),14,MUTED),8);

 LinearLayout source=section(pages[2],Lang.t("Источник сообщений","Message source"));
 add(source,plugin,4);
 add(source,label(Lang.t("Останови мост для смены режима. Без плагина доступны только уведомления с кнопкой ответа.","Stop the bridge to switch. Without the plugin only notifications with a reply action work."),14,MUTED),8);
 add(source,button(Lang.t("Доступ к уведомлениям","Notification access"),false,()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))),10);
 LinearLayout offline=preference(Lang.t("История без телефона","Offline messages"),7);
 int[] hours={0,1,3,6,12,24};
 String[] labels={Lang.t("Не сохранять","Do not store"),Lang.t("1 час","1 hour"),Lang.t("3 часа","3 hours"),Lang.t("6 часов","6 hours"),Lang.t("12 часов","12 hours"),Lang.t("1 день","1 day")};
 Spinner retention=new Spinner(this);
 ArrayAdapter<String> limits=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels);
 retention.setAdapter(limits);
 for(int i=0;i<hours.length;i++)if(hours[i]==prefs.getInt("keepHours",0))retention.setSelection(i);
 retention.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
   public void onNothingSelected(AdapterView<?> p){}
   public void onItemSelected(AdapterView<?> p,View view,int pos,long id){
    if(prefs.getInt("keepHours",0)==hours[pos])return;
    prefs.edit().putInt("keepHours",hours[pos]).apply();
    toast(Lang.t("Настройка применится при связи с часами","Applies when connected"));
   }
 });
 add(offline,label(Lang.t("Хранить после потери связи","Keep after disconnect"),16,FG),12);
 add(offline,retention,10);
 int[] counts={1,3,6,12};
 Spinner amount=new Spinner(this);
 amount.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,
  new String[]{Lang.t("1 сообщение","1 message"),Lang.t("До 3 сообщений","Up to 3 messages"),Lang.t("До 6 сообщений","Up to 6 messages"),Lang.t("До 12 сообщений","Up to 12 messages")}));
 for(int i=0;i<counts.length;i++)if(prefs.getInt("keepCount",3)==counts[i])amount.setSelection(i);
 amount.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
  public void onNothingSelected(AdapterView<?> parent){}
  public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
   if(prefs.getInt("keepCount",3)==counts[pos])return;
   prefs.edit().putInt("keepCount",counts[pos]).apply();
   toast(Lang.t("Для загрузки истории нажми «Читать» на часах","Tap Read on your watch to load messages"));
  }
 });
 add(offline,label(Lang.t("Сообщений на каждый чат","Messages per chat"),16,FG),12);
 add(offline,amount,8);
 add(offline,label(Lang.t("Нажми «Читать» в нужных чатах, пока есть связь. Чем меньше выбрано чатов, тем больше места на каждый из них. Если места мало, останутся самые свежие сообщения. Длинные тексты сокращаются.","Tap Read in each chat while connected. Fewer chats allow more messages per chat. The newest messages take priority. Long texts are shortened."),14,MUTED),8);
 add(offline,label(Lang.t("Читать можно без PIN. Срок идёт от последней связи. Если приложение закрыто, оно очистит просроченные данные при запуске.","Offline reading works without a PIN. Retention starts at last contact. Expired data is cleared on launch if the app was closed."),14,MUTED),8);
 add(offline,button(Lang.t("Очистить и отключить","Clear and disable"),false,()->{
  prefs.edit().putInt("keepHours",0).apply();retention.setSelection(0);
  toast(Lang.t("Открой CmfGram на подключённых часах для очистки","Open CmfGram on the connected watch to clear"));
 }),8);
 LinearLayout media=section(pages[2],Lang.t("Фото и голосовые","Photos and voice notes"));
 add(media,label(Lang.t("Сообщение → «Читать» → «Фото», «Текст» или «Звук». Масштаб меняется колёсиком. Телефон распознаёт голосовые до 3 минут.","Open a message → Read → Photo, Text or Play. Use the crown to zoom. Voice notes up to 3 minutes are transcribed on your phone."),14,FG),8);
 LinearLayout opts=preference(Lang.t("Оповещения на часах","Watch alerts"),9);
 for(String[] pair:new String[][]{{"buzz",Lang.t("Вибрация часов","Vibrate watch")},{"live",Lang.t("Показывать новые сообщения","Show new messages")}}){
  Switch sw=new Switch(this);sw.setText(pair[1]);sw.setChecked(prefs.getBoolean(pair[0],true));sw.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(pair[0],on).apply());add(opts,sw,10);
 }
 LinearLayout replies=section(pages[2],Lang.t("Быстрые ответы","Quick replies"));
 add(replies,button(Lang.t("Шаблоны для чата","Per-chat replies"),false,this::perChat),12);
 add(replies,label(Lang.t("Общие ответы · до 36 символов","Default replies · up to 36 characters"),14,MUTED),12);
 EditText[] quick=new EditText[4];
 for(int i=0;i<4;i++){EditText q=new EditText(this);q.setSingleLine(true);q.setText(prefs.getString("q"+i,(Lang.english?Lang.replies:Speech.DEFAULT)[i]));quick[i]=q;add(replies,q,8);}
 add(replies,button(Lang.t("Сохранить ответы","Save replies"),true,()->{
  SharedPreferences.Editor ed=prefs.edit();
  for(int i=0;i<4;i++){String t=quick[i].getText().toString().trim();if(t.isEmpty()||t.length()>36||t.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>78){toast(Lang.t("Заполни все ответы, до 36 символов","Fill in every reply, up to 36 characters"));return;}ed.putString("q"+i,t);}
  ed.apply();toast(Lang.t("Сохранено","Saved"));
 }),8);
 add(pages[2],button(Lang.t("Править длинную диктовку","Edit long dictation"),false,()->{
  BridgeService.Edit e=BridgeService.edit;
  if(e==null||!ChatProvider.selected(e.peer)){toast(Lang.t("На часах нажми «Править» и открой exteraGram","Tap Edit on your watch and open exteraGram"));return;}
  EditText field=new EditText(this);field.setText(e.text);field.setMaxLines(9);
  new AlertDialog.Builder(this).setTitle(Lang.t("Черновик на часах","Watch draft")).setView(field).setPositiveButton(Lang.t("На часы","To watch"),(d,w)->{
    String t=field.getText().toString().trim();
    if(BridgeService.edit==e&&ChatProvider.selected(e.peer)&&!t.isEmpty())e.changed=t;else toast(Lang.t("Открой черновик заново","Reopen draft"));
  }).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
 }),9);
 LinearLayout mic=card(pages[1],Lang.t("Голос в текст","Voice to text"));
 voice=new Switch(this);voice.setText(Lang.t("Диктовка с часов","Watch dictation"));voice.setChecked(prefs.getBoolean("voice",false)&&micGranted());add(mic,voice,10);
 voice.setOnCheckedChangeListener((v,on)->{
  if(syncVoice)return;
  if(voice.isChecked()&&!micGranted()){voice.setChecked(false);requestMic();return;}
  setVoice(voice.isChecked());
 });
 add(mic,label(Lang.t("Сначала проверь микрофон. На часах нажми «Голос», закончи кнопкой «Стоп» и проверь текст.","Test your mic first. Tap Voice on your watch, tap Stop when done, then check the text."),15,MUTED),6);

 LinearLayout audio=card(pages[1],Lang.t("Микрофон","Microphone"));
 add(audio,label(Lang.t("Проверка включит диктовку. Текст останется здесь и не уйдёт в чат.","Testing enables dictation. The text stays here and will not be sent."),14,MUTED),8);
 voiceState=label("",14,FG);add(audio,voiceState,9);
 chooseMic=button(Lang.t("Выбрать микрофон","Choose microphone"),false,this::pickMic);add(audio,chooseMic,9);
 micTest=button(Lang.t("Проверить диктовку","Test dictation"),true,this::checkMic);add(audio,micTest,8);
 openPermissions=button(Lang.t("Открыть разрешения приложения","Open app permissions"),false,this::openMicSettings);add(audio,openPermissions,8);
 testLabel=label("",15,FG);add(audio,testLabel,6);
 LinearLayout speech=card(pages[1],Lang.t("Обработка текста","Text processing"));
 Switch correction=new Switch(this);correction.setText(Lang.t("Автозамена","Auto-correction"));correction.setChecked(prefs.getBoolean("correction",false));
 correction.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("correction",on).apply());add(speech,correction,6);
 add(speech,button(Lang.t("Словарь замен","Replacement dictionary"),false,this::dictionary),4);
 Switch punct=new Switch(this);punct.setText(Lang.t("Пунктуация","Punctuation"));punct.setChecked(prefs.getBoolean("punct",true));
 punct.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("punct",on).apply());add(speech,punct,6);
 LinearLayout model=section(pages[1],Lang.t("Распознавание речи","Speech recognition"));
 RadioGroup engines=new RadioGroup(this);
 String[] modes={"Telegram TinyASR · Русский","Telegram TinyASR · English","GigaAM v3 · RU","Vosk · RU"};
 for(int k=0;k<modes.length;k++){
  RadioButton r=new RadioButton(this);r.setId(View.generateViewId());r.setText(modes[k]);r.setTextColor(FG);r.setMinHeight(dp(46));engines.addView(r);
  if(k==Tiny.choice(this))r.setChecked(true);
 }
 engines.setOnCheckedChangeListener((group,id)->{int pos=group.indexOfChild(group.findViewById(id));if(pos>=0)prefs.edit().putInt("engine",pos).apply();});
 add(model,engines,6);
 add(model,label(Lang.t("Офлайн. TinyASR сам расставляет знаки. Для входящих голосовых при выборе Vosk используется GigaAM.","Offline. TinyASR adds punctuation. With Vosk selected, GigaAM transcribes incoming audio."),14,MUTED),6);
 toggleOption(model,"CmfGram Quick","cmfQuick",true);
 add(model,label(Lang.t("В списке чатов нажми «Голос» и скажи «Напиши Саше, буду через пять минут». Проверь получателя и текст. Нужен плагин.","Tap Voice in the chat list and say “Message Alex, I’ll be there in five minutes”. Review recipient and text. Plugin required."),14,MUTED),6);
 add(model,button(Lang.t("Наушники для голосовых","Voice note headphones"),false,this::listenPicker),10);
 add(model,label(Lang.t("Подключи Bluetooth-наушники к телефону, выбери их здесь и нажми «Звук» под голосовым на часах.","Connect headphones to the phone, select them here and tap Play under a voice note on your watch."),14,MUTED),6);
 LinearLayout fmc=section(pages[1],Lang.t("Загрузчик FMC · эксперимент","FMC loader · experimental"));
 add(fmc,button(Lang.t("Микрофон CMF · эксперимент","CMF mic · experimental"),false,()->loaderDialog(false)),10);
 add(fmc,button(Lang.t("Вернуть загрузчик FMC","Restore FMC loader"),false,()->loaderDialog(true)),6);
 add(fmc,label(Lang.t("Только для Watch 3 Pro с FMC. Установка загрузчика меняет доступ к микрофону для всех приложений на часах.","Only for Watch 3 Pro with FMC. This affects mic access for all watch apps."),13,MUTED),7);
 LinearLayout connection=column();connection.setPadding(dp(17),dp(compact()?10:17),dp(17),dp(compact()?10:17));connection.setBackground(rounded(PANEL,25));
 LinearLayout.LayoutParams block=new LinearLayout.LayoutParams(-1,-2);block.topMargin=dp(10);
 pages[0].addView(dashboard(),1,new LinearLayout.LayoutParams(-1,-2));pages[0].addView(connection,2,block);
 LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
 TextView watchName=label("CMF Watch 3 Pro",18,FG);watchName.setTypeface(Typeface.create("sans-serif-medium",0));header.addView(watchName,new LinearLayout.LayoutParams(0,-2,1));
 ble=label("BLE",12,MUTED);ble.setTypeface(Typeface.MONOSPACE);header.addView(ble);
 add(connection,header,0);
 track=new Matrix.Track(this);LinearLayout.LayoutParams strip=new LinearLayout.LayoutParams(-1,dp(compact()?21:35));strip.topMargin=dp(compact()?4:8);connection.addView(track,strip);
 LinearLayout steps=new LinearLayout(this);
 for(String word:new String[]{"Bluetooth",Lang.t("Мост","Bridge"),Lang.t("Часы","Watch")}){TextView tx=label(word,12,MUTED);tx.setGravity(Gravity.CENTER);steps.addView(tx,new LinearLayout.LayoutParams(0,-2,1));}
 add(connection,steps,4);
 state=label("",15,FG);add(connection,state,8);
 spinner=new Spinner(this);spinner.setMinimumHeight(dp(46));spinner.setPadding(dp(10),0,dp(6),0);spinner.setBackground(rounded(0xff262627,13));
 adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new ArrayList<>());adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);add(connection,spinner,8);
 empty=label(Lang.t("Найди часы и запусти мост.","Find your watch and start the bridge."),15,FG);add(connection,empty,compact()?5:10);
 findWatch=button(Lang.t("Найти часы","Find watch"),false,()->scan());findWatch.setCompoundDrawablePadding(dp(5));findWatch.setCompoundDrawables(new Matrix.Icon(3,FG,dp(19)),null,null,null);
 start=button(Lang.t("Запустить мост","Start bridge"),true,()->toggle());start.setCompoundDrawablePadding(dp(5));
 for(Button t:new Button[]{start,findWatch}){t.setTextSize(14);t.setMinWidth(0);t.setPadding(dp(11),dp(8),dp(11),dp(8));}
 start.setContentDescription(Lang.t("Запустить мост","Start bridge"));findWatch.setContentDescription(Lang.t("Поиск часов по Bluetooth","Bluetooth watch search"));
 if(getResources().getConfiguration().screenWidthDp<350||getResources().getConfiguration().fontScale>1.2f){
   findWatch.setCompoundDrawables(null,null,null,null);
 }
 pair(connection,findWatch,start,-2);
 LinearLayout pinCard=column();pinCard.setPadding(dp(17),dp(compact()?9:14),dp(17),dp(compact()?10:14));pinCard.setBackground(rounded(PANEL,24));
 LinearLayout.LayoutParams pinParams=new LinearLayout.LayoutParams(-1,-2);pinParams.topMargin=dp(compact()?8:11);pages[0].addView(pinCard,3,pinParams);
 LinearLayout pinLine=new LinearLayout(this);pinLine.setGravity(Gravity.CENTER_VERTICAL);
 LinearLayout digits=column();pinHint=label(Lang.t("PIN для часов","Watch PIN"),14,MUTED);add(digits,pinHint,0);
 code=label("",24,FG);code.setTypeface(Typeface.MONOSPACE);code.setLetterSpacing(.08f);code.setSaveEnabled(false);add(digits,code,0);
 show=button(Lang.t("Показать PIN","Show PIN"),true,()->{
   if(!BridgeService.needsPin(this)){selectTab(3);viewport.post(()->viewport.scrollTo(0,0));return;}
   revealed=!revealed;updateCode();
 });
 show.setTextSize(14);show.setMinWidth(0);show.setPadding(dp(13),dp(5),dp(13),dp(5));
 if(getResources().getConfiguration().fontScale>1.18f){
    add(pinCard,digits,0);add(pinCard,show,8);
 }else{pinLine.addView(digits,new LinearLayout.LayoutParams(0,-2,1));pinLine.addView(show);add(pinCard,pinLine,0);}
 setupText=label("",14,MUTED);add(pinCard,setupText,compact()?3:7);
 LinearLayout help=details(pages[0],Lang.t("Если нет связи","Connection help"));help.setPadding(dp(16),dp(8),dp(16),dp(16));help.setBackground(rounded(PANEL,20));
 add(help,label(Lang.t("Если видишь клавиатуру на часах, нажми «Показать PIN». Без PIN нужен CmfGram 4.0.0 на часах. Закрой вкладку FMC и другие мосты. Открой Nothing X, затем CmfGram на часах. Чтобы сменить режим чатов, останови мост.","If the keypad appears, tap Show PIN. PIN-free access requires CmfGram 4.0.0 on the watch. Close FMC and other bridges. Open Nothing X and then CmfGram on the watch. Stop the bridge to switch sources."),14,FG),6);
 selectTab(pageOf(getIntent()));updateCode();refreshDevices();refreshState();Updates.start(this);refreshUpdates();
 if(!prefs.getBoolean("tutorial50",false)&&!getIntent().hasExtra("screen"))guide(0);}
 int pageOf(Intent i){int p=i.getIntExtra("screen",0);return p>=0&&p<4?p:0;}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);selectTab(pageOf(i));if(pageOf(i)==3)viewport.post(()->viewport.scrollTo(0,0));}
 private LinearLayout releaseBanner,releaseDetails;
 private TextView bannerTitle,releaseTitle,releaseNotes,updateStatus;
 private Button checkUpdates,systemAlerts;
 private boolean updatesBusy;
 private long remindAt;
 private final SharedPreferences.OnSharedPreferenceChangeListener updateChanges=(p,k)->refreshUpdates();
 private void buildBanner(LinearLayout shell){
  releaseBanner=new LinearLayout(this);releaseBanner.setGravity(Gravity.CENTER_VERTICAL);
  releaseBanner.setBackground(surface(PAPER,21));releaseBanner.setPadding(dp(15),dp(10),dp(13),dp(10));
  ImageView arrow=new ImageView(this);arrow.setImageDrawable(new Matrix.Icon(6,Matrix.RED,dp(25)));
  releaseBanner.addView(arrow,new LinearLayout.LayoutParams(dp(28),dp(28)));
  LinearLayout title=column();title.setPadding(dp(12),0,dp(4),0);
  bannerTitle=label("",16,BG);bannerTitle.setTypeface(Typeface.create("sans-serif-medium",0));
  add(title,bannerTitle,0);add(title,label(Lang.t("Что нового и как установить","Changes and installation"),13,0xff48484b),1);
  releaseBanner.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  ImageView more=new ImageView(this);more.setImageDrawable(new Matrix.Icon(7,BG,dp(22)));
  releaseBanner.addView(more,new LinearLayout.LayoutParams(dp(24),dp(24)));
  releaseBanner.setOnClickListener(v->{offsets[3]=0;selectTab(3);viewport.post(()->viewport.scrollTo(0,0));});
  releaseBanner.setVisibility(View.GONE);add(shell,releaseBanner,6);
 }
 private void openWeb(String url){
  try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));}
  catch(RuntimeException e){new AlertDialog.Builder(this).setTitle(Lang.t("Открой ссылку в браузере","Open link in browser")).setMessage(url)
   .setPositiveButton(Lang.t("Копировать","Copy"),(dialog,w)->getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("CmfGram",url)))
   .setNegativeButton(Lang.t("Закрыть","Close"),null).show();}
 }
 void fmcGuide(){
  ScrollView pane=new ScrollView(this);LinearLayout box=column();pane.addView(box);
  box.setPadding(dp(22),dp(6),dp(22),dp(12));
  add(box,label(Lang.t("FMC — сторонняя прошивка для часов. С её помощью загрузчик App Loader устанавливает приложения, включая CmfGram.","FMC is third-party firmware. Its App Loader installs watch apps including CmfGram."),16,FG),8);
  add(box,label(Lang.t("Если CmfGram уже работает, менять прошивку не нужно.","If CmfGram already works, keep the current firmware."),15,FG),14);
  add(box,label(Lang.t("Первая установка","First install"),16,FG),18);
  add(box,label(Lang.t("1. Останови мост CmfGram. На Android открой сайт FMC в Chrome или используй FMC Companion.","1. Stop the bridge. Open FMC in Chrome on Android or use FMC Companion."),14,MUTED),8);
  add(box,label(Lang.t("2. Подключи CMF Watch 3 Pro. В разделе Firmware выбери FMC для своей модели. Следуй подсказкам FMC и проверь установку App Loader.","2. Connect CMF Watch 3 Pro. Select the firmware for your model. Follow FMC instructions and verify App Loader."),14,MUTED),10);
  add(box,label(Lang.t("3. Закрой FMC и запусти мост. Нажми «Установить на часы». Если включён PIN, на вкладке «Часы» нажми «Показать PIN» и введи его на часах.","3. Close FMC and start the bridge. Tap Install on watch. If PIN is on, tap Show PIN in Watch and enter it on your watch."),14,MUTED),10);
  add(box,label(Lang.t("Проверь модель и заряд. Прочти предупреждения FMC и не прерывай установку.","Check model and charge. Read the FMC warnings. Do not interrupt installation."),14,0xffffa99f),14);
  add(box,button("FMC Companion",false,()->openWeb(ReleaseInfo.COMPANION)),8);
  new AlertDialog.Builder(this).setTitle(Lang.t("FMC для Watch 3 Pro","FMC for Watch 3 Pro")).setView(pane)
   .setNegativeButton(Lang.t("Закрыть","Close"),null).setPositiveButton(Lang.t("Прошивки FMC","FMC firmware"),(d,i)->openWeb(ReleaseInfo.FMC)).show();
 }
 private Switch updateSwitch(LinearLayout panel,String key,String caption,boolean enabled){
  SharedPreferences prefs=Updates.prefs(this);
  Switch sw=new Switch(this);sw.setText(caption);sw.setChecked(prefs.getBoolean(key,enabled));
  sw.setOnCheckedChangeListener((v,on)->{
   prefs.edit().putBoolean(key,on).apply();
   if(key.equals(Updates.AUTO)){
    Updates.schedule(this);if(on)Updates.check(this,false,null);
   }
   if(key.equals(Updates.NOTIFY)&&on&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){
    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},41);
   }
   Updates.notifyOnce(this);refreshUpdates();
  });
  add(panel,sw,3);return sw;
 }
 private void buildUpdateSettings(){
  LinearLayout page=pages[3];pageTitle(page,Lang.t("Настройки","Settings"));
  releaseDetails=card(page,Lang.t("Доступно обновление","Update available"));
  releaseTitle=label("",23,BG);add(releaseDetails,releaseTitle,10);
  releaseNotes=label("",15,BG);add(releaseDetails,releaseNotes,10);
  add(releaseDetails,label(Lang.t("В разделе Assets скачай APK и плагин. Установи APK поверх CmfGram, затем открой плагин в exteraGram и обнови приложение на часах.","Download the APK and plugin from Assets. Install over CmfGram, open the plugin in exteraGram and update your watch."),14,0xff47474b),12);
  add(releaseDetails,button(Lang.t("Открыть релиз на GitHub","Open GitHub release"),false,()->{
   ReleaseInfo r=Updates.current(this);if(r!=null)openWeb(r.link());
  }),15);
  Button later=button(Lang.t("Напомнить завтра","Remind me tomorrow"),false,()->{
   ReleaseInfo r=Updates.current(this);if(r!=null)Updates.later(this,r);
   refreshUpdates();toast(Lang.t("Напомним через сутки","Reminder in 24 hours"));
  });
  later.setTextColor(BG);later.setBackground(surface(0xffdcdcdf,24));add(releaseDetails,later,8);
  paper(releaseDetails);
  LinearLayout security=card(page,Lang.t("Подключение часов","Watch connection"));
  requirePin=new Switch(this);requirePin.setText(Lang.t("Запрашивать PIN","Require PIN"));requirePin.setChecked(BridgeService.needsPin(this));add(security,requirePin,3);
  requirePin.setOnCheckedChangeListener((v,on)->{
    if(binding)return;
    binding=true;requirePin.setChecked(!on);binding=false;
    if(BridgeService.changingApp()){toast(Lang.t("Дождись окончания установки","Wait for installation"));return;}
    String hint=on?Lang.t("Введи четыре цифры с вкладки «Часы» при открытии CmfGram на часах.","Enter the four digits shown under Watch each time you open CmfGram."):Lang.t("Кто возьмёт твои привязанные часы, сможет открыть чаты и отправлять сообщения. Шифрование связи сохранится.","Anyone holding your paired watch can read chats and send messages. The link stays encrypted.");
    new AlertDialog.Builder(this).setTitle(on?Lang.t("Включить запрос PIN?","Enable PIN?"):Lang.t("Подключаться без PIN?","Connect without PIN?"))
      .setMessage(hint+Lang.t("\n\nМост остановится. Запусти его и открой CmfGram 4.0.0 на часах заново.","\n\nThe bridge will stop. Restart it and reopen CmfGram 4.0.0 on your watch."))
      .setNegativeButton(Lang.t("Отмена","Cancel"),null).setPositiveButton(on?Lang.t("Включить","Enable"):Lang.t("Отключить","Disable"),(d,w)->changeSecurity(on,false)).show();
  });
  add(security,label(Lang.t("Код из четырёх цифр находится на вкладке «Часы». Чтобы подключаться без него, установи на часы CmfGram 4.0.0.","Find the four digits under Watch. PIN-free access requires CmfGram 4.0.0 on the watch."),14,MUTED),4);
  regenerate=button(Lang.t("Сменить PIN","Change PIN"),false,()->new AlertDialog.Builder(this).setTitle(Lang.t("Сменить PIN?","Change PIN?"))
   .setMessage(Lang.t("Мост остановится. Запусти его и введи новый PIN с вкладки «Часы».","The bridge will stop. Restart it and enter the new PIN from Watch."))
   .setNegativeButton(Lang.t("Отмена","Cancel"),null).setPositiveButton(Lang.t("Сменить","Change"),(d,w)->changeSecurity(true,true)).show());
  add(security,regenerate,10);
  LinearLayout sending=card(page,Lang.t("Отправка","Sending"));
  toggleOption(sending,Lang.t("Отмена отправки","Undo send"),"undo",true);
  number26(sending,"delay",Lang.t("Время отмены","Undo window"),4,10,Lang.t(" с"," s"));
  add(sending,label(Lang.t("До конца отсчёта текст можно вернуть в черновик. Для отмены нажми кнопку на часах.","Tap Cancel on your watch before the countdown ends to return to the draft."),14,MUTED),6);
  LinearLayout more=card(page,Lang.t("Часы и переписка","Watch and messages"));
  add(more,button(Lang.t("Цвет и размер сообщений","Color and message size"),false,this::design),8);
  sync26=label("",14,MUTED);add(more,sync26,6);
  add(more,button(Lang.t("Четыре реакции","Four reactions"),false,this::reactions),8);
  toggleOption(more,Lang.t("Остановка по фразе","Stop by voice"),"hotstop",false);
  Button phrase=button(prefs.getString("stopPhrase",StopPhrase.DEFAULT),false,()->{});
  phrase.setOnClickListener(v->stopEditor(phrase));add(more,phrase,8);
  add(more,label(Lang.t("Нажми на фразу, чтобы изменить её. Только во время диктовки. Дополнительное распознавание расходует заряд.","Tap the phrase to edit. Dictation only. Extra recognition uses battery."),14,MUTED),4);
  toggleOption(more,Lang.t("Очередь при обрыве связи","Queue on disconnect"),"queue25",true);
  add(more,label(Lang.t("Один обычный текст до 10 минут. Оставь приложение открытым на часах. Уже переданные сообщения не повторяются.","One plain text for 10 minutes. Keep watch app open. No replay after handoff."),14,MUTED),6);
  toggleOption(more,Lang.t("CmfGram Live · обновлять ленту","CmfGram Live · refresh timeline"),"live25",true);
  toggleOption(more,Lang.t("CmfGram Focus · только избранные","CmfGram Focus · favorites only"),"focus25",false);
  add(more,label(Lang.t("Focus отключает всплывающие уведомления и вибрацию CmfGram для чатов без звезды. Live обновляет открытый чат на последних сообщениях вне экономии заряда.","Focus silences CmfGram alerts in unstarred chats. Live refreshes the latest messages outside battery saver."),14,MUTED),4);
  add(more,button(Lang.t("Совместимость и журнал","Compatibility and log"),false,this::diagnostics),8);
  LinearLayout power=card(page,Lang.t("Питание","Power"));
  Switch eco=new Switch(this);eco.setText(Lang.t("Экономия заряда","Battery saver"));eco.setChecked(prefs.getBoolean("eco",false));add(power,eco,5);
  eco.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("eco",on).apply());
  add(power,label(Lang.t("Отключает анимации на часах и реже проверяет чаты в простое. Сообщения могут прийти чуть позже.","Disables watch animations and checks chats less often when idle. Messages may arrive a little later."),14,MUTED),6);
  toggleOption(power,Lang.t("Автоэкономия","Automatic saver"),"autoEco",true);
  number26(power,"ecoLimit",Lang.t("Порог заряда","Battery threshold"),20,100,"%");
  add(power,label(Lang.t("Срабатывает по заряду телефона или подключённых часов. Ручной режим имеет приоритет.","Uses the phone or connected watch battery. Manual saver takes priority."),14,MUTED),6);
  add(power,button(Lang.t("Статистика и заряд","Usage and battery"),false,this::usage),10);
  add(page,button(Lang.t("Как пользоваться CmfGram","Using CmfGram"),false,()->guide(0)),10);
  LinearLayout config=card(page,Lang.t("Обновления","Updates"));
  add(config,label("CmfGram "+Updates.installed(this),21,FG),10);
  add(config,label(Updates.buildLabel(this),14,MUTED),2);
  updateStatus=label("",14,MUTED);add(config,updateStatus,5);
  checkUpdates=button(Lang.t("Проверить обновления","Check for updates"),true,()->{Updates.check(this,true,null);refreshUpdates();});
  add(config,checkUpdates,14);
  add(config,button(Lang.t("Все релизы на GitHub","All GitHub releases"),false,()->openWeb(ReleaseInfo.REPO)),8);
  divider(config);
  updateSwitch(config,Updates.AUTO,Lang.t("Автопроверка","Automatic checks"),true);
  add(config,label(Lang.t("Примерно раз в 6 часов. Данные чатов не передаются.","About every 6 hours. No chat data is shared."),13,MUTED),0);
  updateSwitch(config,Updates.NOTIFY,Lang.t("Уведомления на телефоне","Phone notifications"),true);
  systemAlerts=button(Lang.t("Разрешить уведомления","Allow notifications"),false,()->{
   if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&
      !Updates.prefs(this).getBoolean("asked",false)){
    Updates.prefs(this).edit().putBoolean("asked",true).apply();
    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},41);return;
   }
   try{startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));}
   catch(RuntimeException ignored){openMicSettings();}
  });
  add(config,systemAlerts,2);
  updateSwitch(config,Updates.WATCH,Lang.t("Показывать на часах","Show on watch"),true);
  updateSwitch(config,Updates.BETA,Lang.t("Получать бета-версии","Include beta releases"),false);
  add(config,label(Lang.t("Новые версии устанавливаются вручную. Скачивай APK и плагин из одного релиза.","Install manually. Use the APK and plugin from the same release."),13,MUTED),7);
  LinearLayout help=section(page,Lang.t("Прошивка часов","Watch firmware"));
  add(help,label(Lang.t("Для установки CmfGram на Watch 3 Pro нужен загрузчик FMC App Loader. Если приложение уже работает, менять прошивку не нужно.","Watch 3 Pro requires FMC App Loader. Keep your firmware if CmfGram already works."),15,FG),10);
  add(help,button(Lang.t("Как установить FMC?","How to install FMC"),false,this::fmcGuide),12);
  LinearLayout project=card(page,Lang.t("Проект CmfGram","CmfGram project"));
  add(project,external(Lang.t("Канал в Telegram","Telegram channel"),15,"https://t.me/tmmornc"),10);
  add(project,external(Lang.t("Поддержать проект","Support the project"),14,"https://www.donationalerts.com/r/tmmorn"),8);
  add(project,label(Lang.t("Добровольный донат через DonationAlerts","Optional donation via DonationAlerts"),13,MUTED),7);
  add(project,button(Lang.t("Сообщить об ошибке","Report a bug"),false,this::bug),10);
  add(project,button(Lang.t("Язык","Language"),false,()->new AlertDialog.Builder(this).setTitle("Язык / Language")
   .setSingleChoiceItems(new String[]{"Русский","English"},Lang.english?1:0,(d,i)->{
    d.dismiss();if((i==1)==Lang.english)return;
    prefs.edit().putBoolean("english",i==1).apply();Lang.init(this);recreate();
   }).show()),8);
  page.removeView(config);page.addView(config,1);
 }
 private boolean updateDue(){return remindAt!=0&&System.currentTimeMillis()>=remindAt;}
 void refreshUpdates(){
  if(checkUpdates==null)return;
  SharedPreferences p=Updates.prefs(this);
  ReleaseInfo r=Updates.current(this);updatesBusy=Updates.checking();
  boolean later=r!=null&&Updates.snoozed(p,r);
  remindAt=later?p.getLong("until",0):0;
  releaseBanner.setVisibility(r!=null&&!later&&selectedTab!=3?View.VISIBLE:View.GONE);
  releaseDetails.setVisibility(r!=null&&!later?View.VISIBLE:View.GONE);
  if(r!=null){
   bannerTitle.setText(Lang.t("Доступна версия ","Version available ")+r.version+(r.beta?Lang.t(" · бета"," · beta"):""));
   releaseTitle.setText("CmfGram "+r.version+(r.beta?Lang.t(" · бета"," · beta"):""));
   releaseNotes.setText(r.notes.isEmpty()?Lang.t("Описание доступно на GitHub.","Description on GitHub."):r.notes);
  }
  long checked=p.getLong("checked",0);
  boolean cached=p.contains("failure"),web=p.contains("webTag");
  String status=updatesBusy?Lang.t("Проверяю GitHub…","Checking GitHub…"):cached?p.getString("failure",""):
    web?Lang.t("Проверено через страницу релизов","Checked via releases page"):checked==0?Lang.t("Проверка ещё не запускалась","Not checked yet"):later?Lang.t("Напомним через сутки","Reminder in 24 hours"):r==null?Lang.t("Новых версий нет","Up to date"):Lang.t("Новая версия доступна","New version available");
  java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("dd.MM, HH:mm",Locale.ROOT);
  if(!updatesBusy){
   ReleaseInfo published=ReleaseInfo.parse(p.getString(web?"webTag":"stable",""),"",false);
   if(published!=null){
    status+="\n"+(cached?Lang.t("Сохранённый релиз","Saved release"):Lang.t("Релиз на GitHub","GitHub release"))+" · "+published.version;
    if(bundle!=null&&bundle.compareTo(published)>0&&r==null)
      status+=Lang.t("\nНа телефоне установлена более новая версия.","\nNewer version on phone.");
   }
   if(web&&!p.getBoolean("webVerified",false))status+=Lang.t("\nНаличие APK не подтверждено","\nAPK unavailable or unverified");
   if(web&&p.getBoolean(Updates.BETA,false))status+=Lang.t("\nБета-версии не проверены","\nBetas not checked");
   long stamp=web?p.getLong("webTime",0):checked;
   if(stamp>0)status+="\n"+(cached?Lang.t("Данные за ","Data from "):Lang.t("Проверено ","Checked "))+fmt.format(new Date(stamp));
   if(cached){
    long both=Math.min(p.getLong("apiAfter",0),p.getLong("webAfter",0));
    if(both>System.currentTimeMillis())status+=Lang.t("\nПовтор после ","\nRetry after ")+fmt.format(new Date(both));
   }
  }
  if(p.getBoolean("jobError",false))status+=Lang.t("\nФоновая проверка недоступна","\nBackground checks unavailable");
  updateStatus.setText(status);checkUpdates.setEnabled(!updatesBusy);
  checkUpdates.setAlpha(updatesBusy?.55f:1);
  systemAlerts.setVisibility(p.getBoolean(Updates.NOTIFY,true)&&!Updates.allowed(this)?View.VISIBLE:View.GONE);
 }
 @Override protected void onStart(){super.onStart();Updates.prefs(this).registerOnSharedPreferenceChangeListener(updateChanges);refreshUpdates();}
 @Override protected void onStop(){Updates.prefs(this).unregisterOnSharedPreferenceChangeListener(updateChanges);super.onStop();}

 void dictionary(){
   LinearLayout box=column();box.setPadding(dp(20),dp(10),dp(20),dp(6));
   add(box,label(Lang.t("По строке на замену: ошибка = исправление. До 64 правил. Применяется перед пунктуацией.","One rule per line, error = correction. Up to 64 rules."),14,MUTED),2);
   EditText text=new EditText(this);text.setMinLines(5);text.setMaxLines(9);text.setText(prefs.getString("rules",Extras.RULES));add(box,text,8);
   AlertDialog d=new AlertDialog.Builder(this).setTitle(Lang.t("Словарь замен","Replacement dictionary")).setView(box).setPositiveButton(Lang.t("Сохранить","Save"),null).setNeutralButton(Lang.t("Примеры","Examples"),null).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
   d.getButton(-3).setOnClickListener(v->text.setText(Extras.RULES));
   d.getButton(-1).setOnClickListener(v->{String str=text.getText().toString();if(!Extras.valid(str)){text.setError(Lang.t("Проверь формат: ошибка = исправление","Use error = correction"));return;}prefs.edit().putString("rules",str).apply();d.dismiss();toast(Lang.t("Словарь сохранён","Dictionary saved"));});
 }
 void perChat(){
  List<ChatProvider.Peer> list=ChatProvider.peers();
  if(!plugin.isChecked()||list.isEmpty()){toast(Lang.t("Запусти мост, открой exteraGram и выбери чаты","Start bridge and select chats in exteraGram"));return;}
  String[] names=new String[list.size()];for(int i=0;i<names.length;i++){ChatProvider.Peer peer=list.get(i);names[i]=peer.title+(prefs.contains("quick."+peer.id+".0")?"  •":"");}
  new AlertDialog.Builder(this).setTitle(Lang.t("Выбери чат","Select chat")).setItems(names,(d,i)->peerEditor(list.get(i))).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
 }
 void peerEditor(ChatProvider.Peer peer){
  if(!ChatProvider.selected(peer.id))return;
  String key="quick."+peer.id+".";LinearLayout body=column();body.setPadding(dp(20),0,dp(20),dp(8));ScrollView pane=new ScrollView(this);pane.addView(body);
  EditText[] fields=new EditText[4];
  for(int i=0;i<4;i++){EditText q=new EditText(this);q.setSingleLine(true);q.setText(prefs.getString(key+i,prefs.getString("q"+i,(Lang.english?Lang.replies:Speech.DEFAULT)[i])));fields[i]=q;add(body,q,9);}
  AlertDialog d=new AlertDialog.Builder(this).setTitle(peer.title).setView(pane).setNegativeButton(Lang.t("Отмена","Cancel"),null).setNeutralButton(Lang.t("К общим","Use defaults"),(dlg,w)->{SharedPreferences.Editor ed=prefs.edit();for(int i=0;i<4;i++)ed.remove(key+i);ed.apply();toast(Lang.t("Общие шаблоны","Default replies"));}).setPositiveButton(Lang.t("Сохранить","Save"),null).show();
  d.getButton(-1).setOnClickListener(v->{
   if(!ChatProvider.selected(peer.id)){d.dismiss();toast(Lang.t("Выбери чат заново","Reselect chat"));return;}
   SharedPreferences.Editor ed=prefs.edit();
   for(int i=0;i<4;i++){String t=fields[i].getText().toString().trim();if(t.isEmpty()||t.length()>36||t.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>78){fields[i].setError(Lang.t("От 1 до 36 символов","1 to 36 characters"));return;}ed.putString(key+i,t);}
   ed.apply();d.dismiss();toast(Lang.t("Шаблоны сохранены","Replies saved"));
  });
 }
 void selectTab(int index){
  if(index!=0&&revealed)hideDigits.run(); offsets[selectedTab]=viewport.getScrollY();selectedTab=index;
  for(int i=0;i<pages.length;i++){boolean active=i==index;
     pages[i].setVisibility(active?View.VISIBLE:View.GONE);
     Button tab=tabs[i];tab.setSelected(active);tab.setBackground(surface(0,30));
     tab.setTextColor(active?FG:0xffaaaab0);tab.setCompoundDrawables(null,new Matrix.Icon(i==0?13:i==3?9:i,active?FG:0xff97979e,dp(24)),null,null);
     tab.setTypeface(Typeface.create(active?"sans-serif-medium":"sans-serif",0));
     tab.setTooltipText(tab.getContentDescription());}
  if(index==1)refreshAudio();viewport.post(()->viewport.scrollTo(0,offsets[selectedTab]));refreshUpdates();
 }
 String selectedAddress(){
  int i=spinner.getSelectedItemPosition();
  return i>=0&&i<addresses.size()?addresses.get(i):prefs.getString("address","");
 }
 String handsFree(){
  try{
   BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
   if(bt==null||!bt.isEnabled())return Lang.t("Включи Bluetooth","Turn on Bluetooth");
   if(bt.getProfileConnectionState(BluetoothProfile.HEADSET)==BluetoothProfile.STATE_CONNECTED)return Lang.t("Есть гарнитура · проверь диктовку","Headset found · test dictation");
   return Lang.t("Нет подключённой гарнитуры для звонков","No call headset connected");
  }catch(Exception e){return Lang.t("Android не показывает канал Bluetooth","Bluetooth route unavailable");}
 }
 boolean searching;
 void loaderDialog(boolean restore){
  if(!BridgeService.ready||BridgeService.installing||Voice.busy.get()){toast(Lang.t("Сначала запусти мост и дождись Bluetooth и закончи диктовку","Start bridge, wait for Bluetooth and finish dictating"));return;}
  new AlertDialog.Builder(this).setTitle(restore?Lang.t("Вернуть FMC db4f5fc?","Restore FMC db4f5fc?"):Lang.t("Заменить загрузчик на часах?","Replace watch loader?"))
   .setMessage((restore?Lang.t("Будет установлен загрузчик FMC для WP3 от 22 декабря. Прямой микрофон отключится.","Installs FMC WP3 loader from December 22. Direct mic access will stop."):Lang.t("Экспериментальная сборка PR #108. Возможны зависания, сбои приложений и потеря доступа к меню Apps. Восстановление требует рабочей связи BLE. Доступ к микрофону получат и другие приложения часов.","Experimental PR #108. May freeze, crash or disable Apps. Recovery requires working BLE. Other watch apps can also use the mic."))+Lang.t("\n\nВернись на циферблат, заверши звонок, заряди часы и телефон. Держи их рядом. Не закрывай мост до подтверждения результата.","\n\nReturn to the watch face, end calls, charge both devices and keep them close. Leave the bridge running until confirmed."))
   .setNegativeButton(Lang.t("Отмена","Cancel"),null).setPositiveButton(restore?Lang.t("Вернуть FMC","Restore FMC"):Lang.t("Принять риск и установить","Accept risk and install"),(d,i)->{
    if(!BridgeService.queue(restore?3:2))toast(Lang.t("Проверь связь с часами","Check watch connection"));
   }).show();
 }
 void pickMic(){
  if(!has()){ask();return;}
  if(searching||Voice.busy.get())return;
  searching=true;testLabel.setText(Lang.t("Ищу устройства для звонков…","Looking for call devices…"));refreshState();
  new Thread(()->{
   ArrayList<String> names=new ArrayList<>(),keys=new ArrayList<>();
   names.add(Lang.t("Часы · автоматически","Watch · automatic"));keys.add("");
   try{
    for(Route r:Voice.outputs(getSystemService(AudioManager.class))){names.add(Voice.display(r));keys.add(r.token());}
   }catch(RuntimeException ignored){}
   String info=Lang.t("H1 · нет профиля","H1 · no profile");
   try(CallProfile prof=new CallProfile(getApplicationContext())){
    if(prof.open()){
     info=Lang.t("H2 · нет подключённых устройств для звонков","H2 · no call devices");
     for(Route r:prof.list()){
      names.add((r.label.isEmpty()?"Bluetooth":r.label)+Lang.t(" · профиль звонков"," · call profile"));keys.add("call/"+r.token());
     }
    }
   }catch(Exception e){info=Lang.t("Проверь доступ к устройствам поблизости","Check nearby device access");}
   final String failure=info;
   h.post(()->{
    searching=false;
    if(isFinishing()||isDestroyed()||!hasWindowFocus())return;
    refreshState();testLabel.setText("");
    AlertDialog.Builder dlg=new AlertDialog.Builder(this).setNegativeButton(Lang.t("Закрыть","Close"),null)
      .setNeutralButton("Bluetooth",(d,i)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
    if(names.size()==1)testLabel.setText(failure);
    names.add(Lang.t("CMF · напрямую с часов (эксперимент)","CMF · direct (experimental)"));keys.add(Voice.WATCH);
    names.add(Lang.t("Микрофон телефона","Phone microphone"));keys.add(Route.PHONE);
    dlg.setTitle(Lang.t("Источник диктовки","Dictation input")).setItems(names.toArray(new String[0]),(d,i)->{
     if(Route.PHONE.equals(keys.get(i))){
      new AlertDialog.Builder(this).setTitle(Lang.t("Микрофон телефона?","Phone microphone?"))
       .setMessage(Lang.t("При нажатии «Голос» на часах или запуске теста говори рядом с телефоном. Выбор сохранится до смены микрофона. Звук обрабатывается на телефоне до нажатия «Стоп». Перед отправкой с часов проверь текст.","Speak near your phone when testing or tapping Voice on the watch. The phone processes audio until Stop. Check the text before sending."))
       .setNegativeButton(Lang.t("Отмена","Cancel"),null).setPositiveButton(Lang.t("Выбрать","Choose"),(a,z)->chooseSource(keys.get(i),names.get(i))).show();
     }else chooseSource(keys.get(i),names.get(i));
    });
    dlg.show();
   });
  },"CmfGram-devices").start();
 }
 void chooseSource(String key,String label){
  if(Voice.busy.get()){toast(Lang.t("Дождись окончания записи","Wait for recording to finish"));return;}
  prefs.edit().putString("audioChoice",key).apply();
  testLabel.setText(Lang.t("Выбрано — ","Selected — ")+label);refreshState();
 }
 boolean muted(){
  try{return getSystemService(AudioManager.class).isMicrophoneMute();}catch(RuntimeException e){return false;}
 }
 void openMicSettings(){
  try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}
  catch(RuntimeException e){testLabel.setText(Lang.t("Настройки → Приложения → CmfGram → Разрешения → Микрофон","Settings → Apps → CmfGram → Permissions → Microphone"));}
 }
 void renderSwitch(boolean checked){syncVoice=true;try{voice.setChecked(checked);}finally{syncVoice=false;}}
 void setVoice(boolean on){
  boolean enable=on&&micGranted();
  prefs.edit().putBoolean("voice",enable).apply();
  renderSwitch(enable);
  BridgeService.applyVoicePreference();
  testLabel.setText(enable?Lang.t("Можно проверить диктовку","Ready to test"):Lang.t("Диктовка отключена","Dictation off"));
  refreshState();
 }
 void requestMic(){
  if(askingMic)return;
  if(micGranted()){setVoice(true);return;}
  askingMic=true;
  try{requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},7);}
  catch(RuntimeException ex){askingMic=false;testLabel.setText(Lang.t("M1 · открой разрешения приложения и разреши микрофон","M1 · allow microphone access"));}
 }
 void checkMic(){
  if(testing!=null){testing.finish();testLabel.setText(Lang.t("Завершаю распознавание","Finishing recognition"));refreshState();return;}
  switch(MicGate.step(has(),micGranted(),muted(),Voice.busy.get()||BridgeService.installing||searching)){
   case BLUETOOTH: ask();return;
   case MICROPHONE: requestMic();return;
   case MUTED: testLabel.setText(Lang.t("M2 · включи доступ к микрофону в Android","M2 · allow microphone in Android"));return;
   case BUSY: testLabel.setText(Lang.t("Дождись завершения текущей операции","Wait for the current operation"));return;
   case RUN: break;
  }
  setVoice(true);
  if(!micGranted())return;
  if(Voice.WATCH.equals(Voice.selected(this))){testLabel.setText(Lang.t("На часах открой чат → Голос. Дождись «Говори в часы». M1 означает, что загрузчик не поддерживает микрофон.","On your watch open a chat → Voice. Wait for Speak to watch. M1 means the loader lacks mic support."));return;}
  testing=new Voice(getApplicationContext(),selectedAddress());testLabel.setText(Lang.t("Подожди надпись «Говори»","Wait for Speak"));testing.start();refreshState();
 }
 void refreshAudio(){
  if(testing!=null){Voice.Event e;
   while(testing!=null&&(e=testing.poll())!=null){
    if(e.code==5)continue;else if(e.code==1)testLabel.setText(testing.prompt()+Lang.t(". Например, «один два три»",". Try saying one two three"));
    else if(e.code==2&&(e.text.startsWith("H7")||e.text.startsWith("H8")||e.text.startsWith("H10")||e.text.startsWith("H11"))){
     testLabel.setText(e.text+" · Android "+Build.VERSION.RELEASE+Lang.t("\nНе удалось использовать микрофон часов вне звонка. Если удобно говорить рядом с телефоном, нажми «Выбрать микрофон» → «Микрофон телефона».","\nWatch mic unavailable outside calls. To use your phone, tap Choose microphone → Phone microphone."));testing=null;
    }else{testLabel.setText(e.code==3?Lang.t("Распознано — ","Recognized — ")+e.text:Lang.t("Проверка — ","Test — ")+e.text+" · Android "+Build.VERSION.RELEASE);testing=null;}
   }
  }
  chooseMic.setEnabled(!searching&&!Voice.busy.get());
  boolean granted=micGranted(),enabled=granted&&prefs.getBoolean("voice",false);
  renderSwitch(enabled);
  openPermissions.setVisibility(!granted||!has()?View.VISIBLE:View.GONE);
  micTest.setText(MicGate.button(testing!=null,granted,enabled));
  micTest.setEnabled(testing!=null||(!searching&&!Voice.busy.get()&&!BridgeService.installing));
  String line;
  if(!has())line=Lang.t("Нужен доступ к устройствам поблизости","Nearby devices permission required");
  else try{
   List<Route> rs=Voice.outputs(getSystemService(AudioManager.class));String chosen=Voice.selected(this);
   Route out=Route.choose(rs,chosen,selectedAddress());
   line=Voice.WATCH.equals(chosen)?Lang.t("CMF напрямую · нужен загрузчик с поддержкой микрофона WP3","Direct CMF · requires WP3 mic loader"):Route.PHONE.equals(chosen)?Lang.t("Источник — микрофон телефона","Input — phone"):chosen.startsWith("call/")?Lang.t("Источник — часы · профиль звонков","Input — watch call profile"):out!=null?Lang.t("Аудиоканал — ","Audio route — ")+Voice.display(out):rs.isEmpty()?handsFree():(!chosen.isEmpty()?Lang.t("Выбери микрофон заново","Reselect microphone"):Lang.t("Выбери часы вручную","Choose watch manually"));
  }catch(Exception ex){line=Lang.t("Нет данных об аудиоканале","No audio route data");}
  String detail=MicGate.status(granted,muted(),enabled,BridgeService.running,BridgeService.servingVoice());
  voiceState.setText(line+"\n"+detail+(Voice.busy.get()?"\n"+Voice.state:""));
 }
 boolean micGranted(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
 void exportFile(){Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"CmfGram-4.0.0.wp2app");try{startActivityForResult(save,8);}catch(Exception e){toast(Lang.t("Открой системный выбор файлов","Open system file chooser"));}}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=8||result!=RESULT_OK||data==null||data.getData()==null)return;
  try(java.io.OutputStream output=getContentResolver().openOutputStream(data.getData(),"wt")){
   output.write(BridgeService.personalized(this));output.flush();
   toast(Lang.t("Готово. Установи .wp2app через FMC","Ready. Install .wp2app via FMC"));
  }catch(Exception e){toast(Lang.t("Ошибка сохранения. Выбери папку Загрузки","Save failed. Choose Downloads"));}
 }
 boolean has(){return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;}
 void ask(){ArrayList<String> p=new ArrayList<>();if(!has()){p.add(Manifest.permission.BLUETOOTH_CONNECT);p.add(Manifest.permission.BLUETOOTH_SCAN);}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)p.add(Manifest.permission.POST_NOTIFICATIONS);if(!p.isEmpty())requestPermissions(p.toArray(new String[0]),2);}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==41){Updates.notifyOnce(this);refreshUpdates();return;}if(r==7){
  askingMic=false;
  if(micGranted())setVoice(true);
  else{
   setVoice(false);testLabel.setText(Lang.t("M1 · открой разрешения приложения → Микрофон → Разрешить при использовании","M1 · allow microphone while using app"));
  }
  return;
 }if(has())refreshDevices();}
 Button external(String name,int icon,String url){
   Button open=button(name,false,()->openWeb(url));open.setCompoundDrawablePadding(dp(9));
   open.setCompoundDrawables(new Matrix.Icon(icon,icon==14?Matrix.RED:FG,dp(20)),null,new Matrix.Icon(7,MUTED,dp(18)),null);
   open.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);open.setPadding(dp(16),dp(9),dp(16),dp(9));return open;
 }
 void changeSecurity(boolean enabled,boolean rotate){
   if(BridgeService.changingApp()){toast(Lang.t("Дождись окончания установки","Wait for installation"));return;}
   stopService(new Intent(this,BridgeService.class));
   BridgeService.seed(this);SharedPreferences.Editor ed=prefs.edit().putBoolean("requirePin",enabled);
   if(rotate||enabled&&!BridgeService.needsPin(this)){
     String n;do{n=Pairing.pin();}while(n.equals(BridgeService.pin(this)));ed.putString("pin2",n);
   }
   ed.apply();binding=true;requirePin.setChecked(enabled);binding=false;
   revealed=false;updateCode();offsets[0]=0;selectTab(0);refreshState();
   toast(Lang.t("Запусти мост и заново открой CmfGram на часах","Start bridge and reopen CmfGram on watch"));
 }
 void updateCode(){
   h.removeCallbacks(hideDigits);
   boolean ask=BridgeService.needsPin(this);revealed&=ask;
   if(revealed){getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);h.postDelayed(hideDigits,30000);}
   code.setText(ask?(revealed?BridgeService.pin(this):"••••"):Lang.t("Без PIN","No PIN"));
   code.setTextSize(ask?24:19);code.setLetterSpacing(ask?.10f:0);
   pinHint.setText(ask?Lang.t("PIN для часов","Watch PIN"):Lang.t("Подключение","Connection"));
   setupText.setText(BridgeService.linked()?(ask?Lang.t("PIN подтверждён. Чаты доступны на часах.","PIN verified. Chats available."):Lang.t("Часы подключены автоматически.","Watch connected automatically.")):ask?Lang.t("При открытии CmfGram на часах введи 4 цифры. PIN обязателен.","Enter four digits when opening CmfGram on watch. PIN required."):Lang.t("Открой CmfGram 4.0.0 на привязанных часах. Чаты подключатся автоматически.","Open CmfGram 4.0.0 on paired watch to connect automatically."));
   show.setText(!ask?Lang.t("Настроить","Configure"):revealed?Lang.t("Скрыть PIN","Hide PIN"):Lang.t("Показать PIN","Show PIN"));
   regenerate.setVisibility(ask?View.VISIBLE:View.GONE);
   if(!revealed)getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
 }
 String name(BluetoothDevice d){String n=d.getName();return n==null?"BLE":n;}
 void remember(BluetoothDevice d,String advertised){String n=advertised==null?name(d):advertised;if(n.toLowerCase(Locale.ROOT).contains("cmf")&&n.toLowerCase(Locale.ROOT).contains("watch")&&d.getType()!=BluetoothDevice.DEVICE_TYPE_CLASSIC)devices.put(d.getAddress(),d);}
 void refreshDevices(){if(!has())return;String old=spinner.getSelectedItemPosition()>=0&&spinner.getSelectedItemPosition()<addresses.size()?addresses.get(spinner.getSelectedItemPosition()):null;try{BluetoothManager bm=getSystemService(BluetoothManager.class);for(BluetoothDevice d:bm.getConnectedDevices(BluetoothProfile.GATT))remember(d,null);if(bm.getAdapter()!=null)for(BluetoothDevice d:bm.getAdapter().getBondedDevices())remember(d,null);}catch(Exception ignored){}adapter.clear();addresses.clear();for(BluetoothDevice d:devices.values()){String a=d.getAddress();addresses.add(a);adapter.add(name(d)+" · "+a.substring(Math.max(0,a.length()-5)));}adapter.notifyDataSetChanged();String pref=old!=null?old:getSharedPreferences("bridge",MODE_PRIVATE).getString("address",null);int i=addresses.indexOf(pref);if(i>=0)spinner.setSelection(i);}
 void scan(){if(!has()){ask();return;}refreshDevices();try{BluetoothManager bm=getSystemService(BluetoothManager.class);scanner=bm.getAdapter().getBluetoothLeScanner();if(scanner==null){toast(Lang.t("Включи Bluetooth","Turn on Bluetooth"));return;}stopScan();scanner=bm.getAdapter().getBluetoothLeScanner();scanCallback=new ScanCallback(){@Override public void onScanResult(int t,ScanResult r){String name=r.getScanRecord()==null?null:r.getScanRecord().getDeviceName();remember(r.getDevice(),name);refreshDevices();}@Override public void onScanFailed(int code){scanCallback=null;toast(Lang.t("Ошибка поиска BLE: ","BLE scan error ")+code);}};scanner.startScan(scanCallback);toast(Lang.t("Поиск часов — 8 секунд","Scanning for 8 seconds"));h.postDelayed(()->{stopScan();refreshDevices();if(addresses.isEmpty())toast(Lang.t("Часы не найдены. Проверь Nothing X.","Watch not found. Check Nothing X."));},8000);}catch(Exception e){scanCallback=null;toast(Lang.t("Не удалось начать поиск BLE","Could not scan BLE"));}}
 void stopScan(){if(scanner!=null&&scanCallback!=null){try{scanner.stopScan(scanCallback);}catch(Exception ignored){}scanCallback=null;}}
 void toggle(){if(BridgeService.running){stopService(new Intent(this,BridgeService.class));return;}if(!has()){ask();return;}if(addresses.isEmpty()){scan();return;}int i=spinner.getSelectedItemPosition();if(i<0||i>=addresses.size()){toast(Lang.t("Выбери часы","Select watch"));return;}String a=addresses.get(i);getSharedPreferences("bridge",MODE_PRIVATE).edit().putString("address",a).apply();try{startForegroundService(new Intent(this,BridgeService.class).putExtra("address",a));}catch(Exception e){toast(Lang.t("Android не разрешил запуск моста","Android denied bridge start"));}}
 private void toggleOption(LinearLayout parent,String name,String key,boolean defaultValue){
  Switch s=new Switch(this);s.setText(name);s.setChecked(prefs.getBoolean(key,defaultValue));add(parent,s,8);
  s.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(key,on).apply());
 }
 private LinearLayout pane25(){LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(20),dp(10),dp(20),dp(14));box.setBackgroundColor(PANEL);return box;}
 private void number26(LinearLayout parent,String key,String title,int initial,int max,String unit){
  Button show=button(title+"   "+prefs.getInt(key,initial)+unit,false,()->{});add(parent,show,8);
  show.setOnClickListener(v->{
   LinearLayout box=pane25();add(box,label(title+"  ·  1–"+max+unit,18,FG),8);
   EditText field=new EditText(this);field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
   field.setSingleLine();field.setText(""+prefs.getInt(key,initial));field.setSelectAllOnFocus(true);add(box,field,10);
   LinearLayout row=new LinearLayout(this);add(box,row,8);
   for(int n:max==10?new int[]{1,3,5,10}:new int[]{10,20,30,50}){
    Button b=button(""+n,false,()->field.setText(""+n));chip26(row,b);}
   AlertDialog d=editor26(box);
   d.getButton(-1).setOnClickListener(a->{int n=0;try{n=Integer.parseInt(field.getText().toString());}catch(NumberFormatException ignored){}
    if(n<1||n>max){field.setError("1–"+max);return;}
    prefs.edit().putInt(key,n).apply();show.setText(title+"   "+n+unit);d.dismiss();});
  });
 }
 private AlertDialog editor26(LinearLayout box){
  ScrollView scroll=new ScrollView(this);scroll.addView(box);
  return new AlertDialog.Builder(this).setView(scroll).setPositiveButton(Lang.t("Применить","Apply"),null).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
 }
 private void chip26(LinearLayout row,Button b){
  b.setPadding(0,0,0,0);b.setMinWidth(0);b.setMinimumWidth(0);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(50),1);lp.setMargins(dp(2),0,dp(2),0);row.addView(b,lp);
 }
 private void stopEditor(Button show){
  LinearLayout box=pane25();add(box,label(Lang.t("Фраза остановки","Stop phrase"),21,FG),10);
  add(box,label(Lang.t("От 1 до 6 русских слов. Также доступны watch и stop. Выбери редкое сочетание и произнеси его в конце диктовки.","Use 1–6 Russian words or watch and stop. Say the phrase at the end of dictation."),15,MUTED),8);
  EditText field=new EditText(this);field.setSingleLine();field.setText(show.getText());add(box,field,10);
  for(String option:new String[]{"watch стоп","закончи запись","конец диктовки"})add(box,button(option,false,()->field.setText(option)),6);
  AlertDialog d=editor26(box);
  d.getButton(-1).setOnClickListener(v->{String t=StopPhrase.clean(field.getText().toString());
   if(!StopPhrase.valid(t)){field.setError(Lang.t("До 42 букв. Например, конец диктовки","Up to 42 characters, e.g. watch stop"));return;}
   prefs.edit().putString("stopPhrase",t).apply();show.setText(t);d.dismiss();});
 }
 private void reactions(){
  LinearLayout box=pane25();add(box,label(Lang.t("Четыре реакции","Four reactions"),22,FG),10);
  add(box,label(Lang.t("Выбери позицию как на часах, затем коснись эмодзи. Повторный выбор поменяет кнопки местами.","Select a watch slot, then an emoji. Duplicates swap places."),14,MUTED),6);
  int[] selected={0},ids=new int[4];Button[] slots=new Button[4],icons=new Button[Extras.EMOJI.length];
  Runnable draw=()->{
   for(int i=0;i<4;i++){slots[i].setText((i+1)+"   "+Extras.EMOJI[ids[i]]);slots[i].setTextColor(i==selected[0]?BG:FG);slots[i].setBackground(rounded(i==selected[0]?PAPER:0xff303032,16));}
   for(int i=0;i<icons.length;i++)if(icons[i]!=null)icons[i].setBackground(rounded(i==ids[selected[0]]?Matrix.RED:0xff252526,15));
  };
  LinearLayout row=null;
  for(int i=0;i<4;i++){int k=i;ids[k]=prefs.getInt("rx"+k,k);
   if(i%2==0){row=new LinearLayout(this);add(box,row,8);}
   slots[i]=button("",false,()->{selected[0]=k;draw.run();});slots[i].setTextSize(19);chip26(row,slots[i]);}
  add(box,heading(Lang.t("Палитра  /  17","Palette  /  17")),16);
  for(int i=0,n=0;i<icons.length;i++){if(i==6)continue;int k=i;
   if(n++%5==0){row=new LinearLayout(this);add(box,row,5);}
   icons[i]=button(Extras.EMOJI[i],false,()->{int slot=selected[0];for(int z=0;z<4;z++)if(ids[z]==k){ids[z]=ids[slot];break;}ids[slot]=k;draw.run();});
   icons[i].setTextSize(21);chip26(row,icons[i]);}
  add(box,button(Lang.t("Сбросить выбор","Reset"),false,()->{for(int i=0;i<4;i++)ids[i]=i;draw.run();}),10);
  draw.run();AlertDialog d=editor26(box);
  d.getButton(-1).setOnClickListener(v->{SharedPreferences.Editor e=prefs.edit();for(int i=0;i<4;i++)e.putInt("rx"+i,ids[i]);e.putInt("revision26",prefs.getInt("revision26",0)+1).apply();d.dismiss();});
 }
 private void design(){
  LinearLayout box=pane25();ScrollView scroll=new ScrollView(this);scroll.addView(box);
  EditText hex=new EditText(this);hex.setSingleLine();hex.setTextColor(FG);hex.setText(prefs.getString("tint25","#FF4038"));
  add(box,label(Lang.t("Акцент часов · #RRGGBB","Watch accent · #RRGGBB"),15,FG),6);add(box,hex,6);
  LinearLayout row=new LinearLayout(this);add(box,row,8);
  for(String color:new String[]{"#FF4038","#BCFF32","#479CFF","#B17DFF","#FFAB26","#F0F0F0"}){
    View v=new View(this);v.setBackground(rounded(Color.parseColor(color),20));v.setOnClickListener(a->hex.setText(color));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(34),1);lp.setMargins(4,0,4,0);row.addView(v,lp);}
  int[] chosen={prefs.getInt("font25",0),prefs.getInt("bubble25",0)};
  String[][] names=Lang.t("ru","en").equals("ru")?new String[][]{{"Стандарт","Мелкий","Крупный"},{"Стандарт","Уже","Шире"}}:new String[][]{{"Default","Small","Large"},{"Default","Narrow","Wide"}};
  for(int i=0;i<2;i++){int j=i;add(box,label(i==0?Lang.t("Текст ленты","Feed text"):Lang.t("Пузырьки","Bubbles"),16,FG),14);
   RadioGroup group=new RadioGroup(this);
   for(int k=0;k<3;k++){RadioButton b=new RadioButton(this);b.setTextColor(FG);b.setText(names[i][k]);b.setId(View.generateViewId());group.addView(b);b.setChecked(chosen[i]==k);}
   group.setOnCheckedChangeListener((g,id)->chosen[j]=g.indexOfChild(g.findViewById(id)));add(box,group,4);}
  AlertDialog d=new AlertDialog.Builder(this).setView(scroll).setPositiveButton(Lang.t("Применить","Apply"),null).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
  d.getButton(-1).setOnClickListener(v->{String c=hex.getText().toString().trim();if(!c.startsWith("#"))c="#"+c;if(!c.matches("#[a-fA-F0-9]{6}")){hex.setError("#RRGGBB");return;}
    prefs.edit().putInt("revision26",prefs.getInt("revision26",0)+1).putString("tint25",c).putInt("font25",chosen[0]).putInt("bubble25",chosen[1]).apply();d.dismiss();});
 }
 private void diagnostics(){
  boolean w=BridgeService.linked()&&BridgeService.v25,p=ChatProvider.online()&&"26".equals(ChatProvider.pluginBuild);
  String body="Android 4.0.0 · 26\nCMF  "+(w?"✓ 26":BridgeService.linked()?Lang.t("Обнови часы","Reinstall watch app"):Lang.t("Нет связи","Offline"))+
   "\nexteraGram  "+(p?"✓ 26":ChatProvider.online()?Lang.t("Обнови плагин","Update plugin"):Lang.t("Нет связи","Offline"))+
   "\n\n"+(w&&p?Lang.t("Все компоненты совместимы","All components compatible"):Lang.t("Запусти мост, часы и плагин сборки 26.","Open the bridge, watch and plugin build 26."))+
   "\n\n"+prefs.getString("log25",Lang.t("Ошибок пока нет","No errors yet"));
  new AlertDialog.Builder(this).setTitle(Lang.t("Проверка и журнал","Compatibility and log")).setMessage(body).setPositiveButton("OK",null).setNeutralButton(Lang.t("Очистить","Clear"),(d,i)->prefs.edit().remove("log25").apply()).show();
 }
 private void listenPicker(){
  ArrayList<String> names=new ArrayList<>(),keys=new ArrayList<>();
  names.add(Lang.t("Проводные или LE Audio · авто","Wired or LE Audio · auto"));keys.add("");
  for(android.media.AudioDeviceInfo d:getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
   if(Headphones.privateOutput(d)){
    names.add(d.getProductName().toString());keys.add(Headphones.id(d));
   }
  }
  new AlertDialog.Builder(this).setTitle(Lang.t("Выбери только наушники","Choose headphones only"))
   .setSingleChoiceItems(names.toArray(new String[0]),keys.indexOf(prefs.getString("listenDevice","")),(dialog,i)->{
    prefs.edit().putString("listenDevice",keys.get(i)).apply();toast(names.get(i));dialog.dismiss();
   }).setNegativeButton(Lang.t("Отмена","Cancel"),null).show();
 }
 private void usage(){
  SharedPreferences stats=Usage.stats(this);
  String text=Lang.t("Подключение, мин · ","Connected, min · ")+stats.getInt("seconds",0)/60+
   Lang.t("\nПередано сообщений · ","\nSubmitted messages · ")+stats.getInt("sent",0)+
   Lang.t("\nДиктовок · ","\nDictations · ")+stats.getInt("dictations",0)+
   Lang.t("\n\nСнижение заряда за время связи","\n\nBattery drops while connected")+
   Lang.t("\nТелефон · ","\nPhone · ")+stats.getInt("phone",0)+Lang.t(" п. п."," pp")+
   Lang.t("\nЧасы · ","\nWatch · ")+stats.getInt("watch",0)+Lang.t(" п. п."," pp")+
   Lang.t("\n\nСуммарное снижение заряда устройств с первого замера или сброса. Учитывается работа всех приложений. Замеры приблизительные.","\n\nEstimated device-wide drops since first sample or reset. Includes all apps.");
  new AlertDialog.Builder(this).setTitle(Lang.t("Статистика","Usage")).setMessage(text)
   .setPositiveButton("OK",null).setNeutralButton(Lang.t("Сбросить","Reset"),(dialog,i)->stats.edit().clear().apply()).show();
 }
 private void bug(){openWeb("https://t.me/tmmorn");}
 private TextView sync26;
 void refreshState(){
  if(sync26!=null)sync26.setText(!BridgeService.linked()?Lang.t("Применим при подключении часов","Will sync when connected"):
   BridgeService.applied==prefs.getInt("revision26",0)?Lang.t("✓ Часы подтвердили оформление","✓ Watch confirmed appearance"):
   !BridgeService.v25?Lang.t("Жду часы. Проверь сборку 26 на часах.","Waiting for watch. Check watch build 26."):Lang.t("Ожидаю подтверждения часов","Waiting for watch confirmation"));
 GramWidget.refresh(this);
 boolean run=BridgeService.running;
 int count=plugin.isChecked()?ChatProvider.peers().size():TelegramNotifications.chats().size();
 boolean dictating=micGranted()&&prefs.getBoolean("voice",false);
 for(Matrix m:widgets)if(m!=null)m.refresh(count,dictating);
 spinner.setVisibility(addresses.isEmpty()||run?View.GONE:View.VISIBLE);
 empty.setVisibility(addresses.isEmpty()&&!run?View.VISIBLE:View.GONE);
 findWatch.setEnabled(!run&&scanCallback==null);
 findWatch.setText(scanCallback!=null?Lang.t("Ищу…","Scanning…"):Lang.t("Поиск","Scan"));
 boolean linked=BridgeService.linked();
 if(prevLink==null||prevLink.booleanValue()!=linked){prevLink=linked;revealed=false;updateCode();}
 String signal=linked?Lang.t("НА СВЯЗИ","LINKED"):BridgeService.ready?Lang.t("BLE ГОТОВ","BLE READY"):run?Lang.t("ПОИСК","SEARCH"):Lang.t("ОФЛАЙН","OFFLINE");
 track.set(linked?3:BridgeService.ready?2:run?1:0);
 String version=BridgeService.installedOnWatch();
 boolean checkingVersion=BridgeService.checkingVersion();
 boolean known=!version.isEmpty();
 versionStatus.setText(known?Lang.t("На часах  ","Watch  ")+version+Lang.t("   ·   В APK  ","   ·   APK  ")+appVersion:Lang.t("В APK для часов   ·   ","Watch app in APK   ·   ")+appVersion);
 boolean upgrade=known&&!version.equals(appVersion)&&bundle!=null&&bundle.newerThan(version);
 install.setText(!known?Lang.t("Установить на часы","Install on watch"):upgrade?Lang.t("Обновить на часах","Update watch"):version.equals(appVersion)?Lang.t("Переустановить на часы","Reinstall on watch"):Lang.t("Установить ","Install ")+appVersion+Lang.t(" на часы"," on watch"));
 inspectWatch.setVisibility(BridgeService.ready&&!BridgeService.installing&&(!linked||!known)?View.VISIBLE:View.GONE);
 inspectWatch.setEnabled(!BridgeService.changingApp());
 inspectWatch.setText(checkingVersion?Lang.t("Проверяю часы…","Checking watch…"):Lang.t("Проверить версию на часах","Check watch version"));
 String note=BridgeService.versionNote;
 if(!known&&!checkingVersion&&note.isEmpty()&&BridgeService.ready&&!BridgeService.needsPin(this))
   note=Lang.t("Для входа без PIN на часах нужна версия 4.0.0.","PIN-free access requires watch app 4.0.0.");
 if(known&&upgrade&&note.isEmpty())note=Lang.t("Обновление уже в телефоне. Интернет не нужен.","Update already on phone. No internet required.");
 versionHelp.setText(note);versionHelp.setVisibility(BridgeService.ready&&!note.isEmpty()?View.VISIBLE:View.GONE);
 requirePin.setEnabled(!BridgeService.changingApp());regenerate.setEnabled(!BridgeService.changingApp());
 ble.setText(signal);
 findWatch.setAlpha(findWatch.isEnabled()?1f:.54f);
 installState.setVisibility(BridgeService.installStatus.isEmpty()?View.GONE:View.VISIBLE);testLabel.setVisibility(testLabel.length()==0?View.GONE:View.VISIBLE);
 if(prevRunning==null || prevRunning.booleanValue()!=run){
    prevRunning=run;
    start.setText(run?Lang.t("Остановить","Stop"):Lang.t("Запустить","Start"));start.setContentDescription(run?Lang.t("Остановить мост","Stop bridge"):Lang.t("Запустить мост","Start bridge"));
    start.setBackground(surface(run?0xff29292a:PAPER,24));start.setTextColor(run?FG:BG);
    if(getResources().getConfiguration().screenWidthDp>=350&&getResources().getConfiguration().fontScale<=1.2f)start.setCompoundDrawables(new Matrix.Icon(4,run?Matrix.RED:BG,dp(19)),null,null,null);
 }
 List<ChatProvider.Peer> visible=new ArrayList<>(plugin.isChecked()?ChatProvider.peers():Collections.emptyList());
 visible.sort((a,b)->Boolean.compare(favorite(b.id),favorite(a.id)));
 StringBuilder list=new StringBuilder();for(ChatProvider.Peer peer:visible)list.append(peer.id).append('/').append(peer.title).append('/').append(peer.unread).append('/').append(peer.face.hashCode()).append(favorite(peer.id)).append(';');
 peersView.setVisibility(visible.isEmpty()?View.GONE:View.VISIBLE);
 if(!roster.contentEquals(list)){
   roster=list.toString();peersView.removeAllViews();
   for(ChatProvider.Peer peer:visible){
    android.widget.LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
    row.setBackground(rounded(0xff303033,19));add(peersView,row,5);
    TextView nameView=label(peer.title.replace('\n',' '),16,FG);nameView.setSingleLine(true);
    nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    nameView.setPadding(dp(10),0,dp(6),0);nameView.setCompoundDrawablePadding(dp(10));
    nameView.setTypeface(Typeface.create("sans-serif-medium",0));
    nameView.setGravity(Gravity.CENTER_VERTICAL);nameView.setOnClickListener(v->peerEditor(peer));
    row.addView(nameView,new LinearLayout.LayoutParams(0,dp(56),1));
    if(peer.unread>0){
      TextView badge=label(peer.unread>99?"99+":""+peer.unread,13,FG);
      badge.setBackground(rounded(0xffbe3028,16));badge.setGravity(Gravity.CENTER);badge.setPadding(dp(8),0,dp(8),0);
      row.addView(badge,new LinearLayout.LayoutParams(-2,dp(26)));
    }
    boolean fav=favorite(peer.id);
    Button star=button(fav?"★":"☆",false,()->star(peer));star.setTextSize(25);star.setPadding(0,0,0,0);
    star.setContentDescription((fav?Lang.t("Открепить ","Unpin "):Lang.t("Закрепить ","Pin "))+peer.title);
    star.setTextColor(fav?Matrix.RED:MUTED);star.setBackground(surface(0,15));
    row.addView(star,new LinearLayout.LayoutParams(dp(51),dp(56)));
    android.graphics.Bitmap thumb=android.graphics.Bitmap.createBitmap(dp(31),dp(31),android.graphics.Bitmap.Config.ARGB_8888);
    android.graphics.Canvas c=new android.graphics.Canvas(thumb);
    android.graphics.Paint ink=new android.graphics.Paint(3);
    float mid=thumb.getWidth()/2f;ink.setColor(0xff333336);c.drawCircle(mid,mid,mid,ink);
    boolean ok=false;
    if(peer.face.length()==1536)try{
      int[] pixels=new int[256];for(int k=0;k<256;k++)pixels[k]=0xff000000|Integer.parseInt(peer.face.substring(6*k,6*k+6),16);
      android.graphics.Bitmap avatar=android.graphics.Bitmap.createBitmap(pixels,16,16,android.graphics.Bitmap.Config.ARGB_8888);
      ink.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN));
      c.drawBitmap(avatar,null,new android.graphics.Rect(0,0,thumb.getWidth(),thumb.getHeight()),ink);ok=true;
    }catch(RuntimeException ignored){}
    if(!ok){ink.setXfermode(null);ink.setColor(Color.WHITE);ink.setTextAlign(android.graphics.Paint.Align.CENTER);ink.setTextSize(mid);String name=peer.title.isEmpty()?"?":peer.title;c.drawText(name.substring(0,name.offsetByCodePoints(0,1)),mid,mid*1.35f,ink);}
    android.graphics.drawable.BitmapDrawable icon=new android.graphics.drawable.BitmapDrawable(getResources(),thumb);icon.setBounds(0,0,dp(31),dp(31));
    nameView.setCompoundDrawables(icon,null,null,null);
   }
 }
 String msg=BridgeService.status;
 if(BridgeService.ready&&!linked&&!BridgeService.installing&&(msg.startsWith(Lang.t("Связь активна","Connected"))||msg.startsWith(Lang.t("Bluetooth готов","Bluetooth ready"))||msg.startsWith("3/3")||msg.startsWith(Lang.t("Часы авторизованы","Watch authorized"))))
   msg=BridgeService.needsPin(this)?Lang.t("Открой CmfGram на часах и введи PIN","Open CmfGram on watch and enter PIN"):Lang.t("Открой CmfGram на часах","Open CmfGram on watch");
 if(!run&&(msg.startsWith(Lang.t("Связь активна","Connected"))||msg.startsWith(Lang.t("Часы авторизованы","Watch authorized"))||msg.startsWith(Lang.t("Bluetooth готов","Bluetooth ready"))||msg.startsWith(Lang.t("Введи PIN на часах","Enter PIN on watch"))))msg=Lang.t("Мост выключен","Bridge off");
 if(!run&&msg.equals(Lang.t("Мост выключен","Bridge off")))msg="";
 if(BridgeService.ready&&!linked&&!BridgeService.installing&&upgrade)msg=Lang.t("Можно обновить CmfGram на часах.","Watch update available.");
 if(checkingVersion)msg=Lang.t("Проверяю версию через Bluetooth…","Checking via Bluetooth…");
 if(BridgeService.ready&&!linked&&BridgeService.APP_MISSING.equals(BridgeService.versionNote))msg=Lang.t("Установи CmfGram на часы.","Install CmfGram on your watch.");
 if(BridgeService.ready&&!linked&&BridgeService.installStatus.startsWith("CmfGram ")&&msg.equals(BridgeService.installStatus))
   msg=BridgeService.needsPin(this)?Lang.t("Открой CmfGram на часах и введи PIN","Open CmfGram on watch and enter PIN"):Lang.t("Открой CmfGram на часах","Open CmfGram on watch");
 state.setVisibility(msg.isEmpty()?View.GONE:View.VISIBLE);
 state.setText(msg);install.setEnabled(BridgeService.ready&&!BridgeService.changingApp());install.setAlpha(install.isEnabled()?1f:0.5f);installState.setText(BridgeService.installStatus);start.setEnabled(!BridgeService.changingApp());spinner.setEnabled(!BridgeService.running);plugin.setEnabled(!BridgeService.running);voice.setEnabled(!askingMic&&!BridgeService.installing&&testing==null&&!Voice.busy.get());
 boolean on=plugin.isChecked()?ChatProvider.online():TelegramNotifications.instance!=null;
 String pluginStatus=ChatProvider.pluginLabel();
 notif.setText(plugin.isChecked()?(ChatProvider.locked?Lang.t("Разблокируй exteraGram","Unlock exteraGram"):on?pluginStatus:Lang.t("Запусти мост и выбери чаты","Start bridge and select chats")):on?Lang.t("Доступ предоставлен","Access granted"):Lang.t("Доступ не активен","Access off"));
 notif.setTextColor(on?FG:0xffff9a92);
 if(selectedTab==1||testing!=null)refreshAudio();}
 void toast(String t){Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}
 @Override protected void onResume(){super.onResume();Updates.notifyOnce(this);refreshUpdates();refreshDevices();refreshState();h.removeCallbacks(tick);h.post(tick);}
 @Override protected void onPause(){super.onPause();if(testing!=null){testing.cancel();testing=null;}testLabel.setText("");h.removeCallbacks(tick);stopScan();revealed=false;updateCode();}
}
