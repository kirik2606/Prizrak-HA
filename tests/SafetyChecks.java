package ru.rak.ha;
import java.util.*;

public final class SafetyChecks {
 static int checked;
 static void expect(boolean condition,String name){checked++;if(!condition)throw new AssertionError(name);}
 public static void main(String[] args){
  expect("on".equals(VehicleSafety.guard("SafeGuardOn")),"guard on");
  expect("off".equals(VehicleSafety.guard("SafeGuardOff")),"guard off");
  for(String value:new String[]{"","Unknown","SafeGuardUnknown","Garbage","null","on","off",null})expect("unknown".equals(VehicleSafety.guard(value)),"unknown guard");
  expect(VehicleSafety.rpm("0")==0,"engine off");
  expect(VehicleSafety.rpm("800")==1,"engine on");
  for(String v:new String[]{"","unknown","-1","NaN","Infinity","-Infinity",null})expect(VehicleSafety.rpm(v)==-1,"invalid rpm");
  Map<String,Long> times=new HashMap<>();
  VehicleSafety.observe(times,"guard",true,1000);
  VehicleSafety.observe(times,"rpm",true,2000);
  VehicleSafety.observe(times,"connection",true,3000);
  VehicleSafety.observe(times,"guard",false,122000);
  VehicleSafety.observe(times,"rpm",false,122000);
  VehicleSafety.observe(times,"temperature",true,122000);
  expect(times.get("guard")==1000L,"unrelated event must not refresh guard");
  expect(times.get("rpm")==2000L,"unrelated event must not refresh RPM");
  expect(!times.containsKey("temperature"),"not a command-critical field");
  expect(!VehicleSafety.fresh(times.get("guard"),122000),"guard expired independently");
  expect(VehicleSafety.fresh(times.get("rpm"),122000),"RPM boundary");
  expect(VehicleSafety.fresh(times.get("connection"),122000),"connection independently fresh");
  expect(!VehicleSafety.fresh(0,122000),"never received");
  expect(!VehicleSafety.fresh(1000,999),"clock moved backwards");
  expect(VehicleSafety.wallTime(2000,3000,100000)==99000,"preserve field age in widget cache");
  expect(VehicleSafety.wallTime(1,120002,200000)==0,"expired cache field");
  expect("connection_state".equals(VehicleSafety.field("connection")),"raw connection field");
  String number="+79991234567";
  String[] aliases=SmsAddress.aliases(number);
  expect(aliases.length>=5,"common exact SMS aliases");
  for(String alias:aliases)expect(SmsAddress.normalize(alias).equals(SmsAddress.normalize(number)),"same normalized sender");
  expect(Arrays.asList(aliases).contains("89991234567"),"Russian national format");
  expect(Arrays.asList(aliases).contains("0079991234567"),"international prefix");
  expect(Arrays.asList(aliases).contains("+7 (999) 123-45-67"),"formatted sender");
  expect(!Arrays.asList(aliases).contains("+79991234568"),"different sender excluded");
  expect(SmsAddress.aliases("garbage").length==0,"invalid number");
  expect(SmsAddress.selection(0).equals("0=1"),"empty filter is never broad query");
  String where=SmsAddress.selection(aliases.length);
  expect(where.startsWith("address IN (")&&where.endsWith(")"),"parameterized selection");
  expect(where.chars().filter(c->c=='?').count()==aliases.length,"bind count");
  expect(!where.contains("7999"),"never interpolate address");
  expect(SmsDisplay.format("<!> Успешно выполнена команда 835").equals("<!> Успешно выполнена команда \"Автозапуск\""),"translate command 835");
  expect(SmsDisplay.format("Команда 825").equals("Команда \"Управление блокировкой\""),"ambiguous command is neutral");
  expect(SmsDisplay.format("Команда 829#Off").equals("Команда \"Выключение сервисного режима\""),"explicit off");
  expect(SmsDisplay.format("Команда 899; пробег 835").equals("Команда 899; пробег 835"),"unknown codes and telemetry unchanged");
  expect(SmsDisplay.format("Команда 8350").equals("Команда 8350"),"no partial match");
  expect(SmsDisplay.format("Команда 829#Unexpected").equals("Команда 829#Unexpected"),"unknown suffix unchanged");
  expect(SmsDisplay.format("Ошибка выполнения команды 835").equals("Ошибка выполнения команды \"Автозапуск\""),"preserve outcome");
  System.out.println("RAK safety checks passed: "+checked);
 }
}
