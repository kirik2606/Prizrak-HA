package ru.prizrak.sms;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** Read-only widget refresh. Never calls a service or sends commands. */
final class WidgetRead {
 static final java.util.concurrent.atomic.AtomicBoolean running=new java.util.concurrent.atomic.AtomicBoolean();
 static final OkHttpClient client=new OkHttpClient.Builder().callTimeout(7,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
 static void request(Context context,BroadcastReceiver.PendingResult result){Context c=context.getApplicationContext();if(!running.compareAndSet(false,true)){result.finish();return;}
  try{VehicleWidgets.refresh(c);}catch(Exception ignored){}new Thread(()->{boolean success=false;try{success=read(c);}catch(Exception ignored){}finally{final boolean ok=success;new Handler(Looper.getMainLooper()).post(()->{try{running.set(false);if(!ok)c.getSharedPreferences(VehicleWidgets.CACHE,0).edit().putBoolean("read_failed",true).apply();VehicleWidgets.refresh(c);}finally{result.finish();}});}},"widget-read").start();}
 static boolean read(Context c)throws Exception{SharedPreferences p=c.getSharedPreferences("settings",0),cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);String device=p.getString("cloud_device",""),raw=p.getString("cloud_url",""),cipher=p.getString("cloud_cipher",""),iv=p.getString("cloud_iv","");if(device.isEmpty()||!device.equals(cache.getString("device",""))||cipher.isEmpty())return false;
  Uri uri=Uri.parse(raw);String scheme=uri.getScheme();if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||(!"https".equals(scheme)&&!("http".equals(scheme)&&p.getBoolean("cloud_http",false)))||!(uri.getPath()==null||uri.getPath().isEmpty()||"/".equals(uri.getPath())))return false;
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);java.security.Key key=ks.getKey("prizrak_gsm_v1",null);if(key==null)return false;Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));String token=new String(x.doFinal(Base64.decode(cipher,Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
  Map<String,String> ids=new HashMap<>();for(String k:VehicleWidgets.KEYS){String id=cache.getString("id_"+k,"");if(!id.isEmpty())ids.put(k,id);}if(ids.isEmpty())return false;
  Map<String,String> vals=new HashMap<>();try(Response response=client.newCall(new Request.Builder().url(scheme+"://"+uri.getEncodedAuthority()+"/api/states").header("Authorization","Bearer "+token).build()).execute()){if(!response.isSuccessful()||response.body()==null)return false;JSONArray arr=new JSONArray(response.body().string());for(int i=0;i<arr.length();i++){JSONObject item=arr.optJSONObject(i);if(item!=null&&ids.containsValue(item.optString("entity_id")))vals.put(item.optString("entity_id"),item.optString("state",""));}}
  if(!device.equals(p.getString("cloud_device",""))||!raw.equals(p.getString("cloud_url",""))||!cipher.equals(p.getString("cloud_cipher","")))return false;
  String[] values=new String[VehicleWidgets.KEYS.length];for(int i=0;i<values.length;i++)values[i]=vals.getOrDefault(ids.get(VehicleWidgets.KEYS[i]),"");
  long now=System.currentTimeMillis();new Handler(Looper.getMainLooper()).post(()->{if(device.equals(p.getString("cloud_device",""))&&raw.equals(p.getString("cloud_url",""))&&cipher.equals(p.getString("cloud_cipher",""))&&cache.getLong("received",0)<=now)VehicleWidgets.publish(c,device,values,!"on".equals(values[9]),now,ids);});return true;
 }
}
