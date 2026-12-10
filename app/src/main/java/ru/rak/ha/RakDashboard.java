package ru.rak.ha;

import android.os.SystemClock;
import org.json.JSONObject;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Iterator;

/** One foreground live feed. Each renewed channel is authenticated and starts with a new snapshot. */
final class RakDashboard implements AutoCloseable {
    final CloudScreen c;
    final RakApiVehicle.Access access;
    private volatile boolean cancelled;
    private volatile RakApiSession session;
    private final AtomicBoolean refresh=new AtomicBoolean();
    RakDashboard(CloudScreen c) { this.c=c; access=new RakApiVehicle.Access(c.a,c.selected); }
    void start() { new Thread(this::run,"rak-live").start(); }
    void refresh() { refresh.set(true); }
    boolean current() { return !cancelled && access.current(); }
    private void check() throws IOException { if(!current())throw new IOException("RAK feed cancelled"); }
    private void post(JSONObject caps,JSONObject state,JSONObject location,boolean external,boolean full)throws Exception{
        JSONObject cp=new JSONObject(caps.toString()), st=new JSONObject(state.toString()), lo=new JSONObject(location.toString());
        long received=System.currentTimeMillis();
        c.ui.post(()->{if(current()&&c.rakLive==this&&c.active)c.rakSnapshot(cp,st,lo,external,received,full);});
    }
    private JSONObject subscribe(RakApiSession s,String scope)throws Exception{
        check();JSONObject snap=s.subscribe(scope);
        if(!"snapshot".equals(snap.opt("kind"))||!scope.equals(snap.opt("scope"))||!(snap.opt("sequence") instanceof Integer)||snap.getInt("sequence")!=0)
            throw new java.security.GeneralSecurityException("Invalid subscription snapshot");
        return RakApiVehicle.fields(snap);
    }
    private void run(){
        try{
            while(current()){
                refresh.set(false);
                try(RakApiSession s=access.connect()){
                    session=s;check();
                    long until=SystemClock.elapsedRealtime()+180000;
                    JSONObject caps=s.capabilities();
                    boolean stateAllowed=RakApiVehicle.available(caps,"vehicle_data_available");
                    boolean locationAllowed=RakApiVehicle.available(caps,"location_available");
                    boolean events=RakApiVehicle.available(caps,"events_available");
                    JSONObject state=stateAllowed?RakApiVehicle.fields(s.state()):new JSONObject();
                    JSONObject location=locationAllowed?RakApiVehicle.fields(s.location()):new JSONObject();
                    post(caps,state,location,s.external(),true);
                    int requests=3;
                    boolean locationNext=false;
                    while(current()&&!refresh.getAndSet(false)&&requests<42&&SystemClock.elapsedRealtime()<until){
                        if(!events||(!stateAllowed&&!locationAllowed)){
                            for(int i=0;i<20&&current()&&!refresh.get();i++)Thread.sleep(250);
                            check();if(refresh.get())break;
                            JSONObject next=s.capabilities();requests++;
                            if(!next.toString().equals(caps.toString())){
                                post(next,RakApiVehicle.available(next,"vehicle_data_available")?state:new JSONObject(),
                                        RakApiVehicle.available(next,"location_available")?location:new JSONObject(),s.external(),false);
                                break;
                            }
                            state=stateAllowed?RakApiVehicle.fields(s.state()):new JSONObject();
                            location=locationAllowed?RakApiVehicle.fields(s.location()):new JSONObject();requests+=2;
                            post(caps,state,location,s.external(),true);
                            continue;
                        }
                        boolean useLocation=locationAllowed&&(!stateAllowed||locationNext);
                        locationNext=!locationNext;
                        String scope=useLocation?"location":"state";
                        JSONObject fields=subscribe(s,scope);requests++;
                        if(useLocation)location=fields;else state=fields;
                        post(caps,state,location,s.external(),false);
                        int sequence=0;
                        long rotate=SystemClock.elapsedRealtime()+12000;
                        while(current()&&!refresh.get()&&requests<42&&SystemClock.elapsedRealtime()<until&&SystemClock.elapsedRealtime()<rotate){
                            check();JSONObject update=s.events();requests++;
                            String kind=update.optString("kind");
                            if(!scope.equals(update.opt("scope"))||!(update.opt("sequence") instanceof Integer))throw new java.security.GeneralSecurityException("Invalid event scope");
                            int next=update.getInt("sequence");
                            if("delta".equals(kind)&&next==sequence+1){
                                JSONObject patch=RakApiVehicle.fields(update);
                                for(Iterator<String> keys=patch.keys();keys.hasNext();){String key=keys.next();fields.put(key,patch.get(key));}
                                sequence=next;
                                post(caps,state,location,s.external(),false);
                            }else if(!"idle".equals(kind)||next!=sequence)throw new java.security.GeneralSecurityException("Invalid event sequence");
                            if("idle".equals(kind))post(caps,state,location,s.external(),false);
                            Thread.sleep(150);
                        }
                        check();s.unsubscribe();requests++;
                        // Refresh rights regularly, not only on channel renewal.
                        JSONObject nextCaps=s.capabilities();requests++;
                        if(!nextCaps.toString().equals(caps.toString())){
                            post(nextCaps,RakApiVehicle.available(nextCaps,"vehicle_data_available")?state:new JSONObject(),
                                    RakApiVehicle.available(nextCaps,"location_available")?location:new JSONObject(),s.external(),false);
                            break;
                        }
                    }
                    if(current())s.finish();
                }finally{session=null;}
            }
        }catch(Exception e){
            if(!current())return;
            boolean denied=e instanceof RakApiTransport.Refused&&((RakApiTransport.Refused)e).forbidden;
            boolean security=e instanceof java.security.GeneralSecurityException
                    ||e instanceof RakApiTransport.ConnectFailure&&((RakApiTransport.ConnectFailure)e).kind!=RakApiTransport.Failure.NETWORK;
            String message=SecureStorage.needsAuth(e)||e instanceof SecureStorage.MigrationRequired?SecureStorage.error(e):
                    denied?"Доступ RAK HA отклонён · проверьте разрешение в HA":
                    RakConnectionLog.explanation(e,security?"Не удалось подтвердить защищённое соединение RAK HA":"Нет связи с RAK HA");
            c.ui.post(()->{if(current()&&c.rakLive==this)c.rakFailure(message,denied||security||SecureStorage.needsAuth(e),denied);});
        }
    }
    @Override public void close(){cancelled=true;RakApiSession s=session;if(s!=null)s.close();}
}
