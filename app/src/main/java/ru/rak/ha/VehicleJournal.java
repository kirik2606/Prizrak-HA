package ru.rak.ha;
import java.util.*;
import java.time.Instant;

/** Read-only journal. HA-derived events are observations, not the vendor's archive. */
final class VehicleJournal {
 static final int ALL=0,GUARD=1,ENGINE=2,TRIPS=3,OTHER=4;
 static final long FRESH=120000L,STOP=60000L;
 static final class Event {
  final long time;final int category;final String text;final boolean positive;
  Event(long time,int category,String text,boolean positive){this.time=time;this.category=category;this.text=text;this.positive=positive;}
 }
 static int category(String type){
  switch(type){case "GuardOn":case "GuardOff":case "Alarm":return GUARD;case "Autolaunch":return ENGINE;
  case "BeginTrack":case "EndTrack":case "TrackContinuation":case "BeginStopOver":case "EndStopOver":case "BeginParking":case "EndParking":return TRIPS;
  default:return OTHER;}
 }
 static boolean excluded(String type){return type.toLowerCase(Locale.ROOT).startsWith("gsm");}
 static boolean positive(String type,String label){return !type.equals("GuardOff")&&!type.equals("BeginStopOver")&&!type.equals("EndTrack")&&!label.toLowerCase(Locale.ROOT).contains("выключен");}
 static final class Sample {final String key;final HistoryLogic.Point point;Sample(String k,HistoryLogic.Point p){key=k;point=p;}}
 static int binary(HistoryLogic.Point p){return p==null?-1:"on".equals(p.state)?1:"off".equals(p.state)?0:-1;}
 static int rpm(HistoryLogic.Point p){if(p==null||p.number()==null||p.number().signum()<0)return -1;return p.number().signum()==0?0:1;}
 static int motion(HistoryLogic.Point p){if(p==null||p.number()==null)return -1;double n=p.number().doubleValue();String u=p.unit.toLowerCase(Locale.ROOT);if(u.equals("m/s")||u.equals("м/с"))n*=3.6;else if(u.equals("mph")||u.equals("mi/h"))n*=1.609344;else if(!u.isEmpty()&&!u.equals("km/h")&&!u.equals("км/ч"))return -1;return n<0?-1:n<=1?0:n>=5?1:2;}
 static long timestamp(HistoryLogic.Point p){if(p==null||!p.known())return Long.MIN_VALUE;try{return Instant.parse(p.state).toEpochMilli();}catch(Exception e){try{return java.time.OffsetDateTime.parse(p.state).toInstant().toEpochMilli();}catch(Exception ignored){return Long.MIN_VALUE;}}}
 static boolean fresh(long t,long sample){return sample!=Long.MIN_VALUE&&sample<=t&&t-sample<=FRESH;}
 static List<Event> derive(Map<String,List<HistoryLogic.Point>> data,Map<String,String> ids,long start,long end){
  ArrayList<Sample> samples=new ArrayList<>();for(Map.Entry<String,String> e:ids.entrySet())for(HistoryLogic.Point p:data.getOrDefault(e.getValue(),Collections.emptyList()))if(p.time<=end)samples.add(new Sample(e.getKey(),p));
  samples.sort(Comparator.comparingLong(s->s.point.time));Map<String,HistoryLogic.Point> state=new HashMap<>();ArrayList<Event> out=new ArrayList<>();int beforeGuard=-1,beforeRpm=-1,trip=-1;long previous=Long.MIN_VALUE,stopped=-1,moving=-1;boolean parked=false;Set<String> pressedEvents=new HashSet<>();
  for(int i=0;i<samples.size();){long t=samples.get(i).point.time;Set<String> changed=new HashSet<>();boolean syntheticGap=false;
   while(i<samples.size()&&samples.get(i).point.time==t){Sample s=samples.get(i++);state.put(s.key,s.point);if(!s.point.synthetic)changed.add(s.key);else if(!s.point.known()&&Arrays.asList("speed","gnss","rpm","ignition","connection","exchange","update","guard").contains(s.key))syntheticGap=true;}
   boolean connected=ids.containsKey("connection")?binary(state.get("connection"))==1:true;
   long heartbeat=timestamp(state.get("exchange"));if(heartbeat==Long.MIN_VALUE)heartbeat=timestamp(state.get("update"));
   // No event across an outage, unavailable state or a gap longer than the observation window.
   boolean observedHeartbeat=heartbeat!=Long.MIN_VALUE;
   boolean continuous=connected&&!syntheticGap&&previous!=Long.MIN_VALUE&&t-previous<=FRESH;
   boolean transitionsContinuous=connected&&!syntheticGap&&previous!=Long.MIN_VALUE&&(!observedHeartbeat||continuous);
   if(!transitionsContinuous){beforeGuard=beforeRpm=-1;}
   if(!continuous){trip=-1;stopped=moving=-1;parked=false;}
   int guard=binary(state.get("guard")),engine=rpm(state.get("rpm")),ignition=binary(state.get("ignition"));
   boolean live=connected&&(!observedHeartbeat||fresh(t,heartbeat));
   if(t>=start&&live&&transitionsContinuous){
    if(changed.contains("guard")&&beforeGuard>=0&&guard>=0&&beforeGuard!=guard)out.add(new Event(t,GUARD,guard==1?"Включена охрана":"Выключена охрана",guard==1));
    if(changed.contains("rpm")&&beforeRpm>=0&&engine>=0&&beforeRpm!=engine)out.add(new Event(t,ENGINE,engine==1?"Двигатель запущен":"Двигатель остановлен",engine==1));
   }
   for(String k:new String[]{"launch","stop"})if(t>=start&&changed.contains(k)){HistoryLogic.Point p=state.get(k);long pressed=timestamp(p);if(pressed>=start&&pressed<end&&Math.abs(pressed-t)<=FRESH&&pressedEvents.add(k+":"+pressed))out.add(new Event(pressed,ENGINE,k.equals("launch")?"Команда автозапуска через HA":"Команда остановки автозапуска через HA",k.equals("launch")));}
   beforeGuard=live?guard:-1;beforeRpm=live?engine:-1;
   HistoryLogic.Point speed=state.get("speed");int motion=motion(speed);if(motion<0&&binary(state.get("gps"))==1){speed=state.get("gnss");motion=motion(speed);}
   boolean motionFresh=live&&speed!=null&&(fresh(t,speed.time)||fresh(t,heartbeat));
   if(!motionFresh||!continuous||motion<0||engine<0&&ignition<0){trip=motionFresh&&motion==0&&(engine>=0||ignition>=0)?0:-1;stopped=moving=-1;parked=trip==0&&(engine==0&&ignition!=1||ignition==0&&engine!=1);previous=t;continue;}
   if(motion==1){stopped=-1;if(moving<0&&(changed.contains("speed")||changed.contains("gnss")))moving=t;
    if(trip==0&&moving>=0&&t-moving>=10000&&t>=start){out.add(new Event(moving,TRIPS,"Начало поездки (по датчикам)",true));if(parked)out.add(new Event(moving,TRIPS,"Окончание стоянки (по датчикам)",true));trip=1;parked=false;}
    else if(trip==2&&moving>=0&&t>=start){out.add(new Event(t,TRIPS,"Продолжение поездки (по датчикам)",true));trip=1;}
   }else if(motion==0){moving=-1;if(stopped<0)stopped=t;
    boolean off=engine==0&&ignition!=1||ignition==0&&engine!=1;
    if(trip<0){trip=0;parked=off;}
    else if((trip==1||trip==2)&&off){if(t>=start){out.add(new Event(t,TRIPS,"Окончание поездки (по датчикам)",false));out.add(new Event(t,TRIPS,"Начало стоянки (по датчикам)",false));}trip=0;parked=true;}
    else if(trip==1&&t-stopped>=STOP){if(stopped>=start)out.add(new Event(stopped,TRIPS,"Начало остановки (по датчикам)",false));trip=2;}
   }
   previous=t;
  }
  out.removeIf(e->e.time<start||e.time>=end);out.sort((a,b)->Long.compare(b.time,a.time));return out;
 }
}
