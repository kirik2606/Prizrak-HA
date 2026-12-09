package ru.rak.ha;

import android.os.SystemClock;
import org.json.JSONObject;

/** Explicit foreground action. Cancellation closes the only channel; uncertain execute is never retried. */
final class RakCommandJob implements AutoCloseable {
    final CloudScreen c;
    final RakApiVehicle.Access access;
    final String key,action;
    final int expected;
    final long expires=SystemClock.elapsedRealtime()+30000;
    volatile boolean cancelled;
    private volatile RakApiSession session;
    RakCommandJob(CloudScreen c,String key,int expected){
        this.c=c;this.key=key;this.expected=expected;action=RakApiVehicle.action(key);
        access=new RakApiVehicle.Access(c.a,c.selected);
    }
    boolean valid(){return !cancelled&&access.current()&&SystemClock.elapsedRealtime()<expires&&!SecureStorage.deviceLocked(c.a);}
    void start(){new Thread(this::run,"rak-command").start();}
    private void run(){
        String message="Команда отменена до отправки";boolean executing=false;
        try(RakApiSession s=access.connect()){
            session=s;if(!valid())return;
            JSONObject caps=s.capabilities();
            if(!RakApiVehicle.permittedCommand(caps,action)||!RakApiVehicle.available(caps,"vehicle_data_available")){message="Нет разрешения на команду";return;}
            JSONObject fields=RakApiVehicle.fields(s.state());
            String guard=RakApiVehicle.value("guard",fields.optJSONObject("guard"));
            int rpm=VehicleSafety.rpm(RakApiVehicle.value("rpm",fields.optJSONObject("rpm")));
            int actual=expected<2?("on".equals(guard)?1:"off".equals(guard)?0:-1):rpm<0?-1:rpm>0?3:2;
            if(!"on".equals(RakApiVehicle.value("connection",fields.optJSONObject("connection")))||actual!=expected){
                message="Состояние HA изменилось · выберите действие заново";return;
            }
            if(!Boolean.TRUE.equals(s.commandCheck(action).opt("available"))){message="Сервер не разрешает команду";return;}
            if(!valid())return;
            RakApiSession.Offer offer=s.prepareConfirmedCommand(action,true);
            if(!valid())return;
            executing=true;JSONObject result=s.executeConfirmedCommand(offer,true);
            message=RakApiVehicle.result(result);
            if("unknown".equals(result.optString("status"))&&result.has("attempt_id")&&valid()){
                try{message=RakApiVehicle.result(s.commandStatus(action,result.getString("attempt_id")));}catch(Exception ignored){}
            }
        }catch(Exception e){message=executing?"Результат неизвестен · не повторяйте команду":"Команда не отправлена · проверьте подключение";}
        finally{
            session=null;final String result=message;
            synchronized(WidgetCommand.lock){WidgetCommand.appCommand.set(false);}
            c.ui.post(()->c.rakCommandFinished(this,result));
        }
    }
    @Override public void close(){cancelled=true;RakApiSession s=session;if(s!=null)s.close();}
}
