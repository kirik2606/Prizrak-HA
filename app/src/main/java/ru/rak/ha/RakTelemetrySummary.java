package ru.rak.ha;

import org.json.JSONObject;

/** Diagnostic summary only: no vehicle values, identifiers, times or arbitrary keys. */
final class RakTelemetrySummary {
    private static void counts(JSONObject out,String prefix,String[] keys,JSONObject fields)throws Exception{
        int present=0,usable=0,unavailable=0,unknown=0,invalid=0,lastKnown=0;
        for(String key:keys){
            JSONObject field=fields.optJSONObject(key);if(field==null)continue;present++;
            String quality=field.optString("quality");if(!"unknown".equals(RakApiVehicle.lastKnownValue(key,field)))lastKnown++;
            if(!"unknown".equals(RakApiVehicle.value(key,field)))usable++;
            else if("unavailable".equals(quality))unavailable++;
            else if("unknown".equals(quality))unknown++;
            else invalid++;
        }
        out.put(prefix+"_fields",present).put(prefix+"_usable",usable).put(prefix+"_unavailable",unavailable).put(prefix+"_unknown",unknown).put(prefix+"_invalid",invalid).put(prefix+"_last_known",lastKnown);
    }
    static JSONObject of(JSONObject caps,JSONObject state,JSONObject location,JSONObject catalog)throws Exception{
        JSONObject out=new JSONObject().put("read_available",RakApiVehicle.available(caps,"vehicle_data_available")).put("location_available",RakApiVehicle.available(caps,"location_available")).put("catalog_enabled",RakSensorCatalog.enabled(caps));
        counts(out,"state",RakApiVehicle.STATE,state);counts(out,"location",RakApiVehicle.LOCATION,location);
        out.put("catalog_rows",RakSensorCatalog.parse(catalog).size());
        return out;
    }
}
