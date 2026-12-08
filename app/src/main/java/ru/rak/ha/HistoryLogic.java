package ru.rak.ha;

import java.math.BigDecimal;
import java.util.*;

/** Display-only transforms of recorded HA samples. No interpolation or persistence. */
final class HistoryLogic {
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
