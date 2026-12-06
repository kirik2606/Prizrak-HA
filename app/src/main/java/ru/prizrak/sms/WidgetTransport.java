package ru.prizrak.sms;
import android.content.*;
import android.net.*;
import android.net.wifi.*;
import android.os.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.*;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

/** Shared widget transport; only a validated, explicit command can call button.press. */
final class WidgetTransport {
 static final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(3,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
 final Context c;final SharedPreferences prefs,cache;final String device,raw,cipher,iv,token,url;final Map<String,String> ids=new HashMap<>();
 WidgetTransport(Context context,String requested)throws Exception{
  c=context.getApplicationContext();prefs=c.getSharedPreferences("settings",0);cache=c.getSharedPreferences(VehicleWidgets.CACHE,0);device=prefs.getString("cloud_device","");raw=prefs.getString("cloud_url","");cipher=prefs.getString("cloud_cipher","");iv=prefs.getString("cloud_iv","");
  if(device.isEmpty()||!device.equals(requested)||!device.equals(cache.getString("device",""))||cipher.isEmpty())throw new IllegalStateException();
  String chosen=raw;try{ConnectivityManager manager=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities caps=manager.getNetworkCapabilities(manager.getActiveNetwork());if(caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&c.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED){WifiInfo info=((WifiManager)c.getSystemService(Context.WIFI_SERVICE)).getConnectionInfo();String ssid=info==null?"":info.getSSID();if(ssid!=null&&ssid.startsWith("\"")&&ssid.endsWith("\""))ssid=ssid.substring(1,ssid.length()-1);String backup=prefs.getString("cloud_backup_url","");for(String name:prefs.getString("cloud_wifi_names","").split("\\r?\\n"))if(!backup.isEmpty()&&!name.trim().isEmpty()&&name.trim().equals(ssid))chosen=backup;}}catch(Exception ignored){}
  Uri uri=Uri.parse(chosen);String scheme=uri.getScheme();if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||(!"https".equals(scheme)&&!("http".equals(scheme)&&prefs.getBoolean("cloud_http",false)))||!(uri.getPath()==null||uri.getPath().isEmpty()||"/".equals(uri.getPath())))throw new IllegalArgumentException();
  url=scheme+"://"+uri.getEncodedAuthority();KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);java.security.Key key=ks.getKey(MainActivity.KEY,null);if(key==null)throw new IllegalStateException();Cipher x=Cipher.getInstance("AES/GCM/NoPadding");x.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));token=new String(x.doFinal(Base64.decode(cipher,Base64.NO_WRAP)),java.nio.charset.StandardCharsets.UTF_8);
  for(String k:VehicleWidgets.KEYS){String id=cache.getString("id_"+k,"");if(!id.isEmpty())ids.put(k,id);}
 }
 boolean current(){return device.equals(prefs.getString("cloud_device",""))&&raw.equals(prefs.getString("cloud_url",""))&&cipher.equals(prefs.getString("cloud_cipher",""))&&iv.equals(prefs.getString("cloud_iv",""))&&device.equals(cache.getString("device",""));}
 Request.Builder request(String path){return new Request.Builder().url(url+path).header("Authorization","Bearer "+token);}
 static final class Snapshot {
  final Map<String,JSONObject> entries=new HashMap<>();
  String state(String id){JSONObject s=entries.get(id);return s==null?"":s.optString("state","");}
  String changed(String id){JSONObject s=entries.get(id);return s==null?"":s.optString("last_changed","");}
 }
 Snapshot get(long timeout)throws Exception{if(!current())throw new IllegalStateException();try(Response response=client.newBuilder().callTimeout(timeout,TimeUnit.MILLISECONDS).build().newCall(request("/api/states").build()).execute()){if(!response.isSuccessful()||response.body()==null)throw new java.io.IOException("HA read");JSONArray arr=new JSONArray(response.body().string());Snapshot s=new Snapshot();for(int i=0;i<arr.length();i++){JSONObject item=arr.optJSONObject(i);if(item!=null)s.entries.put(item.optString("entity_id"),item);}return s;}}
 void publish(Snapshot s){String[] values=new String[VehicleWidgets.KEYS.length];for(int i=0;i<values.length;i++)values[i]=s.state(ids.get(VehicleWidgets.KEYS[i]));long now=System.currentTimeMillis();new Handler(Looper.getMainLooper()).post(()->{if(current()&&cache.getLong("received",0)<=now)VehicleWidgets.publish(c,device,values,!"on".equals(values[9]),now,ids);});}
 int press(String entity,long timeout)throws Exception{if(!current()||entity==null||!entity.matches("button\\.[a-z0-9_]+"))throw new IllegalStateException();JSONObject body=new JSONObject().put("entity_id",entity);Request q=request("/api/services/button/press").post(RequestBody.create(body.toString(),MediaType.parse("application/json"))).build();try(Response response=client.newBuilder().callTimeout(timeout,TimeUnit.MILLISECONDS).build().newCall(q).execute()){return response.code();}}
}
