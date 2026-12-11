package ru.rak.ha;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;

/** Display-only typed sensors, distinct from fixed command/history/automation keys. */
final class RakSensorCatalog {
    private static final String PREFIX = "sensor.rak_extra_";
    private static final int MAX = 96;
    private RakSensorCatalog() {}

    static boolean extra(String id) { return id != null && id.startsWith(PREFIX); }
    static boolean enabled(JSONObject caps) {
        return caps != null && caps.opt("sensor_catalog_version") instanceof Integer
                && caps.optInt("sensor_catalog_version") == 1;
    }
    private static boolean printable(Object value, int max) {
        if (!(value instanceof String)) return false;
        String s=(String)value;
        if(s.isEmpty()||s.trim().isEmpty()||s.length()>max)return false;
        for(int i=0;i<s.length();i++)if(Character.isISOControl(s.charAt(i)))return false;
        return true;
    }

    static final class Sensor {
        final String id, name, kind, value, unit, quality, observed, measured;
        Sensor(String id,String name,String kind,String value,String unit,String quality,String observed) {
            this(id,name,kind,value,unit,quality,observed,"");
        }
        Sensor(String id,String name,String kind,String value,String unit,String quality,String observed,String measured) {
            this.id=id;this.name=name;this.kind=kind;this.value=value;this.unit=unit;this.quality=quality;this.observed=observed;this.measured=measured;
        }
        JSONObject presentation() throws Exception {
            return new JSONObject().put("entity_id",id).put("state",value)
                .put("last_updated",observed).put("last_changed",observed)
                .put("attributes",new JSONObject().put("unit_of_measurement",unit).put("friendly_name",name))
                .put("quality",quality).put("vehicle_measured_at",measured.isEmpty()?JSONObject.NULL:measured);
        }
    }

    private static String timestamp(Object raw) {
        if(!(raw instanceof String))return "";
        try{return java.time.OffsetDateTime.parse((String)raw).toInstant().toString();}catch(java.time.DateTimeException invalid){return "";}
    }

    static ArrayList<Sensor> parse(JSONObject snapshot) {
        ArrayList<Sensor> empty=new ArrayList<>();
        if(snapshot==null||!(snapshot.opt("sensor_catalog_version") instanceof Integer)
                ||snapshot.optInt("sensor_catalog_version")!=1)return empty;
        JSONArray array=snapshot.optJSONArray("sensors");
        if(array==null||array.length()>MAX)return empty;
        LinkedHashMap<String,Sensor> rows=new LinkedHashMap<>();
        Set<String> seen=new HashSet<>();
        for(int i=0;i<array.length();i++){
            JSONObject row=array.optJSONObject(i);
            if(row==null||!(row.opt("id") instanceof String))continue;
            String key=row.optString("id");
            if(!key.matches("[a-z][a-z0-9_]{0,62}")||RakApiVehicle.knownField(key))continue;
            String id=PREFIX+key;
            if(!seen.add(id)){rows.remove(id);continue;}
            if(!"other".equals(row.opt("category"))||!printable(row.opt("name"),80))continue;
            String kind=row.optString("kind");
            if(!"number".equals(kind)&&!"text".equals(kind))continue;
            Object u=row.opt("unit");
            if(u!=JSONObject.NULL&&!printable(u,24))continue;
            String unit=u instanceof String?(String)u:"";
            if("text".equals(kind)&&!unit.isEmpty())continue;
            String quality=row.optString("quality");
            if(!java.util.Arrays.asList("valid","unverified","unavailable","unknown","invalid").contains(quality))continue;
            String value="unknown";
            Object raw=row.opt("value");
            String observed=RakApiVehicle.observed(row);
            boolean stale="unavailable".equals(quality)&&raw==JSONObject.NULL&&row.has("last_known_value")&&!observed.isEmpty();
            if(stale)raw=row.opt("last_known_value");
            if((stale||"valid".equals(quality)||"unverified".equals(quality))&&!observed.isEmpty()){
                if("number".equals(kind)&&raw instanceof Number&&Double.isFinite(((Number)raw).doubleValue()))
                    value=raw.toString();
                if("text".equals(kind)&&printable(raw,128)
                    &&!java.util.Arrays.asList("unknown","unavailable","none","null").contains(((String)raw).trim().toLowerCase(Locale.ROOT)))
                    value=(String)raw;
            }
            if(stale&&!"unknown".equals(value))quality="stale";
            if("unknown".equals(value)&&("valid".equals(quality)||"unverified".equals(quality)))quality="invalid";
            rows.put(id,new Sensor(id,row.optString("name"),kind,value,unit,quality,observed,timestamp(row.opt("vehicle_measured_at"))));
        }
        return new ArrayList<>(rows.values());
    }
}
