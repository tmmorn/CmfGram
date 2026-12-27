package ru.wristgram.bridge;
import android.Manifest;import android.media.AudioManager;import android.annotation.SuppressLint;import android.app.*;import android.bluetooth.*;import android.bluetooth.le.*;import android.content.*;import android.content.pm.PackageManager;import android.graphics.Color;import android.graphics.Typeface;import android.graphics.drawable.GradientDrawable;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.*;import java.util.*;
@SuppressLint("MissingPermission") public class MainActivity extends Activity {
 private static final int BG=0xff101011,PANEL=0xff101011,FG=0xfff7f7f7,MUTED=0xffbcbcbf,PAPER=0xffeeeeee;
 private boolean askingMic,syncVoice;private Button micTest,chooseMic,openPermissions;private TextView testLabel;private Voice testing;
 private String roster="";private TextView peersView,ble;private final ArrayList<TextView> badges=new ArrayList<>();
 private int[] offsets=new int[3];
 private android.graphics.drawable.Drawable surface(int color,int r){
   GradientDrawable base=rounded(color,r);
   return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(color==PAPER?0x44000000:0x33ffffff),base,null);
 }
 private LinearLayout details(LinearLayout parent,String name){
   LinearLayout body=column();
   Button toggle=button(name+"  ＋",false,()->{});
   toggle.setOnClickListener(v->{boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);toggle.setText(name+(open?"  −":"  ＋"));});
   add(parent,toggle,12);add(parent,body,0);body.setVisibility(View.GONE);return body;
 }
 private LinearLayout[] pages;private Button[] tabs;private ScrollView viewport;private int selectedTab;private Matrix[] widgets=new Matrix[4];private Button findWatch;private TextView empty;private LinearLayout nav;private Boolean prevRunning;private Button install;private TextView installState;private Switch plugin,voice;private TextView voiceState;private SharedPreferences prefs; private final Handler h=new Handler(Looper.getMainLooper());private final LinkedHashMap<String,BluetoothDevice> devices=new LinkedHashMap<>();private final ArrayList<String> addresses=new ArrayList<>();private ArrayAdapter<String> adapter;private Spinner spinner;private TextView state,notif,code;private Button start,show;private boolean revealed=false;private BluetoothLeScanner scanner;private ScanCallback scanCallback;
 private final Runnable tick=new Runnable(){public void run(){refreshState();h.postDelayed(this,800);}};
 int dp(float x){return (int)(getResources().getDisplayMetrics().density*x+.5f);}
 TextView label(String t,int size,int color){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(2),1f);return v;}
 TextView heading(String t){TextView v=label(t.toUpperCase(new Locale("ru")),14,FG);v.setTypeface(Typeface.MONOSPACE);v.setLetterSpacing(.055f);v.setAccessibilityHeading(true);return v;}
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
 LinearLayout dashboard(){
    LinearLayout board=column();
    for(int i=0;i<4;i++){Matrix m=new Matrix(this,i);widgets[i]=m;
     if(i!=1)m.setBackground(rounded(i==2?PAPER:PANEL,20));
     if(i>=2){int tab=i==2?2:1;m.setOnClickListener(v->selectTab(tab));m.setForeground(surface(0x00000000,20));}
    }
    int w=Math.min(192,(getResources().getConfiguration().screenWidthDp-42)/2);
    pair(board,widgets[0],widgets[1],dp(Math.max(125,w*.89f)));
    pair(board,widgets[2],widgets[3],dp(Math.max(82,w*.58f)));
    return board;
 }
 void pageTitle(LinearLayout root,String title){
   LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
   TextView name=label(title,32,FG);name.setTypeface(Typeface.create("sans-serif-light",0));top.addView(name,new LinearLayout.LayoutParams(0,-2,1));
   LinearLayout rhs=column();DotTitle wordmark=new DotTitle();rhs.addView(wordmark,new LinearLayout.LayoutParams(dp(112),dp(22)));
   TextView signal=label("",11,FG);signal.setTypeface(Typeface.MONOSPACE);signal.setGravity(Gravity.RIGHT);badges.add(signal);add(rhs,signal,0);top.addView(rhs);
   add(root,top,10);
 }
 void tintSwitch(Switch sw){
    int[][] states={{android.R.attr.state_checked},{}};
    sw.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{0xffff453b,0xffa3a3a5}));
    sw.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{0xffaaaaaa,0xff727274}));
 }
 GradientDrawable rounded(int c,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;}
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
   LinearLayout p=column();p.setPadding(dp(18),dp(17),dp(18),dp(18));p.setBackground(rounded(PANEL,20));add(root,p,10);add(p,heading(title),0);divider(p);return p;
 }
 Button button(String t,boolean primary,Runnable cb){Button b=new Button(this);b.setText(t);b.setTextColor(primary?0xff101011:FG);b.setTextSize(15);b.setAllCaps(false);b.setBackground(surface(primary?PAPER:0xff29292a,24));b.setMinHeight(dp(48));b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setLetterSpacing(0);b.setStateListAnimator(null);b.setPadding(dp(12),0,dp(12),0);b.setOnClickListener(v->cb.run());return b;}
 @Override public void onCreate(Bundle b){super.onCreate(b);prefs=getSharedPreferences("bridge",MODE_PRIVATE);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);LinearLayout shell=column();shell.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff343437,0xff5b5b5e,0xff444447}));
 shell.setOnApplyWindowInsetsListener((v,insets)->{
    android.graphics.Insets pad=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
    v.setPadding(pad.left+dp(16),pad.top+dp(5),pad.right+dp(16),pad.bottom+dp(9));return insets;});
 nav=new LinearLayout(this);nav.setGravity(Gravity.CENTER);nav.setPadding(0,dp(3),0,dp(3));tabs=new Button[3];String[] captions={"Часы","Голос","Чаты"};
 for(int i=0;i<3;i++){final int index=i;
   Button t=button("",false,()->selectTab(index));t.setContentDescription(captions[i]);t.setMinWidth(0);t.setMinimumWidth(0);t.setPadding(dp(14),dp(14),dp(14),dp(14));
   LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(54),dp(54));if(i>0)params.leftMargin=dp(22);nav.addView(t,params);tabs[i]=t;}
 viewport=new ScrollView(this);viewport.setFillViewport(true);viewport.setClipToPadding(false);viewport.setVerticalScrollBarEnabled(false);
 LinearLayout root=column();root.setPadding(0,0,0,dp(14));viewport.addView(root);shell.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));add(shell,nav,4);setContentView(shell);
 pages=new LinearLayout[]{column(),column(),column()};for(LinearLayout page:pages)add(root,page,0);
 pageTitle(pages[1],"Голос");pageTitle(pages[2],"Чаты");
 LinearLayout pairing=card(pages[0],"CmfGram  /  0.3.8");
 add(pairing,label("После подключения 3/3 закрой меню приложений на часах.",14,MUTED),8);
 install=button("Установить на часы",true,()->new AlertDialog.Builder(this).setTitle("Установить CmfGram?").setMessage("Будет обновлён только CmfGram или занят свободный слот FMC. Держи часы рядом до окончания установки.").setNegativeButton("Отмена",null).setPositiveButton("Установить",(d,w)->{if(!BridgeService.requestInstall())toast("Дождись связи 3/3");}).show());add(pairing,install,12);
 installState=label("",15,FG);add(pairing,installState,8);
 LinearLayout extra=details(pairing,"PIN и ручная установка");
 add(extra,button("Сохранить .wp2app отдельно",false,()->exportFile()),8);
 add(extra,label("Запасной способ. Файл содержит личный ключ. Не пересылай его и удали после ручной установки.",13,MUTED),7);
 code=label("",31,FG);code.setGravity(Gravity.CENTER);code.setTextColor(PAPER);code.setTypeface(Typeface.MONOSPACE);add(extra,code,8);
 show=button("Показать PIN",false,()->{revealed=!revealed;updateCode();});add(extra,show,8);
 add(extra,button("Сменить PIN",false,()->{if(BridgeService.installing){toast("Дождись окончания установки");return;}new AlertDialog.Builder(this).setTitle("Сменить PIN?").setMessage("Мост остановится. Введи новый PIN на часах. Файл менять не нужно.").setNegativeButton("Отмена",null).setPositiveButton("Сменить",(d,w)->{stopService(new Intent(this,BridgeService.class));prefs.edit().putString("pin2",Pairing.pin()).commit();revealed=true;updateCode();}).show();}),7);
 LinearLayout chats=card(pages[2],"Чаты exteraGram");
 plugin=new Switch(this);plugin.setText("Использовать плагин");plugin.setChecked(prefs.getBoolean("plugin",true));add(chats,plugin,12);
 plugin.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("plugin",on).apply());
 notif=label("",15,FG);add(chats,notif,10);
 peersView=label("",15,FG);peersView.setLineSpacing(dp(7),1);peersView.setPadding(dp(15),dp(12),dp(15),dp(12));peersView.setBackground(rounded(0xff1d1d1e,17));add(chats,peersView,12);
 add(chats,label("С плагином CmfGram.plugin открой диалог → ⋮ → Плагины → CmfGram. Повтори для удаления. До 6 чатов.",14,MUTED),8);
 add(chats,label("Без плагина доступны только уведомления с кнопкой ответа.",14,MUTED),10);
 add(chats,button("Доступ к уведомлениям",false,()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))),10);
 paper(chats);peersView.setBackground(rounded(0xffdcdcdf,14));
 LinearLayout opts=card(pages[2],"Оповещения");
 for(String[] pair:new String[][]{{"buzz","Вибрация часов"},{"live","Показывать новые сообщения"},{"punct","Пунктуация при диктовке"}}){
  Switch sw=new Switch(this);sw.setText(pair[1]);sw.setChecked(prefs.getBoolean(pair[0],true));sw.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(pair[0],on).apply());add(opts,sw,10);
 }
 LinearLayout replies=card(pages[2],"Быстрые ответы");
 add(replies,button("Шаблоны для чата",false,this::perChat),12);
 add(replies,label("Общие ответы · до 36 символов",14,MUTED),12);
 EditText[] quick=new EditText[4];
 for(int i=0;i<4;i++){EditText q=new EditText(this);q.setSingleLine(true);q.setText(prefs.getString("q"+i,Speech.DEFAULT[i]));quick[i]=q;add(replies,q,8);}
 add(replies,button("Сохранить ответы",true,()->{
  SharedPreferences.Editor ed=prefs.edit();
  for(int i=0;i<4;i++){String t=quick[i].getText().toString().trim();if(t.isEmpty()||t.length()>36||t.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>78){toast("Заполни все ответы, до 36 символов");return;}ed.putString("q"+i,t);}
  ed.apply();toast("Сохранено");
 }),8);
 add(replies,button("Править длинную диктовку",false,()->{
  BridgeService.Edit e=BridgeService.edit;
  if(e==null||!ChatProvider.selected(e.peer)){toast("На часах нажми «Править» и открой exteraGram");return;}
  EditText field=new EditText(this);field.setText(e.text);field.setMaxLines(9);
  new AlertDialog.Builder(this).setTitle("Черновик на часах").setView(field).setPositiveButton("На часы",(d,w)->{
    String t=field.getText().toString().trim();
    if(BridgeService.edit==e&&ChatProvider.selected(e.peer)&&!t.isEmpty())e.changed=t;else toast("Открой черновик заново");
  }).setNegativeButton("Отмена",null).show();
 }),9);
 LinearLayout mic=card(pages[1],"Распознавание речи");
 Switch giga=new Switch(this);giga.setText("GigaAM v3 · русский язык");giga.setChecked(prefs.getBoolean("giga",true));add(mic,giga,12);
 giga.setOnCheckedChangeListener((v,on)->{prefs.edit().putBoolean("giga",on).apply();toast((on?"GigaAM v3":"Vosk")+" · со следующей диктовки");});
 add(mic,label("Работает без интернета. Выключи GigaAM, чтобы использовать Vosk.",14,MUTED),6);
 voice=new Switch(this);voice.setText("Диктовка с часов");voice.setChecked(prefs.getBoolean("voice",false)&&micGranted());add(mic,voice,10);
 voice.setOnCheckedChangeListener((v,on)->{
  if(syncVoice)return;
  if(voice.isChecked()&&!micGranted()){voice.setChecked(false);requestMic();return;}
  setVoice(voice.isChecked());
 });
 Switch correction=new Switch(this);correction.setText("Автозамена при диктовке");correction.setChecked(prefs.getBoolean("correction",false));
 correction.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("correction",on).apply());add(mic,correction,6);
 add(mic,button("Словарь замен",false,this::dictionary),8);
 paper(mic);
 LinearLayout audio=card(pages[1],"Микрофон");
 add(audio,label("Проверка включит диктовку. Текст останется здесь и не уйдёт в чат.",14,MUTED),8);
 voiceState=label("",14,FG);add(audio,voiceState,9);
 chooseMic=button("Выбрать микрофон",false,this::pickMic);add(audio,chooseMic,9);
 micTest=button("Проверить диктовку",true,this::checkMic);add(audio,micTest,8);
 openPermissions=button("Открыть разрешения приложения",false,this::openMicSettings);add(audio,openPermissions,8);
 testLabel=label("",15,FG);add(audio,testLabel,6);
 LinearLayout fmc=details(pages[1],"Загрузчик FMC · эксперимент");fmc.setBackground(rounded(PANEL,20));fmc.setPadding(dp(16),dp(8),dp(16),dp(16));
 add(fmc,button("Микрофон CMF · эксперимент",false,()->loaderDialog(false)),10);
 add(fmc,button("Вернуть загрузчик FMC",false,()->loaderDialog(true)),6);
 add(fmc,label("Только для Watch 3 Pro с FMC. Установка загрузчика меняет доступ к микрофону для всех приложений на часах.",13,MUTED),7);
 LinearLayout connection=column();connection.setPadding(dp(18),dp(17),dp(18),dp(17));connection.setBackground(rounded(PANEL,20));
 LinearLayout.LayoutParams block=new LinearLayout.LayoutParams(-1,-2);block.topMargin=dp(10);
 pages[0].addView(connection,0,block);pages[0].addView(dashboard(),0,new LinearLayout.LayoutParams(-1,-2));
 LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
 header.addView(heading("Подключение"),new LinearLayout.LayoutParams(0,-2,1));
 ble=label("BLE",12,MUTED);ble.setTypeface(Typeface.MONOSPACE);header.addView(ble);
 add(connection,header,0);divider(connection);
 state=label("Мост выключен",16,FG);add(connection,state,10);
 spinner=new Spinner(this);spinner.setMinimumHeight(dp(46));spinner.setPadding(dp(10),0,dp(6),0);spinner.setBackground(rounded(0xff262627,13));
 adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new ArrayList<>());adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);add(connection,spinner,8);
 empty=label("Найди часы по Bluetooth, затем запусти мост.",14,MUTED);add(connection,empty,4);
 findWatch=button("Найти часы",false,()->scan());findWatch.setCompoundDrawablePadding(dp(5));findWatch.setCompoundDrawables(new Matrix.Icon(3,FG,dp(19)),null,null,null);
 start=button("Запустить мост",true,()->toggle());start.setCompoundDrawablePadding(dp(5));
 for(Button t:new Button[]{start,findWatch}){t.setTextSize(14);t.setMinWidth(0);t.setPadding(dp(11),dp(8),dp(11),dp(8));}
 start.setContentDescription("Запустить мост");findWatch.setContentDescription("Поиск часов по Bluetooth");
 if(getResources().getConfiguration().screenWidthDp<350||getResources().getConfiguration().fontScale>1.2f){
   findWatch.setCompoundDrawables(null,null,null,null);
 }
 pair(connection,findWatch,start,-2);
 LinearLayout help=details(pages[0],"Если нет связи");help.setPadding(dp(16),dp(8),dp(16),dp(16));help.setBackground(rounded(PANEL,20));
 add(help,label("Закрой вкладку FMC и другие мосты. Открой Nothing X, затем CmfGram на часах. Чтобы сменить режим чатов, останови мост.",14,FG),6);
 selectTab(pageOf(getIntent()));updateCode();refreshDevices();refreshState();}
 int pageOf(Intent i){int p=i.getIntExtra("screen",0);return p>=0&&p<3?p:0;}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);selectTab(pageOf(i));}
 void dictionary(){
   LinearLayout box=column();box.setPadding(dp(20),dp(10),dp(20),dp(6));
   add(box,label("По строке на замену: ошибка = исправление. До 64 правил. Применяется перед пунктуацией.",14,MUTED),2);
   EditText text=new EditText(this);text.setMinLines(5);text.setMaxLines(9);text.setText(prefs.getString("rules",Extras.RULES));add(box,text,8);
   AlertDialog d=new AlertDialog.Builder(this).setTitle("Словарь замен").setView(box).setPositiveButton("Сохранить",null).setNeutralButton("Примеры",null).setNegativeButton("Отмена",null).show();
   d.getButton(-3).setOnClickListener(v->text.setText(Extras.RULES));
   d.getButton(-1).setOnClickListener(v->{String str=text.getText().toString();if(!Extras.valid(str)){text.setError("Проверь формат: ошибка = исправление");return;}prefs.edit().putString("rules",str).apply();d.dismiss();toast("Словарь сохранён");});
 }
 void perChat(){
  List<ChatProvider.Peer> list=ChatProvider.peers();
  if(!plugin.isChecked()||list.isEmpty()){toast("Запусти мост, открой exteraGram и выбери чаты");return;}
  String[] names=new String[list.size()];for(int i=0;i<names.length;i++){ChatProvider.Peer peer=list.get(i);names[i]=peer.title+(prefs.contains("quick."+peer.id+".0")?"  •":"");}
  new AlertDialog.Builder(this).setTitle("Выбери чат").setItems(names,(d,i)->peerEditor(list.get(i))).setNegativeButton("Отмена",null).show();
 }
 void peerEditor(ChatProvider.Peer peer){
  if(!ChatProvider.selected(peer.id))return;
  String key="quick."+peer.id+".";LinearLayout body=column();body.setPadding(dp(20),0,dp(20),dp(8));ScrollView pane=new ScrollView(this);pane.addView(body);
  EditText[] fields=new EditText[4];
  for(int i=0;i<4;i++){EditText q=new EditText(this);q.setSingleLine(true);q.setText(prefs.getString(key+i,prefs.getString("q"+i,Speech.DEFAULT[i])));fields[i]=q;add(body,q,9);}
  AlertDialog d=new AlertDialog.Builder(this).setTitle(peer.title).setView(pane).setNegativeButton("Отмена",null).setNeutralButton("К общим",(dlg,w)->{SharedPreferences.Editor ed=prefs.edit();for(int i=0;i<4;i++)ed.remove(key+i);ed.apply();toast("Общие шаблоны");}).setPositiveButton("Сохранить",null).show();
  d.getButton(-1).setOnClickListener(v->{
   if(!ChatProvider.selected(peer.id)){d.dismiss();toast("Выбери чат заново");return;}
   SharedPreferences.Editor ed=prefs.edit();
   for(int i=0;i<4;i++){String t=fields[i].getText().toString().trim();if(t.isEmpty()||t.length()>36||t.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>78){fields[i].setError("От 1 до 36 символов");return;}ed.putString(key+i,t);}
   ed.apply();d.dismiss();toast("Шаблоны сохранены");
  });
 }
 void selectTab(int index){
  offsets[selectedTab]=viewport.getScrollY();selectedTab=index;
  for(int i=0;i<pages.length;i++){boolean active=i==index;
     pages[i].setVisibility(active?View.VISIBLE:View.GONE);
     Button tab=tabs[i];tab.setSelected(active);tab.setBackground(surface(active?PAPER:PANEL,27));
     tab.setCompoundDrawables(new Matrix.Icon(i,active?BG:FG,dp(26)),null,null,null);
     tab.setTooltipText(tab.getContentDescription());}
  viewport.post(()->viewport.scrollTo(0,offsets[selectedTab]));
 }
 final class DotTitle extends View {
  final android.graphics.Paint paint=new android.graphics.Paint(3);
  final String[][] glyphs={{"01111","10000","10000","10000","10000","10000","01111"},{"10001","11011","10101","10101","10001","10001","10001"},{"11111","10000","10000","11110","10000","10000","10000"},{"01110","10001","10000","10111","10001","10001","01110"},{"11110","10001","10001","11110","10100","10010","10001"},{"01110","10001","10001","11111","10001","10001","10001"},{"10001","11011","10101","10101","10001","10001","10001"}};
  DotTitle(){super(MainActivity.this);setContentDescription("CmfGram");}
  @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float pitch=Math.min(dp(3.65f),getWidth()/42f);paint.setColor(FG);for(int g=0;g<glyphs.length;g++)for(int y=0;y<7;y++)for(int x=0;x<5;x++)if(glyphs[g][y].charAt(x)=='1')c.drawCircle(pitch*(g*6+x+.5f),getHeight()/2f+pitch*(y-3),pitch*.37f,paint);}
 }
 String selectedAddress(){
  int i=spinner.getSelectedItemPosition();
  return i>=0&&i<addresses.size()?addresses.get(i):prefs.getString("address","");
 }
 String handsFree(){
  try{
   BluetoothAdapter bt=getSystemService(BluetoothManager.class).getAdapter();
   if(bt==null||!bt.isEnabled())return "Включи Bluetooth";
   if(bt.getProfileConnectionState(BluetoothProfile.HEADSET)==BluetoothProfile.STATE_CONNECTED)return "Есть гарнитура · проверь диктовку";
   return "Нет подключённой гарнитуры для звонков";
  }catch(Exception e){return "Android не показывает канал Bluetooth";}
 }
 boolean searching;
 void loaderDialog(boolean restore){
  if(!BridgeService.ready||BridgeService.installing||Voice.busy.get()){toast("Дождись связи 3/3 и закончи диктовку");return;}
  new AlertDialog.Builder(this).setTitle(restore?"Вернуть FMC db4f5fc?":"Заменить загрузчик на часах?")
   .setMessage((restore?"Будет установлен загрузчик FMC для WP3 от 22 декабря. Прямой микрофон отключится.":"Экспериментальная сборка PR #108. Возможны зависания, сбои приложений и потеря доступа к меню Apps. Восстановление требует рабочей связи BLE. Доступ к микрофону получат и другие приложения часов.")+"\n\nВернись на циферблат, заверши звонок, заряди часы и телефон. Держи их рядом. Не закрывай мост до подтверждения результата.")
   .setNegativeButton("Отмена",null).setPositiveButton(restore?"Вернуть FMC":"Принять риск и установить",(d,i)->{
    if(!BridgeService.queue(restore?3:2))toast("Проверь связь с часами");
   }).show();
 }
 void pickMic(){
  if(!has()){ask();return;}
  if(searching||Voice.busy.get())return;
  searching=true;testLabel.setText("Ищу устройства для звонков…");refreshState();
  new Thread(()->{
   ArrayList<String> names=new ArrayList<>(),keys=new ArrayList<>();
   names.add("Часы · автоматически");keys.add("");
   try{
    for(Route r:Voice.outputs(getSystemService(AudioManager.class))){names.add(Voice.display(r));keys.add(r.token());}
   }catch(RuntimeException ignored){}
   String info="H1 · нет профиля";
   try(CallProfile prof=new CallProfile(getApplicationContext())){
    if(prof.open()){
     info="H2 · нет подключённых устройств для звонков";
     for(Route r:prof.list()){
      names.add((r.label.isEmpty()?"Bluetooth":r.label)+" · профиль звонков");keys.add("call/"+r.token());
     }
    }
   }catch(Exception e){info="Проверь доступ к устройствам поблизости";}
   final String failure=info;
   h.post(()->{
    searching=false;
    if(isFinishing()||isDestroyed()||!hasWindowFocus())return;
    refreshState();testLabel.setText("");
    AlertDialog.Builder dlg=new AlertDialog.Builder(this).setNegativeButton("Закрыть",null)
      .setNeutralButton("Bluetooth",(d,i)->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
    if(names.size()==1)testLabel.setText(failure);
    names.add("CMF · напрямую с часов (эксперимент)");keys.add(Voice.WATCH);
    names.add("Микрофон телефона");keys.add(Route.PHONE);
    dlg.setTitle("Источник диктовки").setItems(names.toArray(new String[0]),(d,i)->{
     if(Route.PHONE.equals(keys.get(i))){
      new AlertDialog.Builder(this).setTitle("Микрофон телефона?")
       .setMessage("При нажатии «Голос» на часах или запуске теста говори рядом с телефоном. Выбор сохранится до смены микрофона. Звук обрабатывается на телефоне до нажатия «Стоп». Перед отправкой с часов проверь текст.")
       .setNegativeButton("Отмена",null).setPositiveButton("Выбрать",(a,z)->chooseSource(keys.get(i),names.get(i))).show();
     }else chooseSource(keys.get(i),names.get(i));
    });
    dlg.show();
   });
  },"CmfGram-devices").start();
 }
 void chooseSource(String key,String label){
  if(Voice.busy.get()){toast("Дождись окончания записи");return;}
  prefs.edit().putString("audioChoice",key).apply();
  testLabel.setText("Выбрано — "+label);refreshState();
 }
 boolean muted(){
  try{return getSystemService(AudioManager.class).isMicrophoneMute();}catch(RuntimeException e){return false;}
 }
 void openMicSettings(){
  try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}
  catch(RuntimeException e){testLabel.setText("Настройки → Приложения → CmfGram → Разрешения → Микрофон");}
 }
 void renderSwitch(boolean checked){syncVoice=true;try{voice.setChecked(checked);}finally{syncVoice=false;}}
 void setVoice(boolean on){
  boolean enable=on&&micGranted();
  prefs.edit().putBoolean("voice",enable).apply();
  renderSwitch(enable);
  BridgeService.applyVoicePreference();
  testLabel.setText(enable?"Можно проверить диктовку":"Диктовка отключена");
  refreshState();
 }
 void requestMic(){
  if(askingMic)return;
  if(micGranted()){setVoice(true);return;}
  askingMic=true;
  try{requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},7);}
  catch(RuntimeException ex){askingMic=false;testLabel.setText("M1 · открой разрешения приложения и разреши микрофон");}
 }
 void checkMic(){
  if(testing!=null){testing.finish();testLabel.setText("Завершаю распознавание");refreshState();return;}
  switch(MicGate.step(has(),micGranted(),muted(),Voice.busy.get()||BridgeService.installing||searching)){
   case BLUETOOTH: ask();return;
   case MICROPHONE: requestMic();return;
   case MUTED: testLabel.setText("M2 · включи доступ к микрофону в Android");return;
   case BUSY: testLabel.setText("Дождись завершения текущей операции");return;
   case RUN: break;
  }
  setVoice(true);
  if(!micGranted())return;
  if(Voice.WATCH.equals(Voice.selected(this))){testLabel.setText("На часах открой чат → Голос. Дождись «Говори в часы». M1 означает, что загрузчик не поддерживает микрофон.");return;}
  testing=new Voice(getApplicationContext(),selectedAddress());testLabel.setText("Подожди надпись «Говори»");testing.start();refreshState();
 }
 void refreshAudio(){
  if(testing!=null){Voice.Event e;
   while(testing!=null&&(e=testing.poll())!=null){
    if(e.code==1)testLabel.setText(testing.prompt()+". Например, «один два три»");
    else if(e.code==2&&(e.text.startsWith("H7")||e.text.startsWith("H8")||e.text.startsWith("H10")||e.text.startsWith("H11"))){
     testLabel.setText(e.text+" · Android "+Build.VERSION.RELEASE+"\nНе удалось использовать микрофон часов вне звонка. Если удобно говорить рядом с телефоном, нажми «Выбрать микрофон» → «Микрофон телефона».");testing=null;
    }else{testLabel.setText(e.code==3?"Распознано — "+e.text:"Проверка — "+e.text+" · Android "+Build.VERSION.RELEASE);testing=null;}
   }
  }
  chooseMic.setEnabled(!searching&&!Voice.busy.get());
  boolean granted=micGranted(),enabled=granted&&prefs.getBoolean("voice",false);
  renderSwitch(enabled);
  openPermissions.setVisibility(!granted||!has()?View.VISIBLE:View.GONE);
  micTest.setText(MicGate.button(testing!=null,granted,enabled));
  micTest.setEnabled(testing!=null||(!searching&&!Voice.busy.get()&&!BridgeService.installing));
  String line;
  if(!has())line="Нужен доступ к устройствам поблизости";
  else try{
   List<Route> rs=Voice.outputs(getSystemService(AudioManager.class));String chosen=Voice.selected(this);
   Route out=Route.choose(rs,chosen,selectedAddress());
   line=Voice.WATCH.equals(chosen)?"CMF напрямую · нужен загрузчик с поддержкой микрофона WP3":Route.PHONE.equals(chosen)?"Источник — микрофон телефона":chosen.startsWith("call/")?"Источник — часы · профиль звонков":out!=null?"Аудиоканал — "+Voice.display(out):rs.isEmpty()?handsFree():(!chosen.isEmpty()?"Выбери микрофон заново":"Выбери часы вручную");
  }catch(Exception ex){line="Нет данных об аудиоканале";}
  String detail=MicGate.status(granted,muted(),enabled,BridgeService.running,BridgeService.servingVoice());
  voiceState.setText(line+"\n"+detail+(Voice.busy.get()?"\n"+Voice.state:""));
 }
 boolean micGranted(){return checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;}
 void exportFile(){Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"CmfGram-0.3.8.wp2app");try{startActivityForResult(save,8);}catch(Exception e){toast("Открой системный выбор файлов");}}
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request!=8||result!=RESULT_OK||data==null||data.getData()==null)return;
  try(java.io.OutputStream output=getContentResolver().openOutputStream(data.getData(),"wt")){
   output.write(BridgeService.personalized(this));output.flush();
   toast("Готово. Установи .wp2app через FMC");
  }catch(Exception e){toast("Ошибка сохранения. Выбери папку Загрузки");}
 }
 boolean has(){return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;}
 void ask(){ArrayList<String> p=new ArrayList<>();if(!has()){p.add(Manifest.permission.BLUETOOTH_CONNECT);p.add(Manifest.permission.BLUETOOTH_SCAN);}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)p.add(Manifest.permission.POST_NOTIFICATIONS);if(!p.isEmpty())requestPermissions(p.toArray(new String[0]),2);}
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==7){
  askingMic=false;
  if(micGranted())setVoice(true);
  else{
   setVoice(false);testLabel.setText("M1 · открой разрешения приложения → Микрофон → Разрешить при использовании");
  }
  return;
 }if(has())refreshDevices();}
 void updateCode(){String raw=BridgeService.pin(this);code.setText(revealed?raw:"• • • •");show.setText(revealed?"Скрыть PIN":"Показать PIN");if(revealed)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);}
 String name(BluetoothDevice d){String n=d.getName();return n==null?"BLE":n;}
 void remember(BluetoothDevice d,String advertised){String n=advertised==null?name(d):advertised;if(n.toLowerCase(Locale.ROOT).contains("cmf")&&n.toLowerCase(Locale.ROOT).contains("watch")&&d.getType()!=BluetoothDevice.DEVICE_TYPE_CLASSIC)devices.put(d.getAddress(),d);}
 void refreshDevices(){if(!has())return;String old=spinner.getSelectedItemPosition()>=0&&spinner.getSelectedItemPosition()<addresses.size()?addresses.get(spinner.getSelectedItemPosition()):null;try{BluetoothManager bm=getSystemService(BluetoothManager.class);for(BluetoothDevice d:bm.getConnectedDevices(BluetoothProfile.GATT))remember(d,null);if(bm.getAdapter()!=null)for(BluetoothDevice d:bm.getAdapter().getBondedDevices())remember(d,null);}catch(Exception ignored){}adapter.clear();addresses.clear();for(BluetoothDevice d:devices.values()){String a=d.getAddress();addresses.add(a);adapter.add(name(d)+" · "+a.substring(Math.max(0,a.length()-5)));}adapter.notifyDataSetChanged();String pref=old!=null?old:getSharedPreferences("bridge",MODE_PRIVATE).getString("address",null);int i=addresses.indexOf(pref);if(i>=0)spinner.setSelection(i);}
 void scan(){if(!has()){ask();return;}refreshDevices();try{BluetoothManager bm=getSystemService(BluetoothManager.class);scanner=bm.getAdapter().getBluetoothLeScanner();if(scanner==null){toast("Включи Bluetooth");return;}stopScan();scanner=bm.getAdapter().getBluetoothLeScanner();scanCallback=new ScanCallback(){@Override public void onScanResult(int t,ScanResult r){String name=r.getScanRecord()==null?null:r.getScanRecord().getDeviceName();remember(r.getDevice(),name);refreshDevices();}@Override public void onScanFailed(int code){scanCallback=null;toast("Ошибка поиска BLE: "+code);}};scanner.startScan(scanCallback);toast("Поиск часов — 8 секунд");h.postDelayed(()->{stopScan();refreshDevices();if(addresses.isEmpty())toast("Часы не найдены. Проверь Nothing X.");},8000);}catch(Exception e){scanCallback=null;toast("Не удалось начать поиск BLE");}}
 void stopScan(){if(scanner!=null&&scanCallback!=null){try{scanner.stopScan(scanCallback);}catch(Exception ignored){}scanCallback=null;}}
 void toggle(){if(BridgeService.running){stopService(new Intent(this,BridgeService.class));return;}if(!has()){ask();return;}if(addresses.isEmpty()){scan();return;}int i=spinner.getSelectedItemPosition();if(i<0||i>=addresses.size()){toast("Выбери часы");return;}String a=addresses.get(i);getSharedPreferences("bridge",MODE_PRIVATE).edit().putString("address",a).apply();try{startForegroundService(new Intent(this,BridgeService.class).putExtra("address",a));}catch(Exception e){toast("Android не разрешил запуск моста");}}
 void refreshState(){
 GramWidget.refresh(this);
 boolean run=BridgeService.running;
 int count=plugin.isChecked()?ChatProvider.peers().size():TelegramNotifications.chats().size();
 boolean dictating=micGranted()&&prefs.getBoolean("voice",false);
 for(Matrix m:widgets)m.refresh(count,dictating);
 spinner.setVisibility(addresses.isEmpty()?View.GONE:View.VISIBLE);
 empty.setVisibility(addresses.isEmpty()&&!run?View.VISIBLE:View.GONE);
 findWatch.setEnabled(!run&&scanCallback==null);
 findWatch.setText(scanCallback!=null?"Ищу…":"Поиск");
 String signal=BridgeService.ready?"BLE  3/3":run?"BLE  …":"BLE  ВЫКЛ";
 ble.setText(signal);for(TextView badge:badges)badge.setText(signal);
 findWatch.setAlpha(findWatch.isEnabled()?1f:.54f);
 installState.setVisibility(BridgeService.installStatus.isEmpty()?View.GONE:View.VISIBLE);testLabel.setVisibility(testLabel.length()==0?View.GONE:View.VISIBLE);
 if(prevRunning==null || prevRunning.booleanValue()!=run){
    prevRunning=run;
    start.setText(run?"Остановить":"Запустить");start.setContentDescription(run?"Остановить мост":"Запустить мост");
    start.setBackground(surface(run?0xff29292a:PAPER,24));start.setTextColor(run?FG:BG);
    if(getResources().getConfiguration().screenWidthDp>=350&&getResources().getConfiguration().fontScale<=1.2f)start.setCompoundDrawables(new Matrix.Icon(4,run?Matrix.RED:BG,dp(19)),null,null,null);
 }
 List<ChatProvider.Peer> visible=plugin.isChecked()?ChatProvider.peers():Collections.emptyList();
 StringBuilder list=new StringBuilder();for(ChatProvider.Peer peer:visible)list.append(peer.id).append('/').append(peer.title).append('/').append(peer.unread).append('/').append(peer.face.hashCode()).append(';');
 peersView.setVisibility(visible.isEmpty()?View.GONE:View.VISIBLE);
 if(!roster.contentEquals(list)){
   roster=list.toString();android.text.SpannableStringBuilder rows=new android.text.SpannableStringBuilder();
   for(ChatProvider.Peer peer:visible){
    if(rows.length()>0)rows.append("\n");
    int at=rows.length();rows.append("  ");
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
    rows.setSpan(new android.text.style.ImageSpan(icon,android.text.style.DynamicDrawableSpan.ALIGN_CENTER),at,at+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    rows.append(peer.title.replace('\n',' '));if(peer.unread>0)rows.append("   ·  ").append(String.valueOf(peer.unread));
   }
   peersView.setText(rows);
 }
 state.setText(BridgeService.status);install.setEnabled(BridgeService.ready&&!BridgeService.installing);install.setAlpha(install.isEnabled()?1f:0.5f);installState.setText(BridgeService.installStatus);start.setEnabled(!BridgeService.installing);spinner.setEnabled(!BridgeService.running);plugin.setEnabled(!BridgeService.running);voice.setEnabled(!askingMic&&!BridgeService.installing&&testing==null&&!Voice.busy.get());
 boolean on=plugin.isChecked()?ChatProvider.online():TelegramNotifications.instance!=null;
 notif.setText(plugin.isChecked()?(ChatProvider.locked?"Разблокируй exteraGram":on?"Плагин на связи":"Запусти мост и выбери чаты"):on?"Доступ предоставлен":"Доступ не активен");
 notif.setTextColor(on?BG:0xff9a2823);
 refreshAudio();}
 void toast(String t){Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}
 @Override protected void onResume(){super.onResume();refreshDevices();refreshState();h.removeCallbacks(tick);h.post(tick);}
 @Override protected void onPause(){super.onPause();if(testing!=null){testing.cancel();testing=null;}testLabel.setText("");h.removeCallbacks(tick);stopScan();revealed=false;updateCode();}
}
