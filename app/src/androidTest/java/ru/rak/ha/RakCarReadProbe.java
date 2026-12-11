package ru.rak.ha;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Disposable synthetic RAK Car, real HTTPS and real dashboard; read-only. */
final class RakCarReadProbe {
    final Instrumentation i; final Context c;
    RakCarReadProbe(Instrumentation i,Context c){this.i=i;this.c=c;}
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    void ui(Runnable check){
        AtomicReference<Throwable> error=new AtomicReference<>();
        i.runOnMainSync(()->{try{check.run();}catch(Throwable e){error.set(e);}});
        if(error.get()!=null)throw new AssertionError("RAK Car UI",error.get());
    }
    void run(boolean stale)throws Exception{
        RakApiIdentity.Profile p=stale?RakApiProfiles.active(c):RakApiProfiles.pending(c);
        try(RakApiSession s=RakApiSession.connect(c,p)){
            if(!stale)RakApiProfiles.promote(c,p,s);
            JSONObject caps=s.capabilities();
            require(RakApiVehicle.available(caps,"vehicle_data_available")&&RakSensorCatalog.enabled(caps),"RAK Car read grant");
            require(!RakApiVehicle.available(caps,"commands_available"),"read only");
            JSONObject reply=s.stateExtended(),fields=reply.getJSONObject("fields"),battery=fields.getJSONObject("battery_voltage");
            require(stale?battery.isNull("value")&&"unavailable".equals(battery.optString("quality"))&&battery.getDouble("last_known_value")==13.1:battery.getDouble("value")==13.1&&"unverified".equals(battery.optString("quality"))&&!battery.has("last_known_value"),"RAK Car battery wire");
            require(stale?"unknown".equals(RakApiVehicle.value("battery_voltage",battery)):Double.parseDouble(RakApiVehicle.value("battery_voltage",battery))==13.1,"RAK Car Android decode");
            if(!stale)require(RakSensorCatalog.parse(reply).stream().anyMatch(x->x.id.equals("sensor.rak_extra_future_metric")&&Double.parseDouble(x.value)==42),"live dynamic catalog");
            JSONObject summary=RakTelemetrySummary.of(caps,fields,new JSONObject(),reply);
            require(summary.getBoolean("read_available")&&summary.getInt("state_fields")==34,"diagnostic counters");
            s.finish();
        }
        require(AppUpdates.prefs(c).edit().putBoolean("auto_check",false).putBoolean("auto_download",false).commit(),"disable updates");
        MainActivity a=(MainActivity)i.startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            AtomicBoolean ready=new AtomicBoolean();long until=SystemClock.elapsedRealtime()+25000;
            while(SystemClock.elapsedRealtime()<until){ui(()->ready.set(a.cloud.ready&&a.cloud.attached&&a.resumed));if(ready.get())break;Thread.sleep(150);}
            require(ready.get(),"RAK Car dashboard ready");
            ui(()->{
                CloudScreen cloud=a.cloud;cloud.render();String value=cloud.stateOf("sensor","battery_voltage");
                require(stale?"unknown".equals(value):Double.parseDouble(value)==13.1,"RAK Car live model");
                String slot=cloud.slotValue("battery_voltage",true);
                require(slot.contains("13,1")||slot.contains("13.1"),"RAK Car visible battery");
                require(!stale||cloud.displayStale(RakApiVehicle.id("battery_voltage")),"last-known clearly stale");
                require(cloud.command("autolaunch_on")==null&&!cloud.usableCommand(2),"read only dashboard");
                if(!stale){cloud.renderDashboard();require(cloud.dashboardRows.containsKey("sensor.rak_extra_future_metric"),"real extra row");}
            });
        }finally{i.runOnMainSync(a::finish);i.waitForIdleSync();}
    }
}
