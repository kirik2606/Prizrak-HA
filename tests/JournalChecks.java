package ru.rak.ha;
import java.time.*;
import java.util.*;
public final class JournalChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static HistoryLogic.Point p(long t,String s,String u){return new HistoryLogic.Point(t,s,u);}
 static void add(Map<String,List<HistoryLogic.Point>> d,String id,long t,String value,String unit){d.computeIfAbsent(id,k->new ArrayList<>()).add(p(t,value,unit));}
 static boolean has(List<VehicleJournal.Event> e,String prefix){return e.stream().anyMatch(x->x.text.startsWith(prefix));}
 public static void main(String[] args){
  ZoneId z=ZoneId.of("Europe/Amsterdam");long now=Instant.parse("2026-12-09T12:00:00Z").toEpochMilli();
  HistoryRange one=HistoryRange.calendar(LocalDate.of(2026,10,25),LocalDate.of(2026,10,25),now,z);check(one.end-one.start==25*3600000L&&one.days==1);
  check(HistoryRange.calendar(LocalDate.of(2026,3,29),LocalDate.of(2026,3,29),now,z).end-HistoryRange.calendar(LocalDate.of(2026,3,29),LocalDate.of(2026,3,29),now,z).start==23*3600000L);
  check(HistoryRange.week(now,z).days==7&&HistoryRange.rolling(now).end-HistoryRange.rolling(now).start==86400000L);
  try{HistoryRange.calendar(LocalDate.of(2026,12,1),LocalDate.of(2026,12,8),now,z);throw new AssertionError();}catch(IllegalArgumentException expected){}
  try{HistoryRange.calendar(LocalDate.of(2026,12,10),LocalDate.of(2026,12,10),now,z);throw new AssertionError();}catch(IllegalArgumentException expected){}
  check(VehicleJournal.excluded("GSMRecover")&&VehicleJournal.category("GuardOn")==1&&VehicleJournal.category("Autolaunch")==2&&VehicleJournal.category("BeginTrack")==3);
  Map<String,String> ids=new LinkedHashMap<>();for(String k:new String[]{"speed","rpm","ignition","guard","connection","update"})ids.put(k,k);
  Map<String,List<HistoryLogic.Point>> data=new HashMap<>();
  add(data,"speed",0,"0","km/h");add(data,"rpm",0,"0","RPM");add(data,"ignition",0,"off","");add(data,"guard",0,"on","");add(data,"connection",0,"on","");
  for(int t=0;t<=360000;t+=30000)add(data,"update",t,Instant.ofEpochMilli(t).toString(),"");
  add(data,"rpm",30000,"800","RPM");add(data,"ignition",30000,"on","");add(data,"guard",30000,"off","");
  add(data,"speed",60000,"20","km/h");add(data,"speed",120000,"0","km/h");add(data,"speed",210000,"25","km/h");add(data,"speed",270000,"0","km/h");add(data,"rpm",300000,"0","RPM");add(data,"ignition",300000,"off","");
  List<VehicleJournal.Event> events=VehicleJournal.derive(data,ids,0,360001);
  check(has(events,"Начало поездки")&&has(events,"Начало остановки")&&has(events,"Продолжение поездки")&&has(events,"Окончание поездки")&&has(events,"Двигатель запущен")&&has(events,"Двигатель остановлен")&&has(events,"Выключена охрана"));
  add(data,"connection",390000,"off","");add(data,"rpm",420000,"800","RPM");add(data,"connection",450000,"on","");add(data,"update",450000,Instant.ofEpochMilli(450000).toString(),"");
  check(!has(VehicleJournal.derive(data,ids,390000,480000),"Двигатель запущен"));
  System.out.println("Calendar and vehicle journal checks passed");
 }
}
