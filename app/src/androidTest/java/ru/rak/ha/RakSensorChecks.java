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
    static void server(android.content.Context c,String version)throws Exception{
        boolean expanded=!"1.0.0".equals(version)&&!"1.0.1".equals(version);
        try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){
            JSONObject state=s.state().getJSONObject("fields"),location=s.location().getJSONObject("fields");
            require(state.length()==(expanded?34:21)&&location.length()==7);
            require("0.0".equals(RakApiVehicle.value("speed",state.getJSONObject("speed")))||Double.parseDouble(RakApiVehicle.value("speed",state.getJSONObject("speed")))==0);
            if(expanded){
                require("SYNTHETIC-synthetic-a".equals(RakApiVehicle.value("serial_no",state.getJSONObject("serial_no"))));
                require("On".equals(RakApiVehicle.value("driver_seat_heating",state.getJSONObject("driver_seat_heating"))));
                require("Off".equals(RakApiVehicle.value("mirror_heating",state.getJSONObject("mirror_heating"))));
                require("2026-01-01T07:00:00Z".equals(RakApiVehicle.value("last_update",state.getJSONObject("last_update"))));
                require(Double.parseDouble(RakApiVehicle.value("outside_temperature",state.getJSONObject("outside_temperature")))==-8);
                require(Double.parseDouble(RakApiVehicle.value("sim_balance",state.getJSONObject("sim_balance")))==-12.5);
                require(RakApiVehicle.unit(state.getJSONObject("sim_balance")).isEmpty());
                require(Double.parseDouble(RakApiVehicle.value("latitude",location.getJSONObject("latitude")))==52);
                require("unknown".equals(RakApiVehicle.value("fuel_level",state.getJSONObject("fuel_level"))));
                require("unknown".equals(RakApiVehicle.value("hood",state.getJSONObject("hood"))));
            }else require(!state.has("serial_no"));
            JSONObject snapshot=s.subscribe("state");require(snapshot.getJSONObject("fields").length()==state.length());
            s.events();s.unsubscribe();
            java.time.Instant end=java.time.Instant.now();
            if(expanded)for(String key:new String[]{"serial_no","sim_balance","driver_seat_heating","last_update"}){
                JSONObject reply=s.history(key,end.minusSeconds(300),end);require(key.equals(reply.optString("field"))&&reply.has("points"));
            }
            s.finish();
        }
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
