package ru.rak.ha;
import org.json.JSONObject;
final class DirectCloudChecks {
 static void require(boolean value){if(!value)throw new AssertionError("Direct cloud projection");}
 static void pandoraAuthChecks()throws Exception{
  final int[] requests={0};
  JSONObject session=PandoraAuth.login((path,body,headers)->{
   requests[0]++;
   if(requests[0]==1){require("oauth/token".equals(path));require(headers.size()==1&&headers.getOrDefault("Authorization","").startsWith("Basic "));return new JSONObject().put("access_token","synthetic-access");}
   require(requests[0]==2&&"api/users/login".equals(path)&&headers.isEmpty());
   require(body instanceof okhttp3.FormBody);okhttp3.FormBody form=(okhttp3.FormBody)body;
   java.util.Map<String,String> fields=new java.util.HashMap<>();for(int i=0;i<form.size();i++)fields.put(form.name(i),form.value(i));
   require("synthetic-user".equals(fields.get("login"))&&"synthetic-pass".equals(fields.get("password"))&&"synthetic-access".equals(fields.get("access_token")));
   return new JSONObject().put("user_id",123);
  },"synthetic-user","synthetic-pass");
  require(requests[0]==2&&"123".equals(session.optString("account"))&&"synthetic-access".equals(session.optString("token"))&&!session.has("password")&&!session.has("client_secret"));
  try{PandoraAuth.login((path,body,headers)->{throw new AssertionError("request without user credentials");},"user","");throw new AssertionError("missing password accepted");}catch(DirectCloudApi.Failure expected){}
  final int[] failed={0};try{PandoraAuth.login((path,body,headers)->{failed[0]++;return new JSONObject();},"user","pass");throw new AssertionError("missing token accepted");}catch(DirectCloudApi.Failure expected){require(failed[0]==1);}
  final int[] denied={0};try{PandoraAuth.login((path,body,headers)->{denied[0]++;throw new DirectCloudApi.Failure("synthetic rejection",true,false);},"user","pass");throw new AssertionError("denial accepted");}catch(DirectCloudApi.Failure expected){require(denied[0]==1);}
 }
 static void run()throws Exception{
  pandoraAuthChecks();
  DirectCloudModel.Vehicle star=DirectCloudModel.starline(new JSONObject("{\"device_id\":12,\"status\":1,\"functions\":[\"state\"],\"car_state\":{\"arm\":true,\"ign\":false},\"battery\":12.6}"),true);
  require("Close".equals(star.state.opt("central_lock"))&&"derived_from_guard".equals(star.state.opt("central_lock_source")));
  require(star.commands.contains("guard_off")&&!star.state.has("rpm")&&!star.state.has("engine_running"));
  require(DirectCloudModel.starline(new JSONObject("{\"device_id\":12,\"status\":1,\"functions\":[\"state\"],\"car_state\":{\"arm\":true}}"),false).commands.isEmpty());
  DirectCloudModel.Vehicle zont=DirectCloudModel.zont(new JSONObject("{\"id\":12,\"devtype\":\"ZTC-700\",\"io\":{\"guard-state\":\"disabled\",\"engine-state\":false,\"auto-ignition\":{\"available\":true}}}"),new JSONObject("{\"online\":true}"));
  require("Open".equals(zont.state.opt("central_lock"))&&Boolean.FALSE.equals(zont.state.opt("engine_running"))&&zont.commands.contains("autolaunch_on"));
  require(DirectCloudModel.zont(new JSONObject("{\"id\":12,\"widget_type\":\"heating\"}"),new JSONObject())==null);
  DirectCloudModel.Vehicle pandora=DirectCloudModel.pandora(new JSONObject("{\"id\":12,\"type\":\"alarm\",\"features\":{\"autostart\":1}}"),new JSONObject("{\"online\":1,\"bit_state_1\":\"2097157\",\"engine_rpm\":\"800\"}"));
  require("Close".equals(pandora.state.opt("central_lock"))&&"Open".equals(pandora.state.opt("driver_door"))&&pandora.state.getDouble("rpm")==800);
  require(pandora.commands.contains("autolaunch_off")&&!pandora.state.has("hood")==false);
  require(!DirectCloudModel.pandora(new JSONObject("{\"id\":12,\"type\":\"alarm\"}"),new JSONObject("{\"online\":1}")).state.has("guard"));
  require(DirectCloudModel.starlineCommand("guard_off").getInt("arm")==0);
  require("enabled".equals(DirectCloudModel.zontCommand("12","guard_on").getString("value")));
  require(DirectCloudModel.pandoraCommand("autolaunch_off")==8);
 }
}
