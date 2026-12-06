package ru.prizrak.sms;
import org.json.*;
import java.util.*;
/** Maps raw server values to the existing dashboard model. No fabricated zero/off. */
final class TecelModel {
 static final String[][] SENSORS={
  {"serial_no","serial_no",""},{"last_update","last_update",""},{"last_device_exchange_time","last_device_exchange_time",""},
  {"latitude","geo.lat","°"},{"longitude","geo.lon","°"},{"gnss_speed","geo_ext.gnss_speed","km/h"},{"altitude","geo_ext.gnss_height","m"},{"satellites","geo_ext.gnss_sat_used",""},{"azimuth","geo_ext.gnss_azimuth","°"},
  {"battery_voltage","accum_voltage","V"},{"fuel_level","fuel_level","L"},{"temperature","inside_temp","°C"},{"outside_temperature","outside_temp","°C"},{"engine_temperature","engine_temp","°C"},{"speed","speed","km/h"},{"rpm","rpm","RPM"},{"odometer","route","km"},{"gsm_level","gsm_level","%"},
  {"driver_seat_heating","driver_seat_heating_state",""},{"front_pass_seat_heating","front_pass_seat_heating_state",""},{"rear_left_seat_heating","rear_left_seat_heating_state",""},{"rear_right_seat_heating","rear_right_seat_heating_state",""},{"front_window_heating","front_window_heating_state",""},{"rear_window_heating","rear_window_heating_state",""},{"mirror_heating","mirror_heating_state",""},{"wheel_heating","wheel_heating_state",""}
 };
 static final String[][] BINARY={{"driver_door","driver_door"},{"front_pass_door","front_pass_door"},{"rear_left_door","rear_left_door"},{"rear_right_door","rear_right_door"},{"trunk","trunk"},{"hood","hood"},{"central_lock","central_lock"},{"connection","connection_state"},{"guard","guard"},{"alarm","alarm"},{"ignition","ignition_switch"},{"parking_brake","parking_brake"},{"gps","geo.gps_state"}};
 static String value(JSONObject data,String path){Object v=data;for(String key:path.split("\\.")){if(!(v instanceof JSONObject))return "";v=((JSONObject)v).opt(key);}return v==null||v==JSONObject.NULL?"":String.valueOf(v);}
 static String binary(String key,String value){if(value.isEmpty()||"Unknown".equalsIgnoreCase(value)||"null".equalsIgnoreCase(value)||"None".equalsIgnoreCase(value))return "unknown";
  switch(key){case "connection":return "Connected".equals(value)?"on":"Disconnected".equals(value)?"off":"unknown";
   case "guard":return "SafeGuardOff".equals(value)?"off":"on";
   case "alarm":return "Off".equals(value)?"off":"on";
   case "ignition":return "EngineOffNoKey".equals(value)||"EngineOff".equals(value)?"off":"on";
   case "parking_brake":return "On".equals(value)?"on":"Off".equals(value)?"off":"unknown";
   case "gps":return "Actual".equals(value)?"on":"NotActual".equals(value)||"Invalid".equals(value)?"off":"unknown";
   default:return "Open".equals(value)?"on":"Closed".equals(value)||"Close".equals(value)?"off":"unknown";
  }}
 static JSONObject merge(JSONObject into,JSONObject patch)throws JSONException{Iterator<String> keys=patch.keys();while(keys.hasNext()){String k=keys.next();Object v=patch.get(k);if(v instanceof JSONObject&&into.optJSONObject(k)!=null)merge(into.optJSONObject(k),(JSONObject)v);else into.put(k,v);}return into;}
}
