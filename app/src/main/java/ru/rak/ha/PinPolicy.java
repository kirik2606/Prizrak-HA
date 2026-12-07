package ru.rak.ha;
/** Pure policy; old four-digit PINs remain valid, GSM codes are unaffected. */
final class PinPolicy {
 static boolean valid(String pin){return pin!=null&&pin.matches("[0-9]{4}|[0-9]{6}");}
 static long delayMs(int failures){if(failures<5)return 0;int tier=Math.min(5,failures/5-1);return Math.min(900000L,30000L<<tier);}
 static int nextFailure(int failures){return Math.min(1000,Math.max(0,failures)+1);}
}
