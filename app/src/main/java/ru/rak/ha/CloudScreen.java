package ru.rak.ha;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.ScanResult;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import android.util.Base64;
import org.json.*;
import okhttp3.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

final class CloudScreen {
 final MainActivity a; final SharedPreferences p;
 HistoryScreen history;
 ServiceScreen serviceScreen;ServiceBanner serviceBanner;
 final Runnable serviceTick=new Runnable(){public void run(){if(!attached||!a.resumed)return;if(serviceBanner!=null)serviceBanner.refresh();if(serviceScreen!=null)serviceScreen.refreshOdometer();ui.postDelayed(this,2000);}};
 void closeService(){ui.removeCallbacks(serviceTick);if(serviceScreen!=null){ServiceScreen old=serviceScreen;serviceScreen=null;old.close();}if(serviceBanner!=null)serviceBanner.hide();serviceBanner=null;}
 java.math.BigDecimal serviceOdometer(){if(selected.isEmpty()||!ready)return null;if(!a.demo()&&OnlineSettings.direct(p)&&!fieldFresh("odometer"))return null;JSONObject s=states.get(exactSensor("odometer"));if(s==null)return null;JSONObject entity=entities.get(exactSensor("odometer"));boolean verified=entity!=null&&"prizrak".equals(entity.optString("platform"))&&entity.optString("unique_id").matches("prizrak_.+_odometer");java.math.BigDecimal km=ServicePolicy.odometer(s.optString("state",""),sensorUnit("odometer"),verified);if(km!=null){
  long at=0;try{at=java.time.Instant.parse(s.optString("last_updated",s.optString("last_changed"))).toEpochMilli();}catch(RuntimeException ignored){}
  if(!a.demo()&&OnlineSettings.direct(p))at=VehicleSafety.wallTime(fieldAt(selected,"odometer"),SystemClock.elapsedRealtime(),System.currentTimeMillis());
  if(at<=0)at=last;new ServiceReminders(a,ServiceReminders.sharedScope(this)).rememberOdometer(km,at);
 }return metricStale()?null:km;}
 java.math.BigDecimal knownServiceOdometer(){java.math.BigDecimal current=serviceOdometer();return current!=null?current:new ServiceReminders(a,ServiceReminders.sharedScope(this)).lastOdometer();}
 String serviceOdometerText(){java.math.BigDecimal current=serviceOdometer();if(current!=null)return ServiceScreen.km(current)+" км";ServiceReminders store=new ServiceReminders(a,ServiceReminders.sharedScope(this));java.math.BigDecimal old=store.lastOdometer();return old==null?"Пробег недоступен":ServiceScreen.km(old)+" км · последние данные";}
 void closeHistory(){if(history!=null){HistoryScreen old=history;history=null;old.close();}}
 String historyEntity(String domain,String key){String found="";for(JSONObject e:entities.values()){String[] m=metric(e);if(!belongs(e)||m==null||!domain.equals(m[3])||!key.equals(m[0]))continue;if(!found.isEmpty())return "";found=e.optString("entity_id");}return found;}
 void openSlotHistory(boolean car,int i){if(i==4){HistoryScreen.journal(this);return;}JSONObject e=slotEntity(slotKey(car,i));if(e!=null)HistoryScreen.sensor(this,e.optString("entity_id"));}
 final Handler ui=new Handler(Looper.getMainLooper());
 final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).pingInterval(20,TimeUnit.SECONDS).retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build();
 final LinkedHashMap<String,JSONObject> devices=new LinkedHashMap<>(), entities=new LinkedHashMap<>(), states=new LinkedHashMap<>();
 final HashMap<Integer,String> requests=new HashMap<>();
 WebSocket ws; TecelClient tecel;final TecelClient.AuthCache tecelAuth=TecelClient.SHARED_AUTH;final HashMap<String,JSONObject> tecelRaw=new HashMap<>();final HashMap<String,Long> tecelSeen=new HashMap<>();final HashMap<String,HashMap<String,Long>> tecelFields=new HashMap<>();String freshnessSignature="";long tecelClock;int seq,gen,attempt; boolean active,ready,attached,blocked,all,queued,tecelRateLimited;
 String selected,message="Не подключено"; long last; String routeKey=""; boolean backupRoute,fallbackMain; EditText wifiEditor; boolean pickNearby;
 LinearLayout actions,data,vehicleStatus,heroCar,heroMetrics; SwipeCard hero; TextView heroDots,primaryTab,allTab; boolean metricsPage=false; TextView name,status,doorSummary; VehicleDiagram diagram; String actionSignature="";int animatedEngine=-2,animatedGuard=-2; 
 static final long RESUME_COVER_IDLE_MS=30000;
 boolean startupSeen,interruptedStartup;long pausedAt=-1;StartupCover startup;
 void startStartup(){if(a.demo()||startupSeen)return;startupSeen=true;if(!hasDisplayCache())showStartup();}
 void showStartup(){
  if(!attached||!"cloud".equals(a.page)||a.gate!=null&&a.gate.locked||a.dashboardPanes==null||a.bannerHost==null||a.bannerHost.getChildCount()==0||startup!=null&&!startup.disposed)return;
  startup=new StartupCover(a,a.bannerHost.getChildAt(0),a.dashboardPanes);a.bannerHost.addView(startup,new FrameLayout.LayoutParams(-1,-1));queue();
 }
 void stopStartup(){if(startup!=null){startup.stop();startup=null;}}
 static final long ACTION_WAIT_MS=20000,BURST_MS=30000,POLL_MS=2000,READ_TIMEOUT_MS=8000,MANUAL_TIMEOUT_MS=15000;
 long burstUntil=0;boolean manualRefresh=false;int refreshRequest=-1;
 static final class PendingAction {
  final String key,device,entity,baseline;final int session;final long deadline;int request=-1;boolean accepted;
  PendingAction(String k,String d,String e,String b,int s){key=k;device=d;entity=e;baseline=b;session=s;deadline=SystemClock.elapsedRealtime()+ACTION_WAIT_MS;}
 }
 PendingAction pendingAction;
 // Visual state only. The existing PendingAction remains the authority for real commands.
 String demoWaitingKey="";Runnable demoWaitEnd;long waitingSince,completionAt;int completionGroup=-1;
 static int commandGroup(String key){return key.startsWith("guard_")?1:0;}
 static String waitingLabel(String key){switch(key){case "guard_on":return "Закрытие…";case "guard_off":return "Открытие…";case "autolaunch_on":return "Запуск двигателя…";default:return "Остановка двигателя…";}}
 String waitingKey(){return pendingAction!=null?pendingAction.key:demoWaitingKey;}
 void startWaitingVisual(){waitingSince=SystemClock.uptimeMillis();completionAt=0;completionGroup=-1;}
 void finishWaitingVisual(String key){if(attached&&active&&a.resumed&&"cloud".equals(a.page)){completionGroup=commandGroup(key);completionAt=SystemClock.uptimeMillis();}}
 void resetWaitingVisual(){if(demoWaitEnd!=null)ui.removeCallbacks(demoWaitEnd);demoWaitEnd=null;demoWaitingKey="";completionAt=0;completionGroup=-1;waitingSince=0;}
 void simulateWaiting(String key,String label,int group,int expected){
  if(!a.demo()||!a.resumed||a.gate.locked||dynamicCommand(group)!=expected||!usableCommand(expected))return;
  startWaitingVisual();demoWaitingKey=key;render();
  demoWaitEnd=()->{if(!key.equals(demoWaitingKey))return;demoWaitEnd=null;demoWaitingKey="";if(!a.demo()||!a.resumed||a.gate.locked||!attached||!"cloud".equals(a.page)){queue();return;}DemoSession.online(key);DemoSession.load(this);finishWaitingVisual(key);render();a.banner("Демо · выполнено",label,true);};
  ui.postDelayed(demoWaitEnd,1400);
 }
 final Runnable actionTimeout=()->clearAction();
 String confirmationEntity(String key){String domain=key.startsWith("guard_")?"binary_sensor":"sensor",sensor=key.startsWith("guard_")?"guard":"rpm";String found=null;for(JSONObject e:entities.values()){if(!belongs(e))continue;String id=e.optString("entity_id"),uid=e.optString("unique_id");if(id.startsWith(domain+".")&&(uid.endsWith("_"+sensor)||id.endsWith("_"+sensor))){if(found!=null)return "";found=id;}}return found==null?"":found;}
 void beginAction(String key){startWaitingVisual();WidgetCommand.appCommand.set(true);String entity=confirmationEntity(key);JSONObject s=states.get(entity);pendingAction=new PendingAction(key,selected,entity,s==null?"":s.optString("last_changed",""),gen);ui.removeCallbacks(actionTimeout);ui.postDelayed(actionTimeout,ACTION_WAIT_MS);}
 void clearAction(){PendingAction old=pendingAction;pendingAction=null;if(old!=null){finishWaitingVisual(old.key);WidgetCommand.appCommand.set(false);stopBurst();}if(old!=null&&old.session==gen&&old.request>=0&&"command".equals(requests.get(old.request)))requests.remove(old.request);ui.removeCallbacks(actionTimeout);queue();}
 void endAction(boolean success,String title,String detail){if(pendingAction==null)return;clearAction();if(active)a.banner(title,detail,success);}
 void checkAction(){PendingAction action=pendingAction;if(action!=null&&SystemClock.elapsedRealtime()>=action.deadline){clearAction();return;}if(action==null||action.session!=gen||!action.device.equals(selected)||!ready||!"on".equals(stateOf("binary_sensor","connection")))return;
  if(OnlineSettings.direct(p)&&!fieldFresh(action.key.startsWith("guard_")?"guard":"rpm"))return;
  JSONObject state=states.get(action.entity);if(state==null||action.baseline.isEmpty())return;String changed=state.optString("last_changed","");if(changed.isEmpty()||changed.compareTo(action.baseline)<=0)return;
  String v=state.optString("state","");boolean target=false;String result="";
  switch(action.key){case "guard_on":target="on".equals(v);result="Команда закрытия выполнена";break;case "guard_off":target="off".equals(v);result="Команда открытия выполнена";break;case "autolaunch_on":case "autolaunch_off":
   try{double rpm=Double.parseDouble(v);if(Double.isNaN(rpm)||Double.isInfinite(rpm)||rpm<0)return;target=action.key.equals("autolaunch_on")?rpm>0:rpm==0;result=action.key.equals("autolaunch_on")?"Двигатель запущен":"Двигатель остановлен";}catch(NumberFormatException ignored){return;}break;}
  if(target)endAction(true,"Команда выполнена",result);
 }

 final Runnable retry=()->connect(), redraw=()->{queued=false;render();};
 final Runnable burstTick=new Runnable(){public void run(){if(!active||SystemClock.elapsedRealtime()>=burstUntil){burstUntil=0;queue();return;}if(ready)readStates();ui.postDelayed(this,POLL_MS);}};
 final Runnable manualTimeout=()->finishManual(false,"Не удалось обновить данные · проверьте соединение");
 void startBurst(){if(a.demo()||!active)return;burstUntil=SystemClock.elapsedRealtime()+BURST_MS;ui.removeCallbacks(burstTick);ui.post(burstTick);queue();}
 void stopBurst(){burstUntil=0;ui.removeCallbacks(burstTick);}
 void finishManual(boolean ok,String error){if(!manualRefresh)return;manualRefresh=false;if(OnlineSettings.direct(p))refreshRequest=-1;ui.removeCallbacks(manualTimeout);if(a.dashboardPanes!=null)a.dashboardPanes.refreshing(false);if(attached&&!ok&&error!=null)a.notice(error);queue();}
 void manualUpdate(){if(a.demo()){DemoSession.load(this);queue();return;}if(!attached||!active||manualRefresh)return;manualRefresh=true;if(a.dashboardPanes!=null)a.dashboardPanes.refreshing(true);ui.removeCallbacks(manualTimeout);ui.postDelayed(manualTimeout,MANUAL_TIMEOUT_MS);
  checkRoute();if(OnlineSettings.direct(p)){if(ready){readStates();return;}String restriction=TecelClient.restriction(a);if(!restriction.isEmpty()){finishManual(false,restriction);return;}if(blocked&&tecelRateLimited){blocked=false;tecelRateLimited=false;}if(blocked){finishManual(false,message);return;}if(tecel==null){ui.removeCallbacks(retry);attempt=0;connect();}return;}if(ready){readStates();return;}if(blocked){finishManual(false,"Проверьте токен и права Home Assistant");return;}if(p.getString("cloud_url","").isEmpty()){finishManual(false,"Сначала настройте Home Assistant");return;}if(ws==null){ui.removeCallbacks(retry);attempt=0;connect();}}
 void readStates(){if(!active||!ready||refreshRequest>=0)return;if(OnlineSettings.direct(p)){if(manualRefresh&&tecel!=null)try{tecel.refresh();refreshRequest=0;}catch(Exception e){finishManual(false,"Не удалось обновить Tecel");}return;}
  try{req("get_states","refresh_states");refreshRequest=seq;final int request=seq,session=gen;ui.postDelayed(()->{if(session!=gen||refreshRequest!=request)return;requests.remove(request);refreshRequest=-1;finishManual(false,"Home Assistant не ответил на обновление");},READ_TIMEOUT_MS);}catch(Exception e){refreshRequest=-1;failed("Не удалось получить данные Home Assistant");}}

 final Runnable networkWatch=new Runnable(){public void run(){if(!active)return;checkRoute();if(OnlineSettings.direct(p)&&ready){String next=selected+":"+fieldFresh("guard")+":"+fieldFresh("rpm")+":"+fieldFresh("connection");if(!next.equals(freshnessSignature)){freshnessSignature=next;queue();}}ui.postDelayed(this,3000);}};
 static final String[] KEYS={"guard_on","guard_off","autolaunch_on","autolaunch_off"}, LABELS={"Закрыть","Открыть","Автозапуск / продлить","Остановить автозапуск"};
 CloudScreen(MainActivity activity){a=activity;p=a.prefs;selected=p.getString("cloud_device","");}
 void show(){
  if(a.demo())DemoSession.load(this);
  if(!a.haConfigured()){a.settings();return;}if(a.gate!=null&&a.gate.locked)return;
  a.base("cloud","Автомобиль","");attached=true;all=true;
  name=a.screenTitle;status=a.screenSubtitle;
  boolean wide=a.wide();FoldPanes panes=a.createDashboardPanes();panes.onRefresh=()->manualUpdate();LinearLayout left=panes.controls,right=panes.sensors;
  hero=new SwipeCard(a,delta->{metricsPage=!metricsPage;updateHeroDots();});hero.setBackground(a.panel(MainActivity.PANEL,DesignTokens.HERO));hero.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));left.addView(hero,new LinearLayout.LayoutParams(-1,-2));
  heroCar=a.vertical();hero.addView(heroCar);
  diagram=new VehicleDiagram(a);diagram.reserveMetricSpace=true;carMetricHold=new MetricHold((v,x,y)->{VehicleDiagram d=(VehicleDiagram)v;int hit=d.metricAt(x,y);return hit>=0?hit:HistoryScreen.allowed(this)&&d.bodyAt(x,y)?4:-1;},i->{if(i<4)pickSlot(true,i);},i->openSlotHistory(true,i));diagram.setOnTouchListener(carMetricHold);diagram.setOnLongClickListener(v->{pickCarSlot();return true;});heroCar.addView(diagram,new LinearLayout.LayoutParams(-1,a.dp(180)));left.addOnLayoutChangeListener((view,ll,tt,rr,bb,ol,ot,orr,ob)->{int width=rr-ll;if(width<=0||diagram==null||!attached||view!=panes.controls)return;int target=Math.max(a.dp(150),Math.min(a.dp(280),(int)(width*.68f)));int windowHeight=panes.getHeight();if(windowHeight>0)target=Math.min(target,Math.max(a.dp(110),(int)(windowHeight*.56f)));if(diagram.getLayoutParams().height!=target){diagram.getLayoutParams().height=target;diagram.requestLayout();}if(rr-ll!=orr-ol)queue();});
  doorSummary=a.text("",13,MainActivity.MUTED);doorSummary.setGravity(Gravity.CENTER);heroCar.addView(doorSummary);
  heroMetrics=a.vertical();hero.addView(heroMetrics);heroLayoutKey="";heroCards.clear();heroIcons.clear();heroValues.clear();heroLabels.clear();heroAge=null;heroMetricHold=new MetricHold((v,x,y)->x>=0&&y>=0&&x<v.getWidth()&&y<v.getHeight()?(Integer)v.getTag():-1,i->pickSlot(false,i),i->openSlotHistory(false,i));
  heroDots=a.text("",12,MainActivity.ACCENT);heroDots.setGravity(Gravity.CENTER);heroDots.setPadding(0,a.dp(8),0,a.dp(8));heroDots.setMinHeight(a.dp(DesignTokens.TOUCH));left.addView(heroDots);heroDots.setOnClickListener(v->{if(hero!=null)hero.advance(1);});switchHero();

  actionSignature="";animatedEngine=-2;animatedGuard=-2;actions=a.vertical();left.addView(actions);
  boolean expanded=p.getBoolean("parameters_expanded",wide);Button expand=DashboardButtons.disclosure(a,expanded);LinearLayout.LayoutParams expandParams=new LinearLayout.LayoutParams(-1,-2);expandParams.setMargins(a.dp(DesignTokens.CARD_MARGIN),a.dp(DesignTokens.GAP),a.dp(DesignTokens.CARD_MARGIN),a.dp(DesignTokens.CARD_MARGIN));right.addView(expand,expandParams);serviceBanner=new ServiceBanner(this);ui.removeCallbacks(serviceTick);ui.post(serviceTick);data=a.vertical();dashboardLayout="";dashboardRows.clear();right.addView(data);right.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(attached&&v==panes.sensors&&r-l!=or-ol)queue();});
  data.setVisibility(expanded?View.VISIBLE:View.GONE);expand.setOnClickListener(v->{boolean open=data.getVisibility()!=View.VISIBLE;data.setVisibility(open?View.VISIBLE:View.GONE);DashboardButtons.setExpanded(a,expand,open);p.edit().putBoolean("parameters_expanded",open).apply();render();if(open)MotionUi.reveal(data,a.dp(8));else MotionUi.reset(data);MotionUi.state(expand);});panes.post(()->panes.arrange());startStartup();render();if(active&&ws==null&&!blocked)connect();
 }
 void updateSensorTabs(){
  if(primaryTab==null||allTab==null)return;TextView[] tabs={primaryTab,allTab};for(int i=0;i<tabs.length;i++){TextView tab=tabs[i];boolean chosen=all==(i==1);tab.setSelected(chosen);tab.setTextColor(chosen?MainActivity.onAccent(MainActivity.ACCENT):MainActivity.MUTED);tab.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(a.ripple()),a.panel(chosen?MainActivity.ACCENT:MainActivity.PANEL,12),null));tab.setContentDescription(tab.getText()+(chosen?", выбрано":""));}
 }
 void switchHero(){if(hero!=null)hero.setPage(metricsPage?1:0);updateHeroDots();}
 void updateHeroDots(){if(heroDots==null)return;heroDots.setText(metricsPage?"•  ━  Датчики":"━  •  Автомобиль");heroDots.setContentDescription((metricsPage?"Датчики":"Автомобиль")+" · следующая карточка, свайп в любую сторону");}
 void detach(){resetWaitingVisual();closeHistory();closeService();cancelMetricHolds();heroLayoutKey="";heroCards.clear();heroIcons.clear();heroValues.clear();heroLabels.clear();heroAge=null;stopStartup();displayedMetrics.clear();if(hero!=null)hero.cancelMotion();if(data!=null)MotionUi.reset(data);finishManual(false,null);attached=false;ui.removeCallbacks(redraw);queued=false;data=null;actions=null;vehicleStatus=null;diagram=null;doorSummary=null;heroCar=null;heroMetrics=null;hero=null;heroDots=null;primaryTab=null;allTab=null;actionSignature="";}
 void resume(){if(!LegalScreen.accepted(p))return;if(attached){ui.removeCallbacks(serviceTick);ui.post(serviceTick);}if(a.demo()){active=true;DemoSession.load(this);queue();return;}long now=SystemClock.elapsedRealtime();boolean reload=interruptedStartup||pausedAt>=0&&now-pausedAt>=RESUME_COVER_IDLE_MS;pausedAt=-1;interruptedStartup=false;if(reload&&!hasDisplayCache())showStartup();active=true;routeKey=networkKey();fallbackMain=false;ui.removeCallbacks(networkWatch);ui.post(networkWatch);if(ws==null&&!blocked)connect();}
 void pause(){resetWaitingVisual();closeHistory();ui.removeCallbacks(serviceTick);if(serviceScreen!=null){serviceScreen.close();serviceScreen=null;}if(serviceBanner!=null)serviceBanner.hide();cancelMetricHolds();if(pausedAt<0)pausedAt=SystemClock.elapsedRealtime();if(startup!=null&&!startup.disposed&&!startup.closing)interruptedStartup=true;stopStartup();if(hero!=null)hero.cancelMotion();if(data!=null)MotionUi.reset(data);active=false;clearAction();stopBurst();finishManual(false,null);ui.removeCallbacks(networkWatch);ui.removeCallbacks(retry);disconnect("Соединение приостановлено");}
 Network activeNetwork(){try{ConnectivityManager manager=(ConnectivityManager)a.getSystemService(Context.CONNECTIVITY_SERVICE);return manager.getActiveNetwork();}catch(Exception e){return null;}}
 String currentSsid(){
  if(!a.granted(android.Manifest.permission.ACCESS_FINE_LOCATION))return "";
  try{ConnectivityManager manager=(ConnectivityManager)a.getSystemService(Context.CONNECTIVITY_SERVICE);Network n=manager.getActiveNetwork();NetworkCapabilities caps=manager.getNetworkCapabilities(n);if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return "";
   WifiManager wifi=(WifiManager)a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);WifiInfo info=wifi.getConnectionInfo();if(info==null)return "";String ssid=info.getSSID();if(ssid==null||ssid.equalsIgnoreCase("<unknown ssid>"))return "";if(ssid.length()>=2&&ssid.startsWith("\"")&&ssid.endsWith("\""))ssid=ssid.substring(1,ssid.length()-1);return ssid;
  }catch(Exception e){return "";}
 }
 LinkedHashSet<String> wifiNames(String raw){LinkedHashSet<String> names=new LinkedHashSet<>();for(String line:raw.split("\\r?\\n")){String n=line.trim();if(!n.isEmpty())names.add(n);}return names;}
 boolean prefersBackup(){String backup=p.getString("cloud_backup_url","");if(backup.isEmpty())return false;String ssid=currentSsid();return !ssid.isEmpty()&&wifiNames(p.getString("cloud_wifi_names","")).contains(ssid);}
 String networkKey(){Network n=activeNetwork();return (n==null?"none":n.toString())+"|"+(OnlineSettings.direct(p)?"tecel":String.valueOf(prefersBackup()));}
 void checkRoute(){if(a.demo())return;String next=networkKey();if(next.equals(routeKey))return;routeKey=next;fallbackMain=false;attempt=0;ui.removeCallbacks(retry);disconnect("Сеть изменилась · переподключение");if(!blocked)connect();}
 void addWifi(String name){if(wifiEditor==null||!"cloud_settings".equals(a.page))return;LinkedHashSet<String> names=wifiNames(wifiEditor.getText().toString());names.add(name);wifiEditor.setText(android.text.TextUtils.join("\n",names));}
 void chooseWifi(boolean nearby){
  if(!a.granted(android.Manifest.permission.ACCESS_FINE_LOCATION)){pickNearby=nearby;a.requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},84);return;}
  if(!nearby){String ssid=currentSsid();if(ssid.isEmpty())a.notice("Имя Wi-Fi не определено. Включите геолокацию или введите SSID вручную.");else addWifi(ssid);return;}
  TreeSet<String> names=new TreeSet<>();String current=currentSsid();if(!current.isEmpty())names.add(current);
  try{WifiManager wifi=(WifiManager)a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);if(wifi!=null)for(ScanResult s:wifi.getScanResults())if(s.SSID!=null&&!s.SSID.isEmpty())names.add(s.SSID);}catch(SecurityException denied){a.notice("Доступ к Wi-Fi ограничен Android. Введите SSID вручную.");}catch(Exception ignored){}
  if(names.isEmpty()){a.notice("Список сетей недоступен. Добавьте SSID вручную.");return;}
  String[] values=names.toArray(new String[0]);boolean[] checked=new boolean[values.length];LinkedHashSet<String> previous=wifiNames(wifiEditor.getText().toString());for(int i=0;i<values.length;i++)checked[i]=previous.contains(values[i]);
  new UiDialog(a).setTitle("Доступные Wi-Fi сети").setMultiChoiceItems(values,checked,(d,k,on)->checked[k]=on).setNegativeButton("Отмена",null).setPositiveButton("Применить",(d,k)->{if(wifiEditor==null||!"cloud_settings".equals(a.page))return;for(int i=0;i<values.length;i++){if(checked[i])previous.add(values[i]);else previous.remove(values[i]);}wifiEditor.setText(android.text.TextUtils.join("\n",previous));}).show();
 }
 void wifiPermissionResult(){if(!"cloud_settings".equals(a.page))return;if(a.granted(android.Manifest.permission.ACCESS_FINE_LOCATION))chooseWifi(pickNearby);else a.notice("Без точного разрешения Wi-Fi определяется не всегда. Используется основной адрес.");}

 void close(){pause();client.dispatcher().executorService().shutdown();client.connectionPool().evictAll();}
 void disconnect(String m){closeHistory();clearAction();gen++;refreshRequest=-1;if(ws!=null)ws.cancel();ws=null;if(tecel!=null){tecel.close();tecel=null;}ready=false;requests.clear();message=m;queue();}
 String token()throws Exception{return SecureStorage.readText(a,SecureStorage.Kind.HA);}
 void saveToken(SharedPreferences.Editor e,String t)throws Exception{SecureStorage.write(a,e,SecureStorage.Kind.HA,t.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
 String endpoint(String raw,boolean http)throws Exception{
  Uri u=Uri.parse(raw.trim());String s=u.getScheme();if(u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||(!"https".equals(s)&&!("http".equals(s)&&http)))throw new Exception();
  String path=u.getPath();if(path!=null&&!path.isEmpty()&&!"/".equals(path))throw new Exception();
  return ("https".equals(s)?"wss":"ws")+"://"+u.getEncodedAuthority()+"/api/websocket";
 }
 EditText field(String label,String hint,String value,int type){a.root.addView(a.text(label,15,MainActivity.TEXT));if((type&InputType.TYPE_MASK_VARIATION)==InputType.TYPE_TEXT_VARIATION_PASSWORD){SecretField entry=SecretField.themed(a,hint,false);entry.input.setText(value);a.root.addView(entry);return entry.input;}EditText e=new EditText(a);e.setSingleLine(true);e.setInputType(type);e.setHint(hint);e.setText(value);a.styleField(e);a.root.addView(e);return e;}
 void settings(){
  if(OnlineSettings.direct(p)){OnlineSettings.show(a);return;}
  a.base("cloud_settings","Home Assistant","Адреса, сети Wi-Fi и токен");
  a.settingsBack(()->a.settings());
  int from=a.root.getChildCount();a.root.addView(a.text("Установите интеграцию Prizrak Monitoring в Home Assistant. В профиле пользователя HA создайте долгосрочный токен доступа и укажите адрес сервера ниже.",14,MainActivity.MUTED));EditText address=field("Основной адрес","https://ha.example.org",p.getString("cloud_url",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
  EditText backup=field("Резервный адрес (необязательно)","http://192.168.1.100:8123",p.getString("cloud_backup_url",""),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
  EditText secret=field("Токен доступа",p.contains("cloud_cipher")?"Токен сохранён; пустое поле — не менять":"Долгосрочный токен HA","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
  Switch lan=new StyledToggle(a);lan.setText("Разрешить HTTP в доверенной сети / VPN");lan.setTextColor(MainActivity.TEXT);lan.setChecked(p.getBoolean("cloud_http",false));a.root.addView(lan);boolean[] confirmingHttp={false};lan.setOnCheckedChangeListener((v,on)->{if(!on||confirmingHttp[0])return;lan.setChecked(false);new UiDialog(a).setTitle("Разрешить незащищённый HTTP?").setMessage("Токен Home Assistant будет передаваться без TLS. В сети его могут перехватить. Используйте HTTPS или защищённый VPN. Продолжайте только в доверенной сети.").setNegativeButton("Отмена",null).setPositiveButton("Разрешить",(d,k)->{confirmingHttp[0]=true;lan.setChecked(true);confirmingHttp[0]=false;}).show();});
  a.root.addView(a.text("Оба адреса должны вести к одному Home Assistant. Используйте HTTPS. ВНИМАНИЕ: HTTP передаёт токен без шифрования; его могут перехватить в сети. Имя Wi-Fi не подтверждает подлинность сети. Разрешайте HTTP только в доверенной сети или защищённом VPN.",13,MainActivity.WARN));
  a.wrapCard(from,"Адреса и авторизация",R.drawable.ic_signal);from=a.root.getChildCount();
  a.root.addView(a.text("Wi-Fi для резервного адреса",15,MainActivity.TEXT));wifiEditor=new EditText(a);wifiEditor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);wifiEditor.setMinLines(2);wifiEditor.setHint("Домашняя сеть\nЕщё одна сеть");wifiEditor.setText(p.getString("cloud_wifi_names",""));a.styleField(wifiEditor);a.root.addView(wifiEditor);
  a.root.addView(a.text("По одному имени SSID на строку. В этих сетях используется резервный адрес; если он недоступен, пробуем основной. В других сетях — только основной.",13,MainActivity.MUTED));
  Button add=a.button("Добавить текущую Wi-Fi сеть",false);a.root.addView(add);add.setOnClickListener(v->chooseWifi(false));Button nearby=a.button("Выбрать сети из списка",false);a.root.addView(nearby);nearby.setOnClickListener(v->chooseWifi(true));
  a.root.addView(a.text("Android требует разрешение на точное местоположение для чтения SSID. Координаты не собираются. При отсутствии разрешения или выключенной геолокации используется основной адрес.",12,MainActivity.MUTED));a.wrapCard(from,"Автоматический выбор адреса",R.drawable.ic_signal);from=a.root.getChildCount();
  EditText alias=field("Название автомобиля (необязательно)","Имя из Home Assistant",p.getString("cloud_name",""),InputType.TYPE_CLASS_TEXT);
  a.wrapCard(from,"Автомобиль",R.drawable.ic_nav_car);
  Button save=a.button("Сохранить и подключиться",true);save.setOnClickListener(v->{if(!OnlineSettings.canSwitch(a))return;try{
   String raw=address.getText().toString().trim(),reserve=backup.getText().toString().trim(),t=secret.getText().toString().trim();endpoint(raw,lan.isChecked());if(!reserve.isEmpty())endpoint(reserve,lan.isChecked());String wifiList=android.text.TextUtils.join("\n",wifiNames(wifiEditor.getText().toString()));
   if(t.isEmpty()&&!p.contains("cloud_cipher")){secret.setError("Введите токен");return;}
   boolean changed=!raw.equals(p.getString("cloud_url",""))||!t.isEmpty();
   SharedPreferences.Editor e=p.edit().putString("cloud_url",raw).putString("cloud_backup_url",reserve).putString("cloud_wifi_names",wifiList).putBoolean("cloud_http",lan.isChecked()).putString("cloud_name",alias.getText().toString().trim());if(!t.isEmpty())saveToken(e,t);
   secret.setText("");OnlineSettings.select(a,e,false,changed);
  }catch(Exception e){a.notice(SecureStorage.needsAuth(e)?SecureStorage.error(e):"Проверьте адрес, разрешение HTTP и токен");}});
  from=a.root.getChildCount();Button forget=a.button("Удалить подключение",false);a.root.addView(forget);forget.setOnClickListener(v->new UiDialog(a).setTitle("Удалить адрес и токен?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->{if(!OnlineSettings.canSwitch(a))return;boolean activeHa=!OnlineSettings.direct(p);SharedPreferences.Editor e=p.edit().remove("cloud_url").remove("cloud_backup_url").remove("cloud_wifi_names").remove("cloud_iv").remove("cloud_cipher").remove("ha_device");if(activeHa){pause();e.remove("cloud_device");}if(!e.commit()){a.notice("Не удалось удалить подключение");return;}SecureStorage.delete(a,SecureStorage.Kind.HA);DashboardSnapshot.clearSource(a,false);if(activeHa){resetSource();VehicleWidgets.clear(a);}settings();}).show());
  Button back=a.button(a.haConfigured()?"К автомобилю":"К настройкам",false);a.root.addView(back);back.setOnClickListener(v->{if(a.haConfigured())show();else a.settings();});a.wrapCard(from,"Управление подключением",R.drawable.ic_nav_settings);
  from=a.root.getChildCount();a.root.addView(save);a.wrapCard(from,"Сохранение",R.drawable.ic_guard_status);
 }
 void connect(){
  if(a.demo())return;
  if(!LegalScreen.accepted(p)||!active||ws!=null||tecel!=null||blocked)return;if(OnlineSettings.direct(p)){connectTecel();return;}backupRoute=prefersBackup()&&!fallbackMain;String raw=p.getString(backupRoute?"cloud_backup_url":"cloud_url","");if(raw.isEmpty()){message="Укажите адрес и токен Home Assistant";queue();return;}
  final String url;try{SecureStorage.checkAccess(a,SecureStorage.Kind.HA);url=endpoint(raw,p.getBoolean("cloud_http",false));}catch(Exception e){message=SecureStorage.needsAuth(e)||e instanceof SecureStorage.MigrationRequired?SecureStorage.error(e):"Проверьте настройки подключения";queue();return;}
  final int g=++gen;seq=0;requests.clear();ready=false;message="Подключение · "+(backupRoute?"резервный адрес":"основной адрес")+"…";queue();
  try{ws=client.newWebSocket(new Request.Builder().url(url).build(),new WebSocketListener(){
   @Override public void onMessage(WebSocket w,String s){ui.post(()->{if(g==gen)receive(s);});}
   @Override public void onFailure(WebSocket w,Throwable e,Response r){ui.post(()->{if(g==gen)failed("Нет связи с Home Assistant");});}
   @Override public void onClosed(WebSocket w,int c,String r){ui.post(()->{if(g==gen)failed("Соединение закрыто");});}
   @Override public void onClosing(WebSocket w,int c,String r){w.close(1000,null);}
  });ui.postDelayed(()->{if(g==gen&&!ready&&ws!=null)failed("Истекло время подключения");},30000);}catch(Exception e){failed("Ошибка адреса или сети");}
 }

 void resetSource(){disconnect("Подключение");tecelAuth.clear();tecelRaw.clear();tecelSeen.clear();tecelFields.clear();freshnessSignature="";states.clear();entities.clear();devices.clear();last=0;selected=p.getString("cloud_device","");blocked=false;tecelRateLimited=false;attempt=0;fallbackMain=false;ui.removeCallbacks(retry);}
 String tecelId(String domain,String device,String key){return domain+".tecel_"+device+"_"+key;}
 void tecelEntity(String domain,String device,String key)throws JSONException{String id=tecelId(domain,device,key);entities.put(id,obj("entity_id",id,"unique_id","tecel_"+device+"_"+key,"device_id",device,"platform","prizrak"));}
 String tecelTimestamp(){tecelClock=Math.max(System.currentTimeMillis(),tecelClock+1);java.text.SimpleDateFormat f=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US);f.setTimeZone(TimeZone.getTimeZone("UTC"));return f.format(new Date(tecelClock));}
 void tecelState(String domain,String device,String key,String value,String unit,String stamp)throws JSONException{String id=tecelId(domain,device,key);JSONObject old=states.get(id);String changed=old!=null&&value.equals(old.optString("state"))?old.optString("last_changed",stamp):stamp;JSONObject attrs=obj("unit_of_measurement",unit);states.put(id,obj("entity_id",id,"state",value,"attributes",attrs,"last_changed",changed,"last_updated",stamp));}
 void connectTecel(){if(a.demo())return;
  String restriction=TecelClient.restriction(a);if(!restriction.isEmpty()){blocked=true;tecelRateLimited=TecelClient.rateLimited(a);message=restriction;ui.removeCallbacks(retry);finishManual(false,restriction);queue();return;}
  if(TecelClient.inUse()){ui.removeCallbacks(retry);ui.postDelayed(retry,1000);return;}
  if(!OnlineSettings.saved(p)){message="Настройте подключение Tecel";queue();return;}
  final int session=++gen;ready=false;backupRoute=false;requests.clear();states.clear();entities.clear();devices.clear();tecelRaw.clear();tecelSeen.clear();tecelFields.clear();freshnessSignature="";last=0;message="Подключение к Tecel…";queue();
  tecel=new TecelClient(a,tecelAuth,new TecelClient.Listener(){
   boolean current(){return session==gen&&active&&OnlineSettings.direct(p)&&tecel!=null;}
   public void devices(JSONArray list){if(!current())return;try{
    for(int i=0;i<list.length();i++){JSONObject d=list.optJSONObject(i);long n=d==null?-1:d.optLong("device_id",-1);if(n<=0)continue;String id=String.valueOf(n);devices.put(id,obj("id",id,"name",d.optString("name","Автомобиль")));for(String[] m:TecelModel.SENSORS)tecelEntity("sensor",id,m[0]);for(String[] m:TecelModel.BINARY)tecelEntity("binary_sensor",id,m[0]);for(String key:KEYS){tecelEntity("button",id,key);tecelState("button",id,key,"unknown","",tecelTimestamp());}}
    ArrayList<String> ids=cars();if(!ids.contains(selected))selected=ids.size()==1?ids.get(0):"";p.edit().putString("cloud_device",selected).apply();ready=true;attempt=0;message=ids.isEmpty()?"Tecel: автомобили не найдены":"Tecel · ожидание данных";if(ids.isEmpty())finishManual(false,"Автомобили не найдены");queue();
   }catch(Exception e){failed("Некорректный список автомобилей Tecel");}}
   public void event(String device,JSONObject patch){if(!current()||!devices.containsKey(device))return;try{
    JSONObject full=tecelRaw.get(device);if(full==null){full=new JSONObject();tecelRaw.put(device,full);}TecelModel.merge(full,patch);String stamp=tecelTimestamp();long now=SystemClock.elapsedRealtime();tecelSeen.put(device,now);HashMap<String,Long> fields=tecelFields.get(device);if(fields==null){fields=new HashMap<>();tecelFields.put(device,fields);}for(String key:new String[]{"guard","rpm","connection"})VehicleSafety.observe(fields,key,patch.has(VehicleSafety.field(key)),now);if(patch.has("route")){if(ServicePolicy.kilometers(TecelModel.value(patch,"route"),"km")!=null)fields.put("odometer",now);else fields.remove("odometer");}
    for(String[] m:TecelModel.SENSORS){String value="last_update".equals(m[0])?stamp:TecelModel.value(full,m[1]);tecelState("sensor",device,m[0],value.isEmpty()?"unknown":value,m[2],stamp);}
    for(String[] m:TecelModel.BINARY)tecelState("binary_sensor",device,m[0],TecelModel.binary(m[0],TecelModel.value(full,m[1])),"",stamp);
    if(device.equals(selected)){last=System.currentTimeMillis();serviceOdometer();syncDisplay();checkAction();finishManual(true,null);}queue();
   }catch(Exception e){failed("Неподдерживаемые данные Tecel");}}
   public void completion(int request,boolean ok){if(!current()||pendingAction==null||pendingAction.session!=session||pendingAction.request!=request)return;if(SystemClock.elapsedRealtime()>=pendingAction.deadline){clearAction();return;}if(ok){pendingAction.accepted=true;checkAction();}else endAction(false,"Команда отклонена","Tecel вернул ошибку выполнения.");queue();}
   public void failure(String reason,boolean credentials){if(!current())return;if(credentials){blocked=true;tecelRateLimited=TecelClient.rateLimited(a);ui.removeCallbacks(retry);disconnect(reason);finishManual(false,reason);}else failed(reason);}
  });tecel.start();
 }
 long fieldAt(String device,String key){HashMap<String,Long> fields=tecelFields.get(device);Long at=fields==null?null:fields.get(key);return at==null?0:at;}
 boolean fieldFresh(String key){return VehicleSafety.fresh(fieldAt(selected,key),SystemClock.elapsedRealtime());}
 long[] criticalTimes(){long now=SystemClock.elapsedRealtime(),wall=System.currentTimeMillis();return new long[]{VehicleSafety.wallTime(fieldAt(selected,"guard"),now,wall),VehicleSafety.wallTime(fieldAt(selected,"rpm"),now,wall),VehicleSafety.wallTime(fieldAt(selected,"connection"),now,wall)};}
 boolean tecelFresh(){return a.demo()||fieldFresh("connection");}
 void failed(String reason){fallbackMain=!OnlineSettings.direct(p)&&backupRoute&&prefersBackup();disconnect(reason);if(active&&!blocked){long delay=OnlineSettings.direct(p)?Math.min(60000,5000L<<Math.min(attempt++,4)):Math.min(30000,1000L<<Math.min(attempt++,5));ui.removeCallbacks(retry);ui.postDelayed(retry,delay);}}
 JSONObject obj(Object... v)throws JSONException{JSONObject j=new JSONObject();for(int i=0;i<v.length;i+=2)j.put((String)v[i],v[i+1]);return j;}
 void send(JSONObject j){if(a.demo()||ws==null||!ws.send(j.toString()))throw new IllegalStateException();}
 void req(String type,String label,Object... args)throws JSONException{JSONObject j=obj("id",++seq,"type",type);for(int i=0;i<args.length;i+=2)j.put((String)args[i],args[i+1]);requests.put(seq,label);send(j);}
 void receive(String raw){
  try{JSONObject j=new JSONObject(raw);String type=j.optString("type");
   if("auth_required".equals(type)){String secret=token();if(secret.isEmpty())throw new IllegalStateException();send(obj("type","auth","access_token",secret));return;}
   if("auth_invalid".equals(type)){blocked=true;disconnect("Токен отклонён. Проверьте настройки");finishManual(false,"Токен Home Assistant отклонён");return;}
   if("auth_ok".equals(type)){req("config/device_registry/list","devices");req("config/entity_registry/list","entities");return;}
   if("result".equals(type)){
    String kind=requests.remove(j.optInt("id"));if(kind==null)return;boolean ok=j.optBoolean("success",false);
    if("command".equals(kind)){if(pendingAction==null||pendingAction.session!=gen||pendingAction.request!=j.optInt("id")){queue();return;}if(SystemClock.elapsedRealtime()>=pendingAction.deadline){clearAction();return;}if(ok){startBurst();pendingAction.accepted=true;checkAction();}else{stopBurst();endAction(false,"Команда отклонена","Home Assistant вернул ошибку выполнения.");}queue();return;}
    if("refresh_states".equals(kind)){refreshRequest=-1;JSONArray snapshot=j.optJSONArray("result");if(ok&&snapshot!=null){for(int i=0;i<snapshot.length();i++){JSONObject s=snapshot.optJSONObject(i);if(s!=null&&entities.containsKey(s.optString("entity_id")))putState(s);}serviceOdometer();syncDisplay();checkAction();finishManual(true,null);queue();}else finishManual(false,"Home Assistant отклонил обновление");return;}
    if(!ok){blocked=true;disconnect("API отклонил запрос "+kind+". Проверьте права токена.");return;}
    JSONArray arr=j.optJSONArray("result");if(("devices".equals(kind)||"entities".equals(kind)||"states".equals(kind))&&arr==null){failed("Неполный ответ Home Assistant");return;}
    if("devices".equals(kind)){devices.clear();if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject d=arr.optJSONObject(i);if(d!=null)devices.put(d.optString("id"),d);}}
    if("entities".equals(kind)){entities.clear();if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject e=arr.optJSONObject(i);if(e!=null&&"prizrak".equals(e.optString("platform"))&&e.isNull("disabled_by"))entities.put(e.optString("entity_id"),e);}}
    if(("devices".equals(kind)||"entities".equals(kind))&&!requests.containsValue("devices")&&!requests.containsValue("entities")){
     ArrayList<String> ids=cars();if(!ids.contains(selected)){selected=ids.size()==1?ids.get(0):"";p.edit().putString("cloud_device",selected).apply();}states.clear();req("subscribe_events","sub","event_type","state_changed");
    }
    if("sub".equals(kind))req("get_states","states");
    if("states".equals(kind)){if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject s=arr.optJSONObject(i);if(s!=null&&entities.containsKey(s.optString("entity_id")))putState(s);}
     ready=true;serviceOdometer();syncDisplay();attempt=0;message=cars().isEmpty()?"Устройства Prizrak не найдены":"Home Assistant · "+(backupRoute?"резервный адрес":"основной адрес");finishManual(true,null);queue();}
   }else if("event".equals(type)){JSONObject e=j.optJSONObject("event"),d=e==null?null:e.optJSONObject("data");if(d!=null){String id=d.optString("entity_id");if(entities.containsKey(id)){JSONObject s=d.optJSONObject("new_state");if(s==null)states.remove(id);else putState(s);if(ready){serviceOdometer();syncDisplay();}checkAction();queue();}}}
  }catch(Exception e){if(SecureStorage.needsAuth(e)||e instanceof SecureStorage.MigrationRequired){blocked=true;disconnect(SecureStorage.error(e));}else failed("Ошибка обмена с Home Assistant");}
 }
 void putState(JSONObject s){String id=s.optString("entity_id");JSONObject old=states.get(id);if(old==null||s.optString("last_updated").compareTo(old.optString("last_updated"))>=0){states.put(id,s);last=System.currentTimeMillis();}}
 ArrayList<String> cars(){LinkedHashSet<String> ids=new LinkedHashSet<>();for(JSONObject e:entities.values()){String id=e.optString("device_id","");if(!id.isEmpty()&&!"null".equals(id)&&devices.containsKey(id))ids.add(id);}return new ArrayList<>(ids);}
 String display(String id){JSONObject d=devices.get(id);if(d==null){snapshot.load(this);return id.equals(selected)&&!snapshot.name.isEmpty()?snapshot.name:"Автомобиль";}String n=d.optString("name_by_user","");return n.isEmpty()||"null".equals(n)?d.optString("name","Автомобиль"):n;}
 boolean belongs(JSONObject e){return !selected.isEmpty()&&selected.equals(e.optString("device_id"));}
 String command(String key){String found=null;for(JSONObject e:entities.values()){if(!belongs(e))continue;String id=e.optString("entity_id"),uid=e.optString("unique_id");if(id.startsWith("button.")&&(uid.endsWith("_"+key)||id.endsWith("_"+key))){if(found!=null)return null;found=id;}}return found;}
 boolean available(String id){JSONObject s=states.get(id);return s!=null&&!"unavailable".equals(s.optString("state"));}
 // Guard commands are not independent central-lock commands. Never infer engine operation from ignition alone.
 int engineCommand(){if(!ready||!"on".equals(stateOf("binary_sensor","connection")))return -1;int rpm=VehicleSafety.rpm(stateOf("sensor","rpm"));return rpm<0?-1:rpm>0?3:2;}
 int guardCommand(){if(!ready||!"on".equals(stateOf("binary_sensor","connection")))return -1;String guard=stateOf("binary_sensor","guard");return "on".equals(guard)?1:"off".equals(guard)?0:-1;}
 int dynamicCommand(int group){return group==0?engineCommand():guardCommand();}
 boolean usableCommand(int i){if(a.demo())return demoWaitingKey.isEmpty()&&i>=0&&i<KEYS.length&&ready&&"on".equals(stateOf("binary_sensor","connection"));if(OnlineSettings.direct(p)&&(!tecelFresh()||i<0||i>=KEYS.length||(i<2?guardCommand()!=i:engineCommand()!=i)))return false;if(WidgetCommand.busy(a))return false;if(i<0||i>=KEYS.length||!ready||!"on".equals(stateOf("binary_sensor","connection"))||(pendingAction!=null||requests.containsValue("command")))return false;String id=command(KEYS[i]);return id!=null&&available(id);}
 String dynamicLabel(int group,int index){if(group==0)return index==2?"Автозапуск":index==3?"Остановить":"Двигатель";return index==0?"Закрыть":index==1?"Открыть":"Открыть / закрыть";}
 void chooseUnknown(int group){if(OnlineSettings.direct(p)){a.notice("Нет актуального состояния. Обновите данные автомобиля.");manualUpdate();return;}checkRoute();if(dynamicCommand(group)>=0){a.notice("Состояние изменилось. Выберите действие заново.");queue();return;}ArrayList<Integer> allowed=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();int first=group==0?2:0;for(int i=first;i<first+2;i++)if(usableCommand(i)){allowed.add(i);labels.add(LABELS[i]);}if(allowed.isEmpty()){a.notice("Команды сейчас недоступны");return;}final int session=gen;final String device=selected;new UiDialog(a).setTitle(group==0?"Состояние двигателя неизвестно":"Состояние охраны неизвестно").setMessage("Выберите действие вручную.").setItems(labels.toArray(new String[0]),(d,k)->{if(gen!=session||!device.equals(selected)||dynamicCommand(group)>=0){a.notice("Состояние изменилось. Выберите действие заново.");queue();return;}int i=allowed.get(k);invoke(KEYS[i],LABELS[i],false,group,-1);}).setNegativeButton("Отмена",null).show();}
 void invoke(String key,String label,boolean direct,int group,int expected){if(!LegalScreen.accepted(p)||a.gate==null||a.gate.locked||!a.resumed)return;if(a.demo()){Runnable simulate=()->simulateWaiting(key,label,group,expected);if(direct)simulate.run();else new UiDialog(a).setTitle(label+"?").setMessage("Имитация команды · без обращения к автомобилю").setNegativeButton("Отмена",null).setPositiveButton("Подтвердить",(d,k)->simulate.run()).show();return;}if(WidgetCommand.busy(a)){a.notice("Дождитесь обновления после команды виджета");return;}checkRoute();String id=command(key);if(OnlineSettings.direct(p)&&!usableCommand(expected)||!ready||!"on".equals(stateOf("binary_sensor","connection"))||id==null||!available(id)||(pendingAction!=null||requests.containsValue("command"))||dynamicCommand(group)!=expected){a.notice("Состояние изменилось или команда недоступна");queue();return;}
  final int session=gen;final String device=selected;
  Runnable sendNow=()->{
   if(!LegalScreen.accepted(p)||a.gate==null||a.gate.locked||!a.resumed)return;checkRoute();if(OnlineSettings.direct(p)&&!usableCommand(expected)||session!=gen||!device.equals(selected)||!ready||!"on".equals(stateOf("binary_sensor","connection"))||!id.equals(command(key))||!available(id)||(pendingAction!=null||requests.containsValue("command"))||dynamicCommand(group)!=expected){a.notice("Состояние изменилось. Выберите действие заново.");queue();return;}
   try{if(WidgetCommand.busy(a)){a.notice("Дождитесь обновления после команды виджета");return;}beginAction(key);if(OnlineSettings.direct(p)){if(tecel==null)throw new IllegalStateException();pendingAction.request=tecel.command(device,key);}else{pendingAction.request=seq+1;req("call_service","command","domain","button","service","press","target",obj("entity_id",id));startBurst();}queue();}catch(Exception e){clearAction();failed("Связь прервана · результат команды неизвестен");}
  };
  if(direct)sendNow.run();else new UiDialog(a).setTitle(label+"?").setMessage(display(selected)+" · "+OnlineSettings.name(p)+("autolaunch_on".equals(key)?"\nНе запускайте двигатель в закрытом помещении.":"")).setNegativeButton("Отмена",null).setPositiveButton("Отправить",(d,w)->sendNow.run()).show();
 }
 void widgetCommand(String action){int desired;switch(action){case "open":desired=1;break;case "close":desired=0;break;case "start":desired=2;break;case "stop":desired=3;break;default:return;}int group=desired>=2?0:1,current=dynamicCommand(group);if(current!=desired||!usableCommand(desired)){if(current>=0&&current!=desired)a.notice(group==0?"Двигатель уже в нужном состоянии":"Охрана уже в нужном состоянии");else a.notice("Команда виджета недоступна: проверьте состояние автомобиля");return;}invoke(KEYS[desired],LABELS[desired],false,group,desired);}
 void queue(){if(attached&&!queued){queued=true;ui.postDelayed(redraw,300);}}
 int rank(JSONObject e){String id=e.optString("unique_id").toLowerCase(Locale.ROOT);String[] keys={"guard","engine","battery","fuel","temperature","gsm","door","gps"};for(int i=0;i<keys.length;i++)if(id.contains(keys[i]))return i;return 99;}
 String label(JSONObject e,JSONObject s){JSONObject at=s==null?null:s.optJSONObject("attributes");String id=e.optString("entity_id"),n=e.optString("name","");if(!valid(n))n=e.optString("original_name","");if(!valid(n))n=at==null?id:at.optString("friendly_name",id);return valid(n)?n:id;}
 String exactSensor(String key){String found="";for(JSONObject e:entities.values()){if(!belongs(e))continue;String[] m=metric(e);if(m==null||!"sensor".equals(m[3])||!key.equals(m[0]))continue;if(!found.isEmpty())return "";found=e.optString("entity_id");}return found;}
 String sensorUnit(String key){JSONObject s=states.get(exactSensor(key));JSONObject at=s==null?null:s.optJSONObject("attributes");return at==null?"":at.optString("unit_of_measurement","");}
 // User-chosen read-only metric slots; separate layout per source/vehicle and demo.
 static final String[] CAR_DEFAULTS={"battery_voltage","rpm","speed","temperature"};
 // Exactly six default slots. Outside temperature and speed are alternatives, never extra cards.
 static final String[] HERO_DEFAULTS={"battery_voltage","fuel_level","odometer","temperature","gsm_level","engine_temperature"};
 static final String[] HERO_ALTERNATES={"outside_temperature","speed"};
 static final int HERO_COUNT=6;
 MetricHold carMetricHold,heroMetricHold;String heroLayoutKey="";
 final ArrayList<LinearLayout> heroCards=new ArrayList<>();final ArrayList<ImageView> heroIcons=new ArrayList<>();final ArrayList<TextView> heroValues=new ArrayList<>(),heroLabels=new ArrayList<>();
 TextView heroAge;
 final DashboardSnapshot snapshot=new DashboardSnapshot();
 void syncDisplay(){snapshot.sync(this);}
 boolean hasDisplayCache(){snapshot.load(this);return !snapshot.values.isEmpty();}
 Collection<JSONObject> displayEntities(){snapshot.load(this);return ready||a.demo()?entities.values():snapshot.entities.isEmpty()?entities.values():snapshot.entities.values();}
 JSONObject displayState(String id){JSONObject s=states.get(id);if((ready||a.demo())&&s!=null&&valid(s.optString("state","")))return s;snapshot.load(this);JSONObject saved=snapshot.values.get(id);return saved!=null?saved:s;}
 boolean displayStale(String id){JSONObject s=states.get(id);if(metricStale()||s==null||!valid(s.optString("state","")))return true;if(!a.demo()&&OnlineSettings.direct(p)){JSONObject e=entities.get(id);String[] m=e==null?null:metric(e);if(m!=null&&(VehicleSafety.critical(m[0])||"odometer".equals(m[0])))return !fieldFresh(m[0]);}return false;}
 String displayValue(String domain,String key){String found=null;for(JSONObject e:displayEntities()){String[] m=metric(e);if(belongs(e)&&m!=null&&domain.equals(m[3])&&key.equals(m[0])){if(found!=null)return "";JSONObject s=displayState(e.optString("entity_id"));if(s!=null)found=s.optString("state","");}}return found==null?"":found;}
 String metricScope(){return (a.demo()?"demo":OnlineSettings.direct(p)?"tecel":"ha")+":"+selected+":";}
 String slotPref(boolean car,int i){return "metric_slot:"+metricScope()+(car?"car:":"hero:")+i;}
 String[] metricSpec(String key){for(String[] m:METRICS)if(key.equals(m[0]))return m;return null;}
 JSONObject slotEntity(String key){JSONObject found=null;for(JSONObject e:displayEntities()){String[] m=metric(e);if(!belongs(e)||m==null||!key.equals(m[0])||hiddenMetric(e))continue;if(found!=null)return null;found=e;}return found;}
 boolean slotAllowed(String[] m){return m!=null&&Integer.parseInt(m[2])<=5&&(Integer.parseInt(m[2])!=3||Arrays.asList("gps","satellites","latitude","longitude").contains(m[0]));}
 ArrayList<String> slotOptions(){ArrayList<String> out=new ArrayList<>();for(String[] m:METRICS)if(slotAllowed(m)&&slotEntity(m[0])!=null)out.add(m[0]);return out;}
 String[] heroDefaults(){if(a.demo())return HERO_DEFAULTS.clone();String[] keys=new String[HERO_COUNT];ArrayList<String> order=new ArrayList<>();for(String k:HERO_DEFAULTS)if(slotEntity(k)!=null)order.add(k);for(String k:HERO_ALTERNATES)if(slotEntity(k)!=null)order.add(k);for(String k:HERO_DEFAULTS)if(!order.contains(k))order.add(k);for(int i=0;i<HERO_COUNT;i++)keys[i]=order.get(i);return keys;}
 String slotKey(boolean car,int i){String key=p.getString(slotPref(car,i),(car?CAR_DEFAULTS:heroDefaults())[i]);return slotAllowed(metricSpec(key))?key:(car?CAR_DEFAULTS:heroDefaults())[i];}
 String slotLabel(String key,boolean compact){if(compact){switch(key){case "battery_voltage":return "АКБ";case "rpm":return "Обороты";case "temperature":return "Салон";case "engine_temperature":return "Двигатель";case "outside_temperature":return "Улица";case "gsm_level":return "GSM";case "fuel_level":return "Топливо";case "odometer":return "Пробег";case "gps":return "GPS";case "central_lock":return "Замок";}}String[] m=metricSpec(key);return m==null?"Датчик":m[1];}
 boolean metricStale(){return !ready||!"on".equals(stateOf("binary_sensor","connection"))||(OnlineSettings.direct(p)&&!tecelFresh());}
 String slotValue(String key,boolean compact){String[] m=metricSpec(key);JSONObject e=slotEntity(key),s=e==null?null:displayState(e.optString("entity_id"));if(s==null||!valid(s.optString("state","")))return "—";if("odometer".equals(key)){JSONObject at=s.optJSONObject("attributes");String u=at==null?"":at.optString("unit_of_measurement","");java.math.BigDecimal km=ServicePolicy.odometer(s.optString("state",""),u,e!=null&&"prizrak".equals(e.optString("platform"))&&e.optString("unique_id").matches("prizrak_.+_odometer"));if(km!=null)return ServiceScreen.km(km)+" км";}
  if(compact&&"sensor".equals(m[3])){int index="battery_voltage".equals(key)?0:Arrays.asList("rpm","speed","temperature","outside_temperature","engine_temperature","fuel_level","odometer","gsm_level","satellites").contains(key)?1:-1;if(index>=0){String formatted=VehicleWidgets.formatMetric(s.optString("state",""),s.optJSONObject("attributes")==null?"":s.optJSONObject("attributes").optString("unit_of_measurement",""),index);if(!formatted.isEmpty())return formatted;}}
  return metricValue(s,m);
 }
 void pickSlot(boolean car,int index){if(!attached||!a.resumed||a.gate==null||a.gate.locked||!"cloud".equals(a.page)||index<0||index>=(car?CAR_DEFAULTS.length:HERO_COUNT))return;ArrayList<String> keys=slotOptions();if(keys.isEmpty()&&!p.contains(slotPref(car,index))){a.notice("Дождитесь списка датчиков автомобиля");return;}String scope=metricScope(),pref=slotPref(car,index),current=slotKey(car,index);ArrayList<String> labels=new ArrayList<>();for(String key:keys)labels.add((key.equals(current)?"✓  ":"")+slotLabel(key,false)+" · "+slotValue(key,false));labels.add("По умолчанию");
  new UiDialog(a).setTitle("Выберите датчик").setItems(labels.toArray(new String[0]),(dialog,k)->{if(!attached||!a.resumed||a.gate.locked||!scope.equals(metricScope()))return;if(k==keys.size())p.edit().remove(pref).apply();else if(slotEntity(keys.get(k))!=null)p.edit().putString(pref,keys.get(k)).apply();else return;render();}).setNegativeButton("Отмена",null).show();
 }
 void pickCarSlot(){String[] names=new String[4];for(int i=0;i<4;i++)names[i]=slotLabel(slotKey(true,i),false);new UiDialog(a).setTitle("Показатель автомобиля").setItems(names,(d,i)->pickSlot(true,i)).setNegativeButton("Отмена",null).show();}
 void renderCarMetrics(){String[] values=new String[4],labels=new String[4];int[] icons=new int[4];boolean[] muted=new boolean[4];for(int i=0;i<4;i++){String key=slotKey(true,i);values[i]=slotValue(key,true);labels[i]=slotLabel(key,true);icons[i]=metricIcon(metricSpec(key));JSONObject e=slotEntity(key);muted[i]="—".equals(values[i])||e==null||displayStale(e.optString("entity_id"));}diagram.customMetrics(values,labels,icons,muted);}
 void cancelMetricHolds(){if(carMetricHold!=null)carMetricHold.cancel();if(heroMetricHold!=null)heroMetricHold.cancel();}

 String stateOf(String domain,String key){
  if(!a.demo()&&OnlineSettings.direct(p)&&VehicleSafety.critical(key)&&!fieldFresh(key))return "unknown";
  String found=null;for(JSONObject e:entities.values()){if(!belongs(e))continue;String id=e.optString("entity_id"),uid=e.optString("unique_id");if(!id.startsWith(domain+"."))continue;
   if(uid.endsWith("_"+key)||id.endsWith("_"+key)){JSONObject s=states.get(id);if(s==null)continue;if(found!=null)return "";found=s.optString("state","");}}
  return found==null?"":found;
 }
 void publishWidget(){if(a.demo()||!ready||selected.isEmpty()||last<=0)return;String[] values=new String[VehicleWidgets.KEYS.length];Map<String,String> ids=new HashMap<>();for(int i=0;i<values.length;i++){String key=VehicleWidgets.KEYS[i],domain=i==8||i>=10?"sensor":"binary_sensor";if("sensor".equals(domain)){String entity=exactSensor(key);JSONObject s=states.get(entity);values[i]=OnlineSettings.direct(p)&&VehicleSafety.critical(key)?stateOf(domain,key):s==null?"":s.optString("state","");if(!entity.isEmpty())ids.put(key,entity);continue;}values[i]=stateOf(domain,key);String found=null;for(JSONObject e:entities.values()){if(!belongs(e))continue;String id=e.optString("entity_id"),uid=e.optString("unique_id");if(id.startsWith(domain+".")&&(uid.endsWith("_"+key)||id.endsWith("_"+key))){if(found!=null){found="";break;}found=id;}}if(found!=null&&!found.isEmpty())ids.put(key,found);}SharedPreferences.Editor widgetCommands=a.getSharedPreferences(VehicleWidgets.CACHE,0).edit();for(String metric:new String[]{"battery_voltage","rpm","speed","temperature"})widgetCommands.putString("unit_"+metric,sensorUnit(metric));for(String key:KEYS){String id=command(key);widgetCommands.putString("cmd_"+key,id==null?"":id);}widgetCommands.apply();VehicleWidgets.publish(a,selected,values,!"on".equals(values[9])||OnlineSettings.direct(p)&&!tecelFresh(),last,ids,OnlineSettings.direct(p)?criticalTimes():null);}
 void renderVehicleStatus(){
  if(diagram==null)return;int neutral=MainActivity.MUTED,good=MainActivity.ACCENT,amber=MainActivity.WARN;
  String conn=stateOf("binary_sensor","connection"),lock=displayValue("binary_sensor","central_lock"),guard=displayValue("binary_sensor","guard"),ignition=displayValue("binary_sensor","ignition"),rpm=displayValue("sensor","rpm");
  boolean stale=!ready||!"on".equals(conn)||(OnlineSettings.direct(p)&&(!tecelFresh()||!fieldFresh("guard")||!fieldFresh("rpm")));stale|=(!lock.isEmpty()&&!lock.equals(stateOf("binary_sensor","central_lock")))||(!guard.isEmpty()&&!guard.equals(stateOf("binary_sensor","guard")))||(!rpm.isEmpty()&&!rpm.equals(stateOf("sensor","rpm")));String[] doors=new String[6];String[] keys={"driver_door","front_pass_door","rear_left_door","rear_right_door","hood","trunk"};String[] labels={"водительская","передняя правая","задняя левая","задняя правая","капот","багажник"};ArrayList<String> open=new ArrayList<>();int known=0;for(int i=0;i<keys.length;i++){doors[i]=displayValue("binary_sensor",keys[i]);if(!doors[i].isEmpty()&&!doors[i].equals(stateOf("binary_sensor",keys[i])))stale=true;if("on".equals(doors[i])){open.add(labels[i]);known++;}else if("off".equals(doors[i]))known++;}
  String engine="";int engineState=-1;try{double rev=Double.parseDouble(rpm);if(!Double.isNaN(rev)&&!Double.isInfinite(rev)&&rev>=0){engineState=rev>0?1:0;engine=rev>0?"Заведён":"Заглушён";}}catch(NumberFormatException ignored){}
  if(engineState<0){if("on".equals(ignition)){engineState=2;engine="Зажигание вкл.";}else if("off".equals(ignition)){engineState=3;engine="Зажигание выкл.";}}
  diagram.update(doors,stale,lock,guard,engineState,engine);renderCarMetrics();
  String summary=open.isEmpty()?(known==6?"Все двери, капот и багажник закрыты":known==0?"":"Открытых среди известных нет · "+known+"/6"):"Открыто: "+android.text.TextUtils.join(", ",open)+(known<6?" · данные неполные":"");
  doorSummary.setText(stale?"Последние показания":summary);doorSummary.setVisibility(stale||!summary.isEmpty()?View.VISIBLE:View.GONE);doorSummary.setTextColor(stale?neutral:open.isEmpty()?(known==6?good:neutral):amber);
 }
 void render(){
  if(!attached||data==null||actions==null)return;syncDisplay();serviceOdometer();if(history!=null&&!history.valid())closeHistory();if(serviceScreen!=null&&!serviceScreen.valid()){serviceScreen.close();serviceScreen=null;}String alias=a.demo()?"":p.getString(OnlineSettings.direct(p)?"tecel_name":"cloud_name","");name.setText(alias.isEmpty()?display(selected):alias);
  String connection=stateOf("binary_sensor","connection");String carLink="on".equals(connection)?"Автомобиль на связи":"off".equals(connection)?"Автомобиль не на связи":"";
  long shownTime=last>0?last:snapshot.time;String time=shownTime>0?new java.text.SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date(shownTime)):"";String link=ready?((OnlineSettings.direct(p)&&(!tecelFresh()||cars().isEmpty()))?message:"on".equals(connection)?"На связи":"off".equals(connection)?"Авто офлайн":"Связь не подтверждена"):message;
  status.setText(a.demo()?"Деморежим · имитация данных":link+(time.isEmpty()?"":" · "+(OnlineSettings.direct(p)?"Tecel ":"HA ")+time)+(ready?(OnlineSettings.direct(p)?" · экспериментально":backupRoute?" · Wi-Fi / резерв":" · основной"):"")+(SystemClock.elapsedRealtime()<burstUntil?" · ↻":""));int statusTone=ready&&"on".equals(connection)&&(!OnlineSettings.direct(p)||tecelFresh())?MainActivity.ACCENT:MainActivity.MUTED;status.setTextColor(statusTone);status.setBackground(a.panel(AppPalette.statusSurface(MainActivity.BG,statusTone),DesignTokens.CARD));status.setPadding(a.dp(8),a.dp(4),a.dp(8),a.dp(4));
  boolean direct=OnlineSettings.direct(p)&&!a.demo();boolean connecting=active&&!blocked&&(ws!=null||tecel!=null);boolean initialData=direct&&!selected.isEmpty()&&!tecelSeen.containsKey(selected);int dotColor=LinkStatus.color(ready,connecting,initialData,!direct||tecelFresh(),connection);
  GradientDrawable dot=new GradientDrawable();dot.setShape(GradientDrawable.OVAL);dot.setColor(dotColor);dot.setBounds(0,0,a.dp(8),a.dp(8));status.setCompoundDrawables(dot,null,null,null);status.setCompoundDrawablePadding(a.dp(6));status.setContentDescription(LinkStatus.label(dotColor)+" · "+status.getText());

  renderVehicleStatus();
  String waiting=waitingKey();int waitingGroup=waiting.isEmpty()?-1:commandGroup(waiting);
  StringBuilder signature=new StringBuilder(selected).append("|").append(ready).append("|").append(waiting).append("|").append(requests.containsValue("command")).append("|").append(completionAt).append("|").append(p.getBoolean("hold_to_send",true)).append("|").append(cars().toString());
  final int engineAction=engineCommand(),guardAction=guardCommand();signature.append("|").append(WidgetCommand.busy(a)).append("|").append(engineAction).append("|").append(guardAction).append("|").append(stateOf("binary_sensor","central_lock")).append("|").append(stateOf("binary_sensor","connection"));
  for(String key:KEYS){String id=command(key);signature.append("|").append(id).append(":").append(id!=null&&available(id));}
  boolean rebuild=!signature.toString().equals(actionSignature);if(rebuild){actionSignature=signature.toString();actions.removeAllViews();ArrayList<String> ids=cars();if(ids.size()>1){Button choose=a.button("Выбрать автомобиль",false);actions.addView(choose);choose.setOnClickListener(v->{String[] names=new String[ids.size()];for(int i=0;i<names.length;i++)names[i]=display(ids.get(i));new UiDialog(a).setTitle("Автомобиль").setItems(names,(d,k)->{closeHistory();if(serviceScreen!=null){serviceScreen.close();serviceScreen=null;}if(serviceBanner!=null)serviceBanner.hide();clearAction();resetWaitingVisual();selected=ids.get(k);displayedMetrics.clear();p.edit().putString("cloud_device",selected).apply();if(OnlineSettings.direct(p)){Long at=tecelSeen.get(selected);last=at==null?0:VehicleSafety.wallTime(at,SystemClock.elapsedRealtime(),System.currentTimeMillis());}VehicleWidgets.clear(a);render();}).show();});}
  boolean hold=p.getBoolean("hold_to_send",true);LinearLayout row=new LinearLayout(a);row.setBaselineAligned(false);actions.addView(row);
  for(int n=0;n<2;n++){final int group=n;final int k=n==0?engineAction:guardAction;final int fallback=n==0?2:0;Button b=a.tile(k>=0?k:fallback);b.setText(dynamicLabel(group,k));b.setContentDescription(k>=0?LABELS[k]:(group==0?"Выбрать действие двигателя":"Выбрать открытие или закрытие"));boolean enabled=k>=0?usableCommand(k):(usableCommand(fallback)||usableCommand(fallback+1));b.setEnabled(enabled);b.setAlpha(enabled?1f:.45f);
   android.graphics.drawable.Drawable icon=b.getCompoundDrawables()[1];if(icon!=null)icon.setTint(k<0?MainActivity.MUTED:MainActivity.ACCENT);if(enabled&&k>=0){int tone=MainActivity.ACCENT;android.graphics.drawable.GradientDrawable surface=a.panel(DesignTokens.tint(MainActivity.PANEL,tone,12),DesignTokens.BUTTON);surface.setStroke(a.dp(1),DesignTokens.tint(MainActivity.BORDER,tone,30));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(a.ripple()),surface,null));}
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(a.dp(DesignTokens.CARD_MARGIN),a.dp(DesignTokens.CARD_MARGIN),a.dp(DesignTokens.CARD_MARGIN),a.dp(DesignTokens.CARD_MARGIN));row.addView(b,lp);int previous=n==0?animatedEngine:animatedGuard;if((startup==null||startup.disposed)&&previous>=0&&k>=0&&previous!=k&&enabled&&(n!=completionGroup||SystemClock.uptimeMillis()-completionAt>=HoldButton.COMPLETION_MS))MotionUi.state(b);if(n==0)animatedEngine=k;else animatedGuard=k;
   HoldButton tile=(HoldButton)b;if(k<0)tile.configure(false,()->chooseUnknown(group),()->{});else tile.configure(hold,()->invoke(KEYS[k],LABELS[k],false,group,k),()->invoke(KEYS[k],LABELS[k],true,group,k));
   if(group==waitingGroup){tile.setEnabled(false);tile.setAlpha(1f);tile.setText(waitingLabel(waiting));tile.setTextColor(MainActivity.ACCENT);tile.setContentDescription(waitingLabel(waiting)+" Ожидаем изменения состояния автомобиля");GradientDrawable surface=a.panel(DesignTokens.tint(MainActivity.PANEL,MainActivity.ACCENT,12),DesignTokens.BUTTON);surface.setStroke(a.dp(1),MainActivity.ACCENT);tile.setBackground(surface);tile.showCommandWaiting(waitingSince>0?waitingSince:SystemClock.uptimeMillis());}
   else if(waitingGroup<0&&group==completionGroup)tile.showCommandCompletion(completionAt);
  }
  actions.addView(a.text(waitingGroup>=0?"Ожидаем изменения состояния автомобиля…":hold?"Касание — подтверждение · удержание 1 с — отправка":"Касание — подтверждение команды",12,MainActivity.MUTED));actions.addView(a.text("Не запускайте двигатель в закрытом помещении.",12,MainActivity.MUTED));if(a.demo())DemoSession.controls(a,actions);}
  if(data.getVisibility()==View.VISIBLE)renderDashboard();renderHeroMetrics();if(startup!=null)startup.rendered();publishWidget();a.consumeWidgetAction();if(a.serviceButton!=null)a.serviceButton.setVisibility(selected.isEmpty()?View.GONE:View.VISIBLE);if(serviceBanner!=null)serviceBanner.refresh();
 }
 static final String[][] METRICS={
 {"battery_voltage","Аккумулятор","0","sensor"},{"fuel_level","Топливо","0","sensor"},{"odometer","Пробег","0","sensor"},{"speed","Скорость","0","sensor"},{"rpm","Обороты","0","sensor"},
 {"temperature","Температура салона","1","sensor"},{"outside_temperature","Температура снаружи","1","sensor"},{"engine_temperature","Температура двигателя","1","sensor"},
 {"gsm_level","Уровень сигнала GSM","2","sensor"},{"sim_vendor","Оператор SIM","2","sensor"},{"sim_balance","Баланс SIM","2","sensor"},{"sim_1_vendor","Оператор SIM 1","2","sensor"},{"sim_2_vendor","Оператор SIM 2","2","sensor"},{"sim_1_balance","Баланс SIM 1","2","sensor"},{"sim_2_balance","Баланс SIM 2","2","sensor"},
 {"gps","Координаты GPS","3","binary_sensor"},{"satellites","Спутники","3","sensor"},{"gnss_speed","Скорость GPS","3","sensor"},{"altitude","Высота","3","sensor"},{"azimuth","Азимут","3","sensor"},
 {"driver_door","Дверь водителя","4","binary_sensor"},{"front_pass_door","Передняя правая","4","binary_sensor"},{"rear_left_door","Задняя левая","4","binary_sensor"},{"rear_right_door","Задняя правая","4","binary_sensor"},{"hood","Капот","4","binary_sensor"},{"trunk","Багажник","4","binary_sensor"},{"central_lock","Центральный замок","4","binary_sensor"},{"guard","Охрана","4","binary_sensor"},{"alarm","Тревога","4","binary_sensor"},{"ignition","Зажигание","4","binary_sensor"},{"parking_brake","Стояночный тормоз","4","binary_sensor"},{"engine_block","Блокировка двигателя","4","binary_sensor"},{"service_mode","Сервисный режим","4","binary_sensor"},{"search","Поиск автомобиля","4","binary_sensor"},
 {"driver_seat_heating","Подогрев водителя","5","sensor"},{"front_pass_seat_heating","Подогрев пассажира","5","sensor"},{"rear_left_seat_heating","Подогрев задний левый","5","sensor"},{"rear_right_seat_heating","Подогрев задний правый","5","sensor"},{"front_window_heating","Обогрев лобового стекла","5","sensor"},{"rear_window_heating","Обогрев заднего стекла","5","sensor"},{"mirror_heating","Обогрев зеркал","5","sensor"},{"wheel_heating","Обогрев руля","5","sensor"},
 {"connection","Связь с автомобилем","6","binary_sensor"},{"last_device_exchange_time","Последний обмен с авто","6","sensor"},{"last_update","Обновление данных","6","sensor"},{"serial_no","Серийный номер","6","sensor"},{"latitude","Широта","3","sensor"},{"longitude","Долгота","3","sensor"}
 };
 String[] metric(JSONObject e){String id=e.optString("entity_id"),uid=e.optString("unique_id");String[] found=null;for(String[] m:METRICS){if(id.startsWith(m[3]+".")&&(uid.endsWith("_"+m[0])||id.endsWith("_"+m[0]))&&(found==null||m[0].length()>found[0].length()))found=m;}return found;}
 boolean valid(String s){return s!=null&&!s.trim().isEmpty()&&!"unknown".equalsIgnoreCase(s)&&!"unavailable".equalsIgnoreCase(s)&&!"null".equalsIgnoreCase(s)&&!"none".equalsIgnoreCase(s);}
 String metricValue(JSONObject s,String[] m){String v=s.optString("state","");if(m!=null&&"binary_sensor".equals(m[3])){
  if(!"on".equals(v)&&!"off".equals(v))return v;boolean on="on".equals(v);String k=m[0];
  if(k.contains("door")||"hood".equals(k)||"trunk".equals(k)||"central_lock".equals(k))return on?"Открыт":"Закрыт";
  if("connection".equals(k))return on?"На связи":"Нет связи";if("gps".equals(k))return on?"Актуальны":"Неактуальны";if("guard".equals(k))return on?"Включена":"Выключена";if("alarm".equals(k))return on?"Тревога":"Нет тревоги";return on?"Вкл.":"Выкл.";
 }JSONObject at=s.optJSONObject("attributes");String u=at==null?"":at.optString("unit_of_measurement","");if(m!=null&&"odometer".equals(m[0])){JSONObject e=entities.get(s.optString("entity_id",""));java.math.BigDecimal km=ServicePolicy.odometer(v,u,e!=null&&"prizrak".equals(e.optString("platform"))&&e.optString("unique_id").matches("prizrak_.+_odometer"));if(km!=null)return ServiceScreen.km(km)+" км";}try{v=new java.math.BigDecimal(v).stripTrailingZeros().toPlainString().replace('.',',');}catch(RuntimeException ignored){}return v+(valid(u)?" "+u:"");}
 int metricIcon(String[] m){if(m==null)return R.drawable.ic_nav_inbox;String k=m[0];if(k.contains("temperature"))return R.drawable.ic_temperature;if(k.contains("heating"))return R.drawable.ic_heat;if(k.equals("battery_voltage"))return R.drawable.ic_battery;if(k.equals("fuel_level"))return R.drawable.ic_fuel;if(k.equals("gsm_level")||k.equals("connection"))return R.drawable.ic_signal;if(k.contains("door")||k.equals("hood")||k.equals("trunk"))return R.drawable.ic_nav_car;if(k.equals("guard")||k.equals("central_lock"))return R.drawable.ic_lock;if(k.equals("rpm")||k.equals("ignition"))return R.drawable.ic_engine;if(k.equals("gps")||k.equals("latitude")||k.equals("longitude"))return R.drawable.ic_map_pin;if(k.equals("satellites"))return R.drawable.ic_satellite;return R.drawable.ic_gauge;}
 final HashMap<String,String> displayedMetrics=new HashMap<>();
 void animateMetric(TextView view,String key,boolean stale){String value=view.getText().toString()+"|"+stale;String before=displayedMetrics.put(key,value);if(before!=null&&!before.equals(value)&&MotionUi.enabled()&&(startup==null||startup.disposed)){view.setAlpha(.65f);view.animate().alpha(1f).setDuration(180).start();}}
 void renderHeroMetrics(){
  if(heroMetrics==null)return;int columns=metricColumns(heroMetrics);String layout=metricScope()+columns;
  // Do not reconstruct touch targets on each incoming telemetry event.
  if(!layout.equals(heroLayoutKey)||heroCards.size()!=HERO_COUNT){
   cancelMetricHolds();heroLayoutKey=layout;heroMetrics.removeAllViews();heroCards.clear();heroIcons.clear();heroValues.clear();heroLabels.clear();LinearLayout row=null;
   for(int i=0;i<HERO_COUNT;i++){final int index=i;if(i%columns==0){row=new LinearLayout(a);row.setBaselineAligned(false);heroMetrics.addView(row);}
    LinearLayout card=a.vertical();card.setBackground(a.panel(MainActivity.BG,DesignTokens.CARD));card.setPadding(a.dp(10),a.dp(6),a.dp(10),a.dp(6));card.setMinimumHeight(a.dp(82));card.setTag(i);
    ImageView im=new ImageView(a);card.addView(im,new LinearLayout.LayoutParams(a.dp(20),a.dp(20)));TextView val=a.text("",21,MainActivity.TEXT);val.setTypeface(null,Typeface.BOLD);val.setMaxLines(2);card.addView(val);TextView label=a.text("",11,MainActivity.MUTED);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(label);
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);int margin=a.dp(DesignTokens.CARD_MARGIN);lp.setMargins(margin,margin,margin,margin);row.addView(card,lp);heroCards.add(card);heroIcons.add(im);heroValues.add(val);heroLabels.add(label);
    card.setOnTouchListener(heroMetricHold);card.setOnLongClickListener(v->{pickSlot(false,index);return true;});
   }
   if(HERO_COUNT%columns!=0)for(int i=HERO_COUNT%columns;i<columns;i++){LinearLayout.LayoutParams filler=new LinearLayout.LayoutParams(0,1,1);int margin=a.dp(DesignTokens.CARD_MARGIN);filler.setMargins(margin,0,margin,0);row.addView(new View(a),filler);}
   heroAge=a.text("Последние показания",12,MainActivity.MUTED);heroMetrics.addView(heroAge);
  }
  boolean stale=metricStale();for(int i=0;i<HERO_COUNT;i++){String key=slotKey(false,i),value=slotValue(key,false),label=slotLabel(key,false);JSONObject source=slotEntity(key);boolean muted=stale||"—".equals(value)||source==null||displayStale(source.optString("entity_id"));ImageView im=heroIcons.get(i);int icon=metricIcon(metricSpec(key));if(!Integer.valueOf(icon).equals(im.getTag())){im.setImageResource(icon);im.setTag(icon);}im.setColorFilter(muted?MainActivity.MUTED:MainActivity.ACCENT);
   TextView val=heroValues.get(i);if(!value.contentEquals(val.getText()))val.setText(value);val.setTextColor(muted?MainActivity.MUTED:MainActivity.TEXT);animateMetric(val,"hero:"+i+":"+key,muted);TextView title=heroLabels.get(i);if(!label.contentEquals(title.getText()))title.setText(label);heroCards.get(i).setContentDescription(label+", "+value+". Удерживайте для выбора датчика");
  }heroAge.setVisibility(stale?View.VISIBLE:View.GONE);
 }
 boolean hiddenMetric(JSONObject e){String id=e.optString("entity_id"),uid=e.optString("unique_id");if(id.startsWith("sensor.")){for(String key:new String[]{"sim_vendor","sim_balance","sim_1_vendor","sim_2_vendor","sim_1_balance","sim_2_balance"})if(uid.endsWith("_"+key)||id.endsWith("_"+key))return true;}return id.startsWith("binary_sensor.")&&(uid.endsWith("_connection")||id.endsWith("_connection"));}
 int metricColumns(View panel){int width=panel.getWidth();if(width<=0&&panel.getParent() instanceof View)width=((View)panel.getParent()).getWidth();if(width<=0)return 2;return width<a.dp(250)?1:width>=a.dp(510)?3:2;}
 double[] mapCoordinates(){JSONObject lat=states.get(exactSensor("latitude")),lon=states.get(exactSensor("longitude"));return lat==null||lon==null?null:VehicleMap.coordinates(lat.optString("state",""),lon.optString("state",""));}
 // Read-only inventory of every registered sensor for the selected vehicle.
 // Preserve the familiar top sections and map; append the restored groups below.
 boolean dashboardSensor(JSONObject e){String id=e.optString("entity_id");String[] m=metric(e);return belongs(e)&&(m==null||!"6".equals(m[2]))&&(id.startsWith("sensor.")||id.startsWith("binary_sensor.")||id.startsWith("device_tracker."));}
 static final String[] DASHBOARD_GROUPS={"Навигация","Безопасность и двери","Комфорт и обогрев","Показатели автомобиля","Температура","Мобильная связь","Дополнительные данные GPS","Другие датчики"};
 int dashboardGroup(String[] m){if(m==null)return 7;switch(Integer.parseInt(m[2])){case 0:return 3;case 1:return 4;case 2:return 5;case 3:return Arrays.asList("gps","satellites","latitude","longitude").contains(m[0])?0:6;case 4:return 1;case 5:return 2;case 6:return -1;default:return 7;}}
 String dashboardValue(JSONObject e,JSONObject s,String[] m){if(s==null||!valid(s.optString("state","")))return "—";String raw=s.optString("state","");
  if(m!=null&&"odometer".equals(m[0])){JSONObject at=s.optJSONObject("attributes");String u=at==null?"":at.optString("unit_of_measurement","");java.math.BigDecimal km=ServicePolicy.odometer(raw,u,"prizrak".equals(e.optString("platform"))&&e.optString("unique_id").matches("prizrak_.+_odometer"));if(km!=null)return ServiceScreen.km(km)+" км";}if(m!=null)return metricValue(s,m);
  String id=e.optString("entity_id");if(id.startsWith("binary_sensor.")){if("on".equals(raw))return "Вкл.";if("off".equals(raw))return "Выкл.";}
  if(id.startsWith("device_tracker.")){if("home".equals(raw))return "Дома";if("not_home".equals(raw))return "Вне дома";}
  return metricValue(s,null);
 }
 String dashboardLayout="";final HashMap<String,TextView> dashboardRows=new HashMap<>(),dashboardLabels=new HashMap<>();final HashMap<String,ImageView> dashboardIcons=new HashMap<>();TextView dashboardAge;Button dashboardMap;
 void renderDashboard(){
  ArrayList<JSONObject> ss=new ArrayList<>();for(JSONObject e:displayEntities())if(dashboardSensor(e))ss.add(e);
  Collections.sort(ss,(x,y)->{String[] mx=metric(x),my=metric(y);int ix=mx==null?999:Arrays.asList(METRICS).indexOf(mx),iy=my==null?999:Arrays.asList(METRICS).indexOf(my);int order=Integer.compare(ix,iy);return order!=0?order:x.optString("entity_id").compareTo(y.optString("entity_id"));});
  boolean stale=metricStale();for(JSONObject e:ss){String id=e.optString("entity_id");if(snapshot.values.containsKey(id)&&displayStale(id)){stale=true;break;}}int columns=metricColumns(data);StringBuilder layout=new StringBuilder(metricScope()).append(columns).append("|").append(mapCoordinates()!=null).append("|").append(HistoryScreen.sensorAllowed(this));for(JSONObject e:ss)layout.append("|").append(e.optString("entity_id"));
  if(layout.toString().equals(dashboardLayout)&&!ss.isEmpty()&&dashboardAge!=null){dashboardAge.setVisibility(stale?View.VISIBLE:View.GONE);for(JSONObject e:ss){String id=e.optString("entity_id");TextView val=dashboardRows.get(id);if(val==null)continue;String[] m=metric(e);JSONObject s=displayState(id);String value=dashboardValue(e,s,m);boolean muted=displayStale(id)||"—".equals(value);if(!value.contentEquals(val.getText()))val.setText(value);val.setTextColor(muted?MainActivity.MUTED:MainActivity.TEXT);dashboardIcons.get(id).setColorFilter(muted?MainActivity.MUTED:MainActivity.ACCENT);TextView title=dashboardLabels.get(id);String label=m==null?label(e,s):m[1];if(!label.contentEquals(title.getText()))title.setText(label);animateMetric(val,"all:"+id,muted);}return;}
  dashboardLayout=layout.toString();data.removeAllViews();dashboardRows.clear();dashboardLabels.clear();dashboardIcons.clear();dashboardAge=a.text("Последние показания · актуальность не подтверждена",13,MainActivity.MUTED);data.addView(dashboardAge);dashboardAge.setVisibility(stale&&!ss.isEmpty()?View.VISIBLE:View.GONE);
  int visible=0;int cardMargin=a.dp(DesignTokens.CARD_MARGIN);for(int group=0;group<DASHBOARD_GROUPS.length;group++){int n=0;LinearLayout row=null;
   for(JSONObject e:ss){String[] m=metric(e);if(dashboardGroup(m)!=group)continue;
    String id=e.optString("entity_id");JSONObject s=displayState(id);String value=dashboardValue(e,s,m);boolean muted=displayStale(id)||"—".equals(value);
    if(n==0){TextView heading=a.text(DASHBOARD_GROUPS[group],17,MainActivity.ACCENT);heading.setPadding(a.dp(4),a.dp(6),0,a.dp(2));data.addView(heading);}
    if(n%columns==0){row=new LinearLayout(a);row.setBaselineAligned(false);data.addView(row);}LinearLayout card=a.vertical();GradientDrawable bg=new GradientDrawable();bg.setColor(MainActivity.PANEL);bg.setCornerRadius(a.dp(DesignTokens.CARD));card.setBackground(bg);card.setPadding(a.dp(9),a.dp(5),a.dp(9),a.dp(5));card.setMinimumHeight(a.dp(70));
    ImageView im=new ImageView(a);im.setImageResource(metricIcon(m));im.setColorFilter(muted?MainActivity.MUTED:MainActivity.ACCENT);card.addView(im,new LinearLayout.LayoutParams(a.dp(18),a.dp(18)));TextView val=a.text(value,19,muted?MainActivity.MUTED:MainActivity.TEXT);val.setTypeface(null,Typeface.BOLD);card.addView(val);animateMetric(val,"all:"+id,muted);TextView title=a.text(m==null?label(e,s):m[1],12,MainActivity.MUTED);card.addView(title);dashboardRows.put(id,val);dashboardLabels.put(id,title);dashboardIcons.put(id,im);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(cardMargin,cardMargin,cardMargin,cardMargin);row.addView(card,lp);if(HistoryScreen.sensorAllowed(this))card.setOnClickListener(v->HistoryScreen.sensor(this,id));n++;
   }if(n%columns!=0)for(int i=n%columns;i<columns;i++){LinearLayout.LayoutParams filler=new LinearLayout.LayoutParams(0,1,1);int margin=a.dp(DesignTokens.CARD_MARGIN);filler.setMargins(margin,0,margin,0);row.addView(new View(a),filler);}
   visible+=n;if(group==0&&n>0){Button map=DashboardButtons.map(a,mapCoordinates()!=null);LinearLayout.LayoutParams mapParams=new LinearLayout.LayoutParams(-1,-2);mapParams.setMargins(cardMargin,cardMargin,cardMargin,cardMargin);data.addView(map,mapParams);map.setOnClickListener(v->{double[] coordinates=mapCoordinates();if(coordinates!=null){if(a.demo())DemoSession.map(a);else VehicleMap.open(a,coordinates);}});}
  }
  if(visible==0)data.addView(a.text(ready?"Нет доступных параметров":"Ожидание параметров автомобиля…",14,MainActivity.MUTED));
 }
}
