package ru.rak.ha;

import org.json.JSONObject;
import java.util.Arrays;
import java.util.Locale;

/** Read-only provider definitions pinned to RAK Car Integration v1.0.0-rc.6.
 * Source: custom_components/rak_car/optional_telemetry.py and state_model.py.
 * A usable field is evidence of a reported value, not of command support.
 */
final class TecelTelemetry {
 private TecelTelemetry() {}
 static final class Definition {
  final String key,name,path,type,kind,unit; final int group; final boolean sim2;
  Definition(String key,String name,String path,String type,int group,boolean sim2){
   this.key=key;this.name=name;this.path=path;this.type=type;this.group=group;this.sim2=sim2;
   kind="text".equals(type)?"text":"number";unit="percent".equals(type)?"%":"";
  }
  String value(JSONObject data){
   Object raw=TecelModel.raw(data,path);
   if("text".equals(type)){
    if(!(raw instanceof String))return "unknown";
    String s=((String)raw).trim();if(s.isEmpty()||s.length()>80)return "unknown";
    for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i)))return "unknown";
    String token=s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]","");
    if(Arrays.asList("","unknown","none","null","unavailable","unrecognized","unsupported","notsupported","notavailable","notinstalled","undefined","invalid","nodata","notpresent","notapplicable","notspecified","notdefined","notused","notexist","na").contains(token))return "unknown";
    return s;
   }
   return TecelModel.number(raw,"nonnegative".equals(type)||"percent".equals(type)?0:Double.NEGATIVE_INFINITY,"percent".equals(type)?100:Double.POSITIVE_INFINITY,!sim2);
  }
  boolean allowed(JSONObject data){return !sim2||TecelModel.secondSimPresent(data);}
  String id(String device){return "sensor.rak_extra_tecel_"+device+"_"+key;}
 }
 static final Definition[] DEFINITIONS={
  new Definition("autolaunch_state","Состояние автозапуска","autolaunch","text",7,false),
  new Definition("autolaunch_ready_state","Готовность автозапуска","autolaunch_ready","text",7,false),
  new Definition("autolaunch_fault","Код ошибки автозапуска","autolaunch_fault_code","text",7,false),
  new Definition("autolaunch_not_ready","Код неготовности автозапуска","autolaunch_not_ready_code","text",7,false),
  new Definition("autolaunch_remaining","Остаток времени автозапуска (raw)","autolaunch_remaining_time","nonnegative",7,false),
  new Definition("autolaunch_operating","Время работы автозапуска (raw)","autolaunch_operating_time","nonnegative",7,false),
  new Definition("autolaunch_stop_reason","Причина остановки автозапуска","autolaunch_stop_condition","text",7,false),
  new Definition("heater_state","Состояние подогревателя","heater","text",7,false),
  new Definition("heater_fault","Код ошибки подогревателя","heater_fault_code","text",7,false),
  new Definition("heater_remaining","Остаток времени подогревателя (raw)","heater_remaining_time","nonnegative",7,false),
  new Definition("heater_operating","Время работы подогревателя (raw)","heater_operating_time","nonnegative",7,false),
  new Definition("preheat_delay_remaining","Задержка прогрева (raw)","preheat_engine_delay_remaining_time","nonnegative",7,false),
  new Definition("motor_hours_raw","Счётчик работы двигателя (raw)","motohour","nonnegative",7,false),
  new Definition("backup_battery_raw","Напряжение резервной батареи (raw)","backup_battery_voltage","nonnegative",7,false),
  new Definition("fuel_tank_size_raw","Объём бака (raw)","fueltank_size","nonnegative",7,false),
  new Definition("fuel_level_dimension","Единица топлива (от источника)","fuel_level_dim","text",7,false),
  new Definition("average_fuel_consumption_raw","Средний расход топлива (raw)","avr_fuel_cons","nonnegative",7,false),
  new Definition("remaining_range_raw","Остаточный запас хода (raw)","remaining_range","nonnegative",7,false),
  new Definition("ev_battery_level","Заряд тяговой батареи","ev_battery_level_percent","percent",7,false),
  new Definition("ev_battery_energy_raw","Энергия тяговой батареи (raw)","ev_battery_level_Kwhr","nonnegative",7,false),
  new Definition("ev_battery_health_raw","Состояние тяговой батареи (raw)","ev_battery_Soh","nonnegative",7,false),
  new Definition("ev_battery_temperature_raw","Температура тяговой батареи (raw)","ev_battery_temp","number",7,false),
  new Definition("ev_charge_time_raw","Оценка времени зарядки (raw)","ev_battery_charge_time_estimate","nonnegative",7,false),
  new Definition("ev_charging_status","Состояние зарядки","ev_charging_status","text",7,false),
  new Definition("ev_charging_type","Тип зарядки","ev_charging_type","text",7,false),
  new Definition("gps_satellites","Спутники GPS","geo_ext.gnss_sat_gps","nonnegative",6,false),
  new Definition("glonass_satellites","Спутники ГЛОНАСС","geo_ext.gnss_sat_glonass","nonnegative",6,false),
  new Definition("gps_hdop","GPS HDOP","geo_ext.gnss_dop_h","nonnegative",6,false),
  new Definition("gps_pdop","GPS PDOP","geo_ext.gnss_dop_p","nonnegative",6,false),
  new Definition("gps_vdop","GPS VDOP","geo_ext.gnss_dop_v","nonnegative",6,false),
  new Definition("active_sim_slot","Активный слот SIM (от источника)","active_slot_number","nonnegative",5,false),
  new Definition("sim1_signal_level","Уровень SIM 1 (raw)","gsm_level_sim1","nonnegative",5,false),
  new Definition("rfid_battery","Заряд RFID-метки","rfid_battery_percentage","percent",7,false),
  new Definition("gear_state","Тип передачи","gear_type","text",7,false),
  new Definition("gear_park_state","Режим парковки","gear_in_park_mode","text",7,false),
  new Definition("brake_state","Состояние тормоза","brake","text",7,false),
  new Definition("climate_state","Состояние климата","comfortable_climate_general_state","text",7,false),
  new Definition("air_conditioner_state","Состояние кондиционера","conditioner_state","text",7,false),
  new Definition("fan_power_state","Режим вентилятора","fan_power","text",7,false),
  new Definition("climate_temperature_raw","Температура климата (raw)","climatic_temp","number",7,false),
  new Definition("driver_seat_cooling_state","Охлаждение сиденья водителя","driver_seat_cooling_state","text",7,false),
  new Definition("passenger_seat_cooling_state","Охлаждение переднего сиденья","front_pass_seat_cooling_state","text",7,false),
  new Definition("rear_left_seat_cooling_state","Охлаждение заднего левого сиденья","rear_left_seat_cooling_state","text",7,false),
  new Definition("rear_right_seat_cooling_state","Охлаждение заднего правого сиденья","rear_right_seat_cooling_state","text",7,false),
  new Definition("washer_fluid_state","Уровень омывающей жидкости","glass_washer_level","text",7,false),
  new Definition("engine_coolant_alert","Предупреждение охлаждающей жидкости","engine_criticalcoolant_alert","text",7,false),
  new Definition("engine_oil_alert","Предупреждение масла двигателя","engine_criticaloil_alert","text",7,false),
  new Definition("engine_temperature_alert","Предупреждение температуры двигателя","engine_criticaltemp_alert","text",7,false),
  new Definition("low_beam_state","Ближний свет","lower_headlight","text",7,false),
  new Definition("high_beam_state","Дальний свет","full_headlight","text",7,false),
  new Definition("parking_lights_state","Габаритные огни","parking_lights","text",7,false),
  new Definition("wiper_state","Стеклоочистители","wiper_status","text",7,false),
  new Definition("sim2_vendor","Оператор SIM 2","sim_2_vendor","text",5,true),
  new Definition("sim2_balance","Баланс SIM 2","balance_sim2.value","number",5,true),
  new Definition("sim2_signal_level","Уровень SIM 2 (raw)","gsm_level_sim2","nonnegative",5,true)
 };
 static void clearAbsentSim2(JSONObject data){
  if(TecelModel.secondSimAbsent(data)){
   data.remove("sim_2_vendor");data.remove("balance_sim2");data.remove("gsm_level_sim2");
  }
 }
}
