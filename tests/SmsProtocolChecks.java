package ru.rak.ha;
final class SmsProtocolChecks {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 static void reject(Runnable op){try{op.run();throw new AssertionError("accepted invalid SMS");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  check(SmsProtocol.commands(SmsProtocol.TEC).length==17);
  check(SmsProtocol.body(SmsProtocol.TEC,true,false,"1234","822#").equals("1234*822#"));
  check(SmsProtocol.body(SmsProtocol.TEC,true,true,"1234","823#").equals("1234#823#"));
  check(SmsProtocol.body(SmsProtocol.STAR,true,false,"4321","11").equals("4321 11"));
  check(SmsProtocol.body(SmsProtocol.STAR,false,false,"","21").equals("21"));
  check(SmsProtocol.body(SmsProtocol.ZONT,true,false,"123","Двигатель завести").equals("123 Двигатель завести"));
  check(SmsProtocol.body(SmsProtocol.ZONT,false,false,"","Состояние").equals("Состояние"));
  reject(()->SmsProtocol.body(SmsProtocol.STAR,true,false,"1234","822#"));
  reject(()->SmsProtocol.body(SmsProtocol.TEC,false,false,"","822#"));
  reject(()->SmsProtocol.body(SmsProtocol.ZONT,true,false,"","Состояние"));
  reject(()->SmsProtocol.body(SmsProtocol.PANDORA,true,false,"1234","123*"));
  check(SmsProtocol.commands(SmsProtocol.PANDORA).length==0);
  check(SmsProtocol.commands("unknown").length==0);
  check(SmsProtocol.commands(SmsProtocol.TEC)[12].confirmOnly);
  System.out.println("SMS protocol checks passed");
 }
}
