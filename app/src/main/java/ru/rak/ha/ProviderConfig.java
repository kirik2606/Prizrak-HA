package ru.rak.ha;

import android.content.Context;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Distribution identity, not a confidential vault. Never log or persist these values. */
final class ProviderConfig {
 private final JSONObject values;
 private ProviderConfig(JSONObject values){this.values=values;}
 static ProviderConfig load(Context c){
  try(InputStream in=c.getAssets().open("rak_provider_config.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buffer=new byte[1024];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>16384)return parse("");out.write(buffer,0,n);}
   return parse(new String(out.toByteArray(),StandardCharsets.UTF_8));
  }catch(Exception ignored){return parse("");}
 }
 static ProviderConfig parse(String json){try{return new ProviderConfig(new JSONObject(json));}catch(Exception ignored){return new ProviderConfig(new JSONObject());}}
 String value(String name){
  Object raw=values.opt(name);if(!(raw instanceof String))return "";
  String s=(String)raw;if(s.isEmpty()||s.length()>1024||!s.matches("[!-~]+"))return "";
  if("ZONT_CLIENT_EMAIL".equals(name)&&!s.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))return "";
  return s;
 }
 boolean configured(String provider){
  if("starline".equals(provider))return !value("STARLINE_APP_ID").isEmpty()&&!value("STARLINE_APP_SECRET").isEmpty();
  if("zont".equals(provider))return !value("ZONT_CLIENT_EMAIL").isEmpty();
  return true;
 }
}
