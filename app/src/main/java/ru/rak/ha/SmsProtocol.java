package ru.rak.ha;

/** Documented, model-bound SMS allowlist. No arbitrary command text or automatic retry. */
final class SmsProtocol {
 static final String TEC="tecel", STAR="starline_s96v2_e96v2", ZONT="zont_ztc", PANDORA="pandora_alarm";
 static final String[] IDS={TEC,STAR,ZONT,PANDORA};
 static final String[] LABELS={"Призрак (TEC)","StarLine S96 v2 / E96 v2 GSM","ZONT ZTC-200/300/700/800/900","Pandora / PanDECT (SMS не подтверждены)"};
 static final class Command {
  final int icon;final String label,shortLabel,code;final boolean confirmOnly,engineStart;
  Command(int icon,String label,String shortLabel,String code,boolean confirmOnly,boolean engineStart){
   this.icon=icon;this.label=label;this.shortLabel=shortLabel;this.code=code;this.confirmOnly=confirmOnly;this.engineStart=engineStart;
  }
  String warning(){return confirmOnly?" Блокировка только на безопасно остановленном автомобиле.":engineStart?" Не запускайте двигатель в закрытом помещении.":"";}
 }
 private static final Command[] TEC_COMMANDS={
  new Command(0,"Поставить на охрану","На охрану","822#",false,false),
  new Command(1,"Снять с охраны","Снять с охраны","823#",false,false),
  new Command(2,"Запустить или продлить работу двигателя","Автозапуск / продлить","835#",false,true),
  new Command(3,"Остановить автозапуск","Остановить автозапуск","836#",false,false),
  new Command(4,"Запуск с прогревом","Запуск с прогревом","834#",false,true),
  new Command(5,"Включить или продлить работу отопителя","Отопитель: вкл. / продлить","832#",false,false),
  new Command(6,"Выключить отопитель","Выключить отопитель","833#",false,false),
  new Command(7,"Открыть багажник","Открыть багажник","828#On",false,false),
  new Command(8,"Поиск автомобиля","Поиск автомобиля","827#On",false,false),
  new Command(9,"Остановить поиск","Остановить поиск","827#Off",false,false),
  new Command(10,"Включить тревогу","Включить тревогу","824#On",false,false),
  new Command(11,"Выключить тревогу","Выключить тревогу","824#Off",false,false),
  new Command(12,"Включить блокировку","Включить блокировку","825#On",true,false),
  new Command(13,"Выключить блокировку","Выключить блокировку","825#Off",false,false),
  new Command(14,"Включить сервисный режим","Сервисный режим: вкл.","829#On",false,false),
  new Command(15,"Выключить сервисный режим","Сервисный режим: выкл.","829#Off",false,false),
  new Command(16,"Баланс SIM-карты","Баланс SIM","842#",false,false),
 };
 // https://help.starline.ru/books/starline-s96v2-e96v2-gsm/page/komandy-upravleniia-po-gsm
 private static final Command[] STAR_COMMANDS={
  new Command(0,"Поставить на охрану","На охрану","11",false,false),
  new Command(1,"Снять с охраны","Снять с охраны","10",false,false),
  new Command(2,"Запустить двигатель","Автозапуск","21",false,true),
  new Command(3,"Остановить двигатель","Остановить автозапуск","20",false,false),
  new Command(5,"Включить подогреватель","Подогреватель: вкл.","221",false,false),
  new Command(6,"Выключить подогреватель","Подогреватель: выкл.","220",false,false),
  new Command(8,"Запросить координаты автомобиля","Координаты","40",false,false),
  new Command(16,"Запросить состояние автомобиля","Состояние","41",false,false),
  new Command(16,"Запросить состояние GSM и баланс","GSM и баланс","45",false,false)
 };
 // https://support.microline.ru/index.php/Инструкция_по_эксплуатации_ZONT_ZTC
 private static final Command[] ZONT_COMMANDS={
  new Command(0,"Поставить на охрану","На охрану","Режим охраны вкл",false,false),
  new Command(1,"Снять с охраны","Снять с охраны","Режим охраны выкл",false,false),
  new Command(2,"Запустить двигатель","Автозапуск","Двигатель завести",false,true),
  new Command(3,"Остановить автозапуск","Остановить автозапуск","Двигатель заглушить",false,false),
  new Command(8,"Запросить местоположение","Координаты","Местоположение",false,false),
  new Command(16,"Запросить состояние автомобиля","Состояние","Состояние",false,false)
 };
 private SmsProtocol(){}
 static Command[] commands(String model){
  if(TEC.equals(model))return TEC_COMMANDS.clone();
  if(STAR.equals(model))return STAR_COMMANDS.clone();
  if(ZONT.equals(model))return ZONT_COMMANDS.clone();
  return new Command[0];
 }
 static String name(String model){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(model))return LABELS[i];return "Не выбрана";}
 static int index(String model,String code){Command[] list=commands(model);for(int i=0;i<list.length;i++)if(list[i].code.equals(code))return i;return -1;}
 static boolean optionalPassword(String model){return STAR.equals(model)||ZONT.equals(model);}
 static boolean validPassword(String model,boolean usePassword,String password){
  if(password==null||commands(model).length==0)return false;
  if(!usePassword)return optionalPassword(model)&&password.isEmpty();
  if(TEC.equals(model)||STAR.equals(model))return password.matches("[0-9]{4}");
  return ZONT.equals(model)&&password.matches("[^\\s\\p{Cntrl}]{1,32}");
 }
 static String body(String model,boolean usePassword,boolean legacy,String password,String code){
  if(index(model,code)<0||!validPassword(model,usePassword,password))throw new IllegalArgumentException("Invalid SMS command or credentials");
  if(TEC.equals(model))return password+(legacy?"#":"*")+code;
  return usePassword?password+" "+code:code;
 }
}
