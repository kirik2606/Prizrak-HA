package ru.rak.ha;

/** Pure safety decisions. A field is fresh only when that field was received. */
final class VehicleSafety {
 static final long MAX_AGE_MS=120000L;
 static String guard(String value){return "SafeGuardOn".equals(value)?"on":"SafeGuardOff".equals(value)?"off":"unknown";}
 static boolean critical(String key){return "guard".equals(key)||"rpm".equals(key)||"connection".equals(key);}
 static boolean fresh(long at,long now){return at>0&&now>=at&&now-at<=MAX_AGE_MS;}
 static long wallTime(long at,long elapsed,long wall){return fresh(at,elapsed)&&wall>elapsed-at?wall-(elapsed-at):0;}
 static int rpm(String value){try{double v=Double.parseDouble(value);return Double.isNaN(v)||Double.isInfinite(v)||v<0?-1:v>0?1:0;}catch(Exception e){return -1;}}
 static void observe(java.util.Map<String,Long> times,String key,boolean included,long now){if(critical(key)&&included&&now>0)times.put(key,now);}
 static String field(String key){return "connection".equals(key)?"connection_state":key;}
}
