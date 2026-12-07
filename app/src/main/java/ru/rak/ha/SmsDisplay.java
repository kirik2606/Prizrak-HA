package ru.rak.ha;
import java.util.Locale;
import java.util.regex.*;
/** Display only; original messages and outgoing codes remain unchanged. */
final class SmsDisplay {
 private static final Pattern CODE=Pattern.compile("(?iu)(\\bкоманд(?:а|у|ы|е|ой)\\s+)(8\\d{2})(?:\\s*#\\s*(on|off)|\\s*#(?!\\s*[\\p{L}\\d])|\\s+(on|off))?(?![\\p{L}\\d#])");
 static String name(String code,String mode){
  String m=mode==null?"":mode.toLowerCase(Locale.ROOT);
  switch(code){
   case "822":return "Постановка на охрану";
   case "823":return "Снятие с охраны";
   case "835":return "Автозапуск";
   case "836":return "Остановка автозапуска";
   case "834":return "Запуск с прогревом";
   case "832":return "Включение / продление работы отопителя";
   case "833":return "Выключение отопителя";
   case "828":return "Открытие багажника";
   case "827":return m.equals("off")?"Остановка поиска":"Поиск автомобиля";
   case "824":return m.equals("on")?"Включение тревоги":m.equals("off")?"Выключение тревоги":"Управление тревогой";
   case "825":return m.equals("on")?"Включение блокировки":m.equals("off")?"Выключение блокировки":"Управление блокировкой";
   case "829":return m.equals("on")?"Включение сервисного режима":m.equals("off")?"Выключение сервисного режима":"Сервисный режим";
   case "842":return "Баланс SIM-карты";
   default:return null;
  }
 }
 static String format(String raw){
  if(raw==null)return "";
  Matcher matcher=CODE.matcher(raw);StringBuffer out=new StringBuffer();
  while(matcher.find()){
   String label=name(matcher.group(2),matcher.group(3)!=null?matcher.group(3):matcher.group(4));
   if(label!=null)matcher.appendReplacement(out,Matcher.quoteReplacement(matcher.group(1)+"\""+label+"\""));
  }
  matcher.appendTail(out);return out.toString();
 }
 static String category(String raw){
  if(raw==null)return "";Matcher m=CODE.matcher(raw);if(!m.find())return "";
  switch(m.group(2)){
   case "822":case "823":return "guard";case "834":case "835":case "836":return "engine";
   case "832":case "833":return "heat";case "828":return "trunk";case "827":return "search";
   case "824":return "alarm";case "825":return "block";case "829":return "service";case "842":return "balance";default:return "";
  }
 }
}
