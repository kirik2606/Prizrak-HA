package ru.rak.ha;
import java.util.LinkedHashSet;

/** Parameterized exact address aliases; no unfiltered Inbox fallback. */
final class SmsAddress {
 static String normalize(String s){if(s==null)return "";String n=s.replaceAll("[^0-9]","");if(n.startsWith("00"))n=n.substring(2);if(n.length()==11&&n.startsWith("8"))n="7"+n.substring(1);return n;}
 static String[] aliases(String configured){
  String n=normalize(configured);if(!n.matches("[0-9]{7,15}"))return new String[0];
  LinkedHashSet<String> out=new LinkedHashSet<>();
  if(configured!=null&&n.equals(normalize(configured)))out.add(configured.trim());
  out.add(n);out.add("+"+n);out.add("00"+n);
  if(n.length()==11&&n.startsWith("7")){
   String a=n.substring(1,4),b=n.substring(4,7),c=n.substring(7,9),d=n.substring(9);
   out.add("8"+n.substring(1));out.add("+8"+n.substring(1));out.add("008"+n.substring(1));
   for(String prefix:new String[]{"+7","7","8","007"}){
    out.add(prefix+" "+a+" "+b+" "+c+" "+d);
    out.add(prefix+" ("+a+") "+b+"-"+c+"-"+d);
    out.add(prefix+"("+a+")"+b+"-"+c+"-"+d);
    out.add(prefix+"-"+a+"-"+b+"-"+c+"-"+d);
   }
  }
  return out.toArray(new String[0]);
 }
 static String selection(int count){if(count<=0)return "0=1";StringBuilder q=new StringBuilder("address IN (");for(int i=0;i<count;i++){if(i>0)q.append(',');q.append('?');}return q.append(')').toString();}
}
