package ru.rak.ha;

/** Display-only sender label, explicitly bound to a selected phone number. */
final class SmsSenderName {
 static final String DEFAULT="Сигнализация";
 static String phone(String raw){if(raw==null)return "";String n=raw.replaceAll("[\\s()\\-]","");return n.matches("\\+?[0-9]{7,15}")?n:"";}
 static boolean same(String a,String b){String x=phone(a),y=phone(b);return !x.isEmpty()&&!y.isEmpty()&&SmsAddress.normalize(x).equals(SmsAddress.normalize(y));}
 static String clean(String name){if(name==null)return "";String n=name.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();int count=n.codePointCount(0,n.length());return count>120?n.substring(0,n.offsetByCodePoints(0,120)):n;}
 static String label(String phone,String bound,String name){String safe=clean(name);return same(phone,bound)&&!safe.isEmpty()?safe:DEFAULT;}
}
