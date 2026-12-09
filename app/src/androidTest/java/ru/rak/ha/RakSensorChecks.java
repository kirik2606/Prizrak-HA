package ru.rak.ha;

import org.json.JSONObject;
import java.util.HashSet;
import java.util.Arrays;

/** Pure typed projection using synthetic values only; no server or vehicle. */
final class RakSensorChecks {
    static void require(boolean value){if(!value)throw new AssertionError("Sensor projection");}
    static JSONObject field(Object value,String quality,Object unit)throws Exception{
        return new JSONObject().put("value",value).put("quality",quality).put("unit",unit)
            .put("ha_observed_at","2026-01-01T10:00:00Z").put("vehicle_measured_at",JSONObject.NULL);
    }
    static void run()throws Exception{
        require(RakApiVehicle.STATE.length==34&&RakApiVehicle.LOCATION.length==7);
        HashSet<String> fields=new HashSet<>(Arrays.asList(RakApiVehicle.STATE));fields.addAll(Arrays.asList(RakApiVehicle.LOCATION));require(fields.size()==41);
        for(String key:fields){
            require(RakApiVehicle.field(RakApiVehicle.id(key)).equals(key));
            Object sample=RakApiVehicle.textField(key)?(RakApiVehicle.timeField(key)?"2026-01-01T10:00:00+00:00":"0001"):RakApiVehicle.numberField(key)?(Object)0:(Object)false;
            String expected=RakApiVehicle.timeField(key)?"2026-01-01T10:00:00Z":RakApiVehicle.textField(key)?"0001":RakApiVehicle.numberField(key)?"0":"off";
            for(String quality:new String[]{"valid","unverified"})require(expected.equals(RakApiVehicle.value(key,field(sample,quality,JSONObject.NULL))));
            for(String quality:new String[]{"unknown","unavailable","invalid"})require("unknown".equals(RakApiVehicle.value(key,field(sample,quality,JSONObject.NULL))));
            require("unknown".equals(RakApiVehicle.value(key,null)));
            require("unknown".equals(RakApiVehicle.value(key,field(JSONObject.NULL,"valid",JSONObject.NULL))));
        }
        require("-8".equals(RakApiVehicle.value("outside_temperature",field(-8,"unverified","°C"))));
        require("Off".equals(RakApiVehicle.value("driver_seat_heating",field("Off","unverified",JSONObject.NULL))));
        require("unknown".equals(RakApiVehicle.value("driver_seat_heating",field(false,"valid",JSONObject.NULL))));
        require("unknown".equals(RakApiVehicle.value("last_update",field("not a time","valid",JSONObject.NULL))));
        require("-12.5".equals(RakApiVehicle.value("sim_balance",field(-12.5,"unverified",JSONObject.NULL))));
        require(RakApiVehicle.unit(field(-12.5,"unverified",JSONObject.NULL)).isEmpty());
        require(new HistoryLogic.Point(1,"0001","",false,true).number()==null);
        require(new HistoryLogic.Point(1,"0","").number().signum()==0);
    }
}
