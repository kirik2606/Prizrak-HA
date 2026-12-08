package ru.rak.ha;

import java.math.BigDecimal;
import java.util.*;

/** Display-only transforms of recorded HA samples. No interpolation or persistence. */
final class HistoryLogic {
 static String nativeUnit(String key){switch(key){case "odometer":return "km";case "battery_voltage":return "V";case "fuel_level":return "L";case "rpm":return "RPM";case "temperature":case "outside_temperature":case "engine_temperature":return "°C";case "speed":case "gnss_speed":return "km/h";case "gsm_level":return "%";case "altitude":return "m";case "latitude":case "longitude":case "azimuth":return "°";default:return "";}}
 static final class Point {
  final long time; final String state,unit;
  Point(long t,String s,String u){time=t;state=s==null?"":s;unit=u==null?"":u;}
  BigDecimal number(){try{BigDecimal n=new BigDecimal(state);return Double.isFinite(n.doubleValue())?n:null;}catch(RuntimeException e){return null;}}
  boolean known(){return !state.isEmpty()&&!Arrays.asList("unknown","unavailable","null").contains(state.toLowerCase(Locale.ROOT));}
 }
 static boolean equal(Point a,Point b){BigDecimal x=a.number(),y=b.number();return x!=null&&y!=null&&a.unit.equals(b.unit)&&x.compareTo(y)==0;}
 static List<Point> compress(List<Point> input){
  ArrayList<Point> out=new ArrayList<>();int i=0;
  while(i<input.size()){
   Point first=input.get(i);int j=i+1;
   while(j<input.size()&&input.get(j).time>input.get(j-1).time&&equal(first,input.get(j)))j++;
   out.add(first);if(j>i+1)out.add(input.get(j-1));i=j;
  }return out;
 }
 /** One bucket per selected interval; empty/unknown buckets remain gaps.
  * HA state is held until the next sample, bounded by the bucket. No extrapolation before first sample. */
 static final class Bucket {
  final long from,to; double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY,weighted=0,weight=0,last;
  int count;boolean gap;
  Bucket(long from,long to){this.from=from;this.to=to;}
  void add(double n,long duration){min=Math.min(min,n);max=Math.max(max,n);last=n;count++;if(duration>0){weighted+=n*duration;weight+=duration;}}
  double mean(){return weight>0?weighted/weight:last;}
 }
 static List<Bucket> aggregate(List<Point> input,long start,long end,int days,java.time.ZoneId zone){
  ArrayList<Bucket> out=new ArrayList<>();long from=start;
  while(from<end&&out.size()<(days==1?24:days)){
   long next=days==1?from+3600000L:java.time.Instant.ofEpochMilli(from).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
   long to=Math.min(end,next);if(to<=from)break;out.add(new Bucket(from,to));from=to;
  }
  int j=0;for(int i=0;i<input.size()&&j<out.size();i++){
   Point point=input.get(i);if(point.time>end)break;
   long until=i+1<input.size()?Math.min(end,input.get(i+1).time):end;
   if(until<start)continue;
   long cursor=Math.max(start,point.time);BigDecimal n=point.number();
   while(j+1<out.size()&&cursor>=out.get(j).to)j++;
   for(int k=j;k<out.size();k++){
    Bucket b=out.get(k);long a=Math.max(cursor,b.from),z=Math.min(until,b.to);
    if(z>a||point.time>=b.from&&point.time<b.to&&point.time==until||point.time==end&&b.to==end){
     if(n==null)b.gap=true;else b.add(n.doubleValue(),Math.max(0,z-a));
    }
    if(until<=b.to)break;
   }
  }
  return out;
 }
 static final class Event {
  final long time;final boolean engine,on;
  Event(long t,boolean e,boolean v){time=t;engine=e;on=v;}
 }
 static List<Event> transitions(List<Point> input,boolean engine){
  ArrayList<Event> out=new ArrayList<>();int before=-1;long previous=Long.MIN_VALUE;String previousUnit=null;
  for(Point p:input){
   int next=-1;
   if(engine){BigDecimal n=p.number();if(n!=null&&n.signum()>=0)next=n.signum()>0?1:0;}
   else if("on".equals(p.state))next=1;else if("off".equals(p.state))next=0;
   if(before>=0&&next>=0&&before!=next&&p.time>previous&&(!engine||p.unit.equals(previousUnit)))out.add(new Event(p.time,engine,next==1));
   before=next;previous=p.time;previousUnit=p.unit;
  }return out;
 }
}
