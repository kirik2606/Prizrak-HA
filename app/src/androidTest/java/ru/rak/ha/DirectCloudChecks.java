package ru.rak.ha;
import org.json.JSONObject;
final class DirectCloudChecks {
 static void require(boolean value){if(!value)throw new AssertionError("Direct cloud projection");}
 static void run()throws Exception{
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
