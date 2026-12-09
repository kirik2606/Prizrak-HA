package ru.rak.ha;
import java.time.*;
import java.time.temporal.ChronoUnit;

/** Half-open local calendar intervals, no future dates and at most seven selected days. */
final class HistoryRange {
 final long start,end;final int days;
 HistoryRange(long start,long end,int days){this.start=start;this.end=end;this.days=days;}
 static HistoryRange rolling(long now){return new HistoryRange(now-86400000L,now,1);}
 static HistoryRange calendar(LocalDate first,LocalDate last,long now,ZoneId zone){
  LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();long count=ChronoUnit.DAYS.between(first,last)+1;
  if(count<1||count>7||last.isAfter(today))throw new IllegalArgumentException();
  long begin=first.atStartOfDay(zone).toInstant().toEpochMilli(),end=Math.min(now,last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli());
  return new HistoryRange(begin,Math.max(begin,end), (int)count);
 }
 static HistoryRange week(long now,ZoneId zone){LocalDate today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();return calendar(today.minusDays(6),today,now,zone);}
 String key(){return start+":"+end;}
}
