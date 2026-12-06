package ru.prizrak.sms;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.view.View;
import android.widget.*;
import androidx.core.content.FileProvider;
import androidx.work.*;
import androidx.annotation.NonNull;
import java.io.*;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** Public release reader. No HA or GitHub credentials are sent. */
public final class AppUpdates extends Worker {
 static final String API="https://api.github.com/repos/kirik2606/Prizrak-SMS/releases/latest";
 static final String PREFIX="https://github.com/kirik2606/Prizrak-SMS/releases/download/";
 static final String CERT="0dc7a026cbf77b4f229e4c8c3eb811d2df7fc4e97e7e809f413b1baf6186d3ef";
 static final String DAILY="prizrak-update-daily",MANUAL="prizrak-update-manual",CHANNEL="app_updates";
 static final int NOTICE=9401;static final long LIMIT=100L*1024*1024;
 static final OkHttpClient HTTP=new OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(25,TimeUnit.SECONDS).callTimeout(3,TimeUnit.MINUTES).followRedirects(false).followSslRedirects(false).build();
 static final Object LOCK=new Object();
 public AppUpdates(@NonNull Context c,@NonNull WorkerParameters p){super(c,p);}
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("app_updates",0);}
 static PackageInfo installed(Context c)throws Exception{return c.getPackageManager().getPackageInfo(c.getPackageName(),0);}
 static long code(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
 static String version(Context c){try{return installed(c).versionName;}catch(Exception e){return "—";}}
 static File folder(Context c){return new File(c.getFilesDir(),"updates");}
 static File apk(Context c){return new File(folder(c),"release.apk");}
 static boolean auto(Context c){return prefs(c).getBoolean("auto_check",true);}
 static boolean download(Context c){return prefs(c).getBoolean("auto_download",true);}
 static void schedule(Context c){WorkManager wm=WorkManager.getInstance(c);if(!auto(c)){wm.cancelUniqueWork(DAILY);return;}Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();wm.enqueueUniquePeriodicWork(DAILY,ExistingPeriodicWorkPolicy.KEEP,new PeriodicWorkRequest.Builder(AppUpdates.class,24,TimeUnit.HOURS).setConstraints(constraints).build());}
 static void check(Context c,boolean forceDownload){WorkManager.getInstance(c).enqueueUniqueWork(MANUAL,ExistingWorkPolicy.KEEP,new OneTimeWorkRequest.Builder(AppUpdates.class).setInputData(new Data.Builder().putBoolean("manual",true).putBoolean("download",forceDownload).build()).build());}
 static int compare(String a,String b){if(a==null||b==null||!a.matches("[0-9]{1,6}(\\.[0-9]{1,6}){1,3}")||!b.matches("[0-9]{1,6}(\\.[0-9]{1,6}){1,3}"))return 0;String[] aa=a.split("\\."),bb=b.split("\\.");for(int i=0;i<Math.max(aa.length,bb.length);i++){int x=i<aa.length?Integer.parseInt(aa[i]):0,y=i<bb.length?Integer.parseInt(bb[i]):0;if(x!=y)return Integer.compare(x,y);}return 0;}
 static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(java.util.Locale.US,"%02x",x&255));return s.toString();}
 static boolean signed(PackageInfo p)throws Exception{if(p==null)return false;Signature[] signers;if(Build.VERSION.SDK_INT>=28){if(p.signingInfo==null)return false;signers=p.signingInfo.getApkContentsSigners();}else signers=p.signatures;if(signers==null||signers.length!=1)return false;return CERT.equals(hex(MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray())));}
 static boolean verified(Context c,File f,String expected){try{if(!f.isFile()||f.length()<=0||f.length()>LIMIT)return false;int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;PackageInfo p=c.getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(),flags);PackageInfo own=c.getPackageManager().getPackageInfo(c.getPackageName(),flags);return p!=null&&c.getPackageName().equals(p.packageName)&&expected.equals(p.versionName)&&code(p)>code(own)&&signed(p)&&signed(own);}catch(Exception e){return false;}}
 static String ready(Context c){String v=prefs(c).getString("ready_version","");return compare(v,version(c))>0&&verified(c,apk(c),v)?v:"";}
 static boolean allowed(HttpUrl u){if(u==null||!u.isHttps()||u.port()!=443||!u.username().isEmpty()||!u.password().isEmpty())return false;String h=u.host();return "github.com".equals(h)||"release-assets.githubusercontent.com".equals(h)||"objects.githubusercontent.com".equals(h)||"github-releases.githubusercontent.com".equals(h);}
 static void fetchApk(Context c,String url,String v,String digest)throws Exception{
  File dir=folder(c);if(!dir.exists()&&!dir.mkdirs())throw new IOException();File temp=new File(dir,"download-part.apk");temp.delete();
  HttpUrl next=HttpUrl.parse(url);try{for(int hops=0;hops<6;hops++){if(!allowed(next))throw new IOException("redirect");try(Response response=HTTP.newCall(new Request.Builder().url(next).header("User-Agent","Prizrak-HA").build()).execute()){
   if(response.isRedirect()){String location=response.header("Location");next=location==null?null:next.resolve(location);continue;}
   if(!response.isSuccessful()||response.body()==null)throw new IOException("download");long expected=response.body().contentLength();if(expected>LIMIT)throw new IOException("size");
   MessageDigest hash=MessageDigest.getInstance("SHA-256");long n=0;try(InputStream in=response.body().byteStream();FileOutputStream out=new FileOutputStream(temp)){byte[] buf=new byte[32768];int len;while((len=in.read(buf))!=-1){n+=len;if(n>LIMIT)throw new IOException("size");hash.update(buf,0,len);out.write(buf,0,len);}out.getFD().sync();}
   if(expected>=0&&n!=expected)throw new IOException("incomplete");if(digest!=null&&!digest.isEmpty()&&!digest.equalsIgnoreCase("sha256:"+hex(hash.digest())))throw new SecurityException("digest");
   if(!verified(c,temp,v))throw new SecurityException("signature");File dest=apk(c);if(dest.exists()&&!dest.delete())throw new IOException("replace");if(!temp.renameTo(dest))throw new IOException("rename");prefs(c).edit().putString("ready_version",v).apply();return;
  }}throw new IOException("redirect limit");}finally{temp.delete();}
 }
 static void notifyReady(Context c,String v){if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(nm==null)return;if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Обновления Prizrak HA",NotificationManager.IMPORTANCE_DEFAULT));Intent open=new Intent(c,MainActivity.class).setAction("ru.prizrak.sms.OPEN_UPDATES").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);PendingIntent pi=PendingIntent.getActivity(c,NOTICE,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CHANNEL):new Notification.Builder(c);nm.notify(NOTICE,b.setSmallIcon(R.drawable.ic_nav_settings).setContentTitle("Prizrak HA "+v).setContentText("Обновление готово. Нажмите для установки.").setContentIntent(pi).setAutoCancel(true).build());}
 static void cleanup(Context c){synchronized(LOCK){String v=prefs(c).getString("ready_version","");if(!v.isEmpty()&&compare(v,version(c))<=0){apk(c).delete();prefs(c).edit().remove("ready_version").apply();}}}
 static void install(MainActivity a){String v=ready(a);if(v.isEmpty()){a.notice("Нет проверенного APK. Проверьте обновления.");return;}try{if(Build.VERSION.SDK_INT>=26&&!a.getPackageManager().canRequestPackageInstalls()){new UiDialog(a).setTitle("Разрешение установки").setMessage("Разрешите установку из Prizrak HA в системных настройках. Затем вернитесь в раздел обновлений и нажмите «Установить».").setNegativeButton("Отмена",null).setPositiveButton("Открыть настройки",(d,k)->{try{a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}catch(Exception e){a.notice("Откройте разрешение установки в настройках Android");}}).show();return;}Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",apk(a));Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);a.startActivity(i);}catch(Exception e){a.notice("Не удалось открыть установщик Android");}}
 @NonNull @Override public Result doWork(){Context c=getApplicationContext();SharedPreferences p=prefs(c);boolean manual=getInputData().getBoolean("manual",false);if(!manual&&!auto(c))return Result.success();synchronized(LOCK){try{
  cleanup(c);p.edit().putString("status","Проверка обновлений…").apply();String current=version(c);JSONObject j;
  try(Response response=HTTP.newCall(new Request.Builder().url(API).header("Accept","application/vnd.github+json").header("User-Agent","Prizrak-HA").build()).execute()){if(response.code()==404){p.edit().putString("status","Релизы GitHub пока недоступны").apply();return Result.success();}if(!response.isSuccessful()||response.body()==null)throw new IOException();j=new JSONObject(response.body().string());}
  String tag=j.optString("tag_name",""),v=tag.startsWith("v")?tag.substring(1):tag;p.edit().putLong("last_check",System.currentTimeMillis()).apply();if(j.optBoolean("draft")||j.optBoolean("prerelease")||compare(v,current)<=0){p.edit().remove("available_version").putString("status","Установлена актуальная версия").apply();return Result.success();}
  JSONArray assets=j.optJSONArray("assets");JSONObject asset=null;String name="Prizrak-HA-v"+v+".apk";if(assets!=null)for(int n=0;n<assets.length();n++){JSONObject item=assets.optJSONObject(n);if(item!=null&&name.equals(item.optString("name"))){asset=item;break;}}
  if(asset==null||!asset.optString("browser_download_url").equals(PREFIX+"v"+v+"/"+name)||asset.optLong("size",LIMIT+1)>LIMIT)throw new IOException("release asset");
  p.edit().putString("available_version",v).putString("status","Доступна версия "+v).apply();
  if(download(c)||getInputData().getBoolean("download",false)){if(!v.equals(ready(c))){p.edit().putString("status","Скачивание "+v+"…").apply();fetchApk(c,asset.optString("browser_download_url"),v,asset.optString("digest",""));}p.edit().putString("status","Обновление "+v+" готово").apply();notifyReady(c,v);}
  return Result.success();
 }catch(SecurityException e){p.edit().putString("status","APK отклонён: подпись или контрольная сумма не совпадает").apply();return Result.success();}catch(Exception e){p.edit().putString("status","Не удалось проверить или скачать обновление").apply();return Result.success();}}}
 static void show(MainActivity a){a.base("updates","Обновление приложения","GitHub Releases");a.settingsBack(()->a.settings());SharedPreferences p=prefs(a);int from=a.root.getChildCount();
  a.root.addView(a.text("Установленная версия: "+version(a),18,MainActivity.TEXT));TextView status=a.text("",14,MainActivity.MUTED);a.root.addView(status);
  Button install=a.button("Установить обновление",true),check=a.button("Проверить обновления",false),load=a.button("Скачать обновление",false);a.root.addView(check);a.root.addView(load);a.root.addView(install);a.wrapCard(from,"Версия",R.drawable.ic_nav_settings);
  from=a.root.getChildCount();Switch daily=new StyledToggle(a);daily.setText("Проверять раз в сутки");daily.setChecked(auto(a));a.root.addView(daily);Switch autoDownload=new StyledToggle(a);autoDownload.setText("Скачивать автоматически");autoDownload.setChecked(download(a));a.root.addView(autoDownload);a.root.addView(a.text("Установка через Android требует подтверждения. Фоновая проверка может задерживаться системой.",13,MainActivity.MUTED));a.wrapCard(from,"Автоматическое обновление",R.drawable.ic_nav_settings);
  daily.setOnCheckedChangeListener((b,on)->{p.edit().putBoolean("auto_check",on).apply();schedule(a);if(on&&Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},91);});autoDownload.setOnCheckedChangeListener((b,on)->p.edit().putBoolean("auto_download",on).apply());
  check.setOnClickListener(v->check(a,false));load.setOnClickListener(v->check(a,true));install.setOnClickListener(v->install(a));
  if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){Button permission=a.button("Разрешить уведомления об обновлениях",false);a.root.addView(permission);permission.setOnClickListener(v->a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},91));}
  final Handler handler=new Handler(Looper.getMainLooper());final String[] seen={""};Runnable update=new Runnable(){public void run(){if(!status.isAttachedToWindow()||!"updates".equals(a.page))return;String v=p.getString("ready_version",""),available=p.getString("available_version",""),state=p.getString("status","Обновления ещё не проверялись");long last=p.getLong("last_check",0);status.setText(state+(last>0?"\nПоследняя проверка: "+new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",java.util.Locale.getDefault()).format(new java.util.Date(last)):""));boolean has=compare(v,version(a))>0&&apk(a).isFile();install.setVisibility(has?View.VISIBLE:View.GONE);load.setVisibility(!has&&compare(available,version(a))>0?View.VISIBLE:View.GONE);if(has&&!v.equals(seen[0])&&a.resumed&&a.gate!=null&&!a.gate.locked){seen[0]=v;if(p.getBoolean("install_prompted_"+v,false)==false){p.edit().putBoolean("install_prompted_"+v,true).apply();install(a);}}handler.postDelayed(this,800);}};status.post(update);
 }
}
