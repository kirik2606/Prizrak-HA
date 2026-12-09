package ru.rak.ha;

import java.time.Instant;

/** Read-only confirmation of a new HA observation; never proof of physical execution. */
final class RakCommandObservation {
    static boolean confirmed(String key,String baseline,String observed,String value){
        try{if(!Instant.parse(observed).isAfter(Instant.parse(baseline)))return false;}
        catch(RuntimeException invalid){return false;}
        switch(key){
            case "guard_on":return "on".equals(value);
            case "guard_off":return "off".equals(value);
            case "autolaunch_on":return VehicleSafety.rpm(value)>0;
            case "autolaunch_off":return VehicleSafety.rpm(value)==0;
            default:return false;
        }
    }
    static String label(String key){
        switch(key){
            case "guard_on":return "Охрана включена";
            case "guard_off":return "Охрана выключена";
            case "autolaunch_on":return "Двигатель запущен";
            case "autolaunch_off":return "Двигатель остановлен";
            default:return "Состояние изменилось";
        }
    }
}
