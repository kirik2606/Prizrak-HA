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
    static void server(android.content.Context c)throws Exception{
        try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){
            JSONObject state=s.state().getJSONObject("fields"),location=s.location().getJSONObject("fields");
            require(state.length()==34&&location.length()==7);
            require("0.0".equals(RakApiVehicle.value("speed",state.getJSONObject("speed")))||Double.parseDouble(RakApiVehicle.value("speed",state.getJSONObject("speed")))==0);
            {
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
            }
            JSONObject snapshot=s.subscribe("state");require(snapshot.getJSONObject("fields").length()==state.length());
            s.events();s.unsubscribe();
            java.time.Instant end=java.time.Instant.now();
            for(String key:new String[]{"serial_no","sim_balance","driver_seat_heating","last_update"}){
                JSONObject reply=s.history(key,end.minusSeconds(300),end);require(key.equals(reply.optString("field"))&&reply.has("points"));
            }
            s.finish();
        }
    }
    static JSONObject catalogRow(String key,String kind,Object value,Object unit)throws Exception{
        return field(value,"unverified",unit).put("id",key).put("name","Synthetic "+key).put("kind",kind).put("category","other");
    }
    static void catalogChecks()throws Exception{
        org.json.JSONArray rows=new org.json.JSONArray();
        rows.put(catalogRow("future_metric","number",42,"%"));
        rows.put(catalogRow("fault_code","text","0001",JSONObject.NULL));
        rows.put(catalogRow("stale_metric","number",99,JSONObject.NULL).put("quality","unavailable"));
        rows.put(catalogRow("speed","number",50,JSONObject.NULL));
        rows.put(catalogRow("bad/key","text","bad",JSONObject.NULL));
        rows.put(catalogRow("duplicate","number",1,JSONObject.NULL));
        rows.put(catalogRow("duplicate","number",2,JSONObject.NULL));
        JSONObject response=new JSONObject().put("sensor_catalog_version",1).put("sensors",rows);
        java.util.ArrayList<RakSensorCatalog.Sensor> result=RakSensorCatalog.parse(response);
        require(result.size()==3);
        require(result.get(0).id.equals("sensor.rak_extra_future_metric")&&result.get(0).value.equals("42")&&result.get(0).unit.equals("%"));
        require(result.get(1).value.equals("0001")&&result.get(1).kind.equals("text"));
        require(result.get(2).value.equals("unknown"));
        require(!RakApiVehicle.knownField("future_metric")&&RakSensorCatalog.extra(result.get(0).id));
        require(RakSensorCatalog.parse(new JSONObject()).isEmpty());
        require(!RakSensorCatalog.enabled(new JSONObject())&&RakSensorCatalog.enabled(response));
    }
    static void run()throws Exception{
        catalogChecks();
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
