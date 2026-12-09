package ru.rak.ha;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Real foreground Views and widget layouts on disposable Android, with synthetic HA only. */
final class RakPresentationProbe {
    private final Instrumentation instrumentation;
    private final Context context;

    RakPresentationProbe(Instrumentation instrumentation, Context context) {
        this.instrumentation=instrumentation;
        this.context=context;
    }
    interface Check { void run() throws Exception; }
    private static void require(boolean value,String label) {
        if(!value)throw new AssertionError(label);
    }
    private void ui(Check check)throws Exception {
        AtomicReference<Throwable> error=new AtomicReference<>();
        instrumentation.runOnMainSync(()->{
            try{check.run();}catch(Throwable failure){error.set(failure);}
        });
        if(error.get()!=null)throw new AssertionError("Presentation assertion",error.get());
    }
    void run(boolean restricted)throws Exception {
        // Pairing and legal acceptance have already been established by the synthetic harness.
        require(RakApiProfiles.configured(SecureStorage.prefs(context)),"paired");
        require(AppUpdates.prefs(context).edit().putBoolean("auto_check",false).putBoolean("auto_download",false).commit(),"disable updates");
        MainActivity a=(MainActivity)instrumentation.startActivitySync(
            new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            AtomicBoolean ready=new AtomicBoolean();
            long until=SystemClock.elapsedRealtime()+30000;
            while(SystemClock.elapsedRealtime()<until) {
                ui(()->ready.set(a.cloud.ready&&a.cloud.attached&&a.resumed&&"cloud".equals(a.page)));
                if(ready.get())break;
                Thread.sleep(200);
            }
            require(ready.get(),"dashboard live");
            ui(()->{
                CloudScreen c=a.cloud;
                require(c.diagram!=null&&c.actions!=null,"native dashboard");
                c.render();
                require(a.scenarioButton!=null&&a.serviceButton!=null&&a.scenarioButton.getParent()==a.serviceButton.getParent(),"adjacent header actions");
                require(a.scenarioButton.getVisibility()==(c.scenarios.available()?View.VISIBLE:View.GONE),"header respects scenario permissions");
                require("rak-v1:".equals(c.selected.substring(0,7)),"pair identity");
                require("on".equals(c.stateOf("binary_sensor","connection")),"synthetic connection");
                require(Double.parseDouble(c.stateOf("sensor","speed"))==0,"synthetic speed");
                require("unknown".equals(c.stateOf("binary_sensor","guard")),"unknown is not off");
                require("unknown".equals(c.stateOf("sensor","fuel_level")),"invalid is not zero");
                require(c.exactSensor("speed").equals(RakApiVehicle.id("speed")),"logical sensor");
                require(c.command("guard_off")==null,"ungranted guard action");
                require(c.command("autolaunch_on")!=null,"granted start action");
                double[] coords=c.mapCoordinates();
                if(restricted)require(coords==null,"revoked location not shown");
                else require(coords!=null&&coords[0]==52.0&&coords[1]==4.0,"synthetic map coordinates");
                if(c.entities.containsKey(RakApiVehicle.id("serial_no"))&&!restricted){
                    c.renderDashboard();
                    for(String key:RakApiVehicle.STATE)require(c.dashboardRows.containsKey(RakApiVehicle.id(key)),"state row "+key);
                    for(String key:RakApiVehicle.LOCATION)require(c.dashboardRows.containsKey(RakApiVehicle.id(key)),"location row "+key);
                    String serial=RakApiVehicle.id("serial_no"),speed=RakApiVehicle.id("speed"),hood=RakApiVehicle.id("hood");
                    require("On".equals(c.dashboardRows.get(RakApiVehicle.id("driver_seat_heating")).getText().toString()),"heating text");
                    require("—".equals(c.dashboardRows.get(hood).getText().toString()),"unavailable display");
                    require(!c.snapshot.values.containsKey(serial),"serial not cached");
                    c.p.edit().putStringSet(c.visibilityPref(),new java.util.HashSet<>(java.util.Arrays.asList(speed,RakApiVehicle.id("latitude")))).putBoolean(c.visibilityPref()+":hide_missing",true).commit();
                    c.renderDashboard();
                    require(!c.dashboardRows.containsKey(speed)&&!c.dashboardRows.containsKey(hood),"hidden rows");
                    require(c.mapCoordinates()!=null&&Double.parseDouble(c.stateOf("sensor","speed"))==0,"visibility does not alter live model");
                    require(c.command("autolaunch_on")!=null,"visibility does not alter command permission");
                    c.p.edit().remove(c.visibilityPref()).remove(c.visibilityPref()+":hide_missing").commit();
                    c.renderDashboard();
                    require(c.dashboardRows.containsKey(speed)&&c.dashboardRows.containsKey(hood),"restored rows");
                }
                c.publishWidget();
                SharedPreferences cache=context.getSharedPreferences(VehicleWidgets.CACHE,0);
                require(c.selected.equals(cache.getString("device","")),"widget source");
                require("0".equals(cache.getString("rpm",""))||"0.0".equals(cache.getString("rpm","")),"widget RPM");
                require(cache.getString("cmd_guard_off","").isEmpty(),"widget permission");
                require("v1".equals(cache.getString("cmd_autolaunch_on","")),"widget logical command");
                for(int kind=0;kind<VehicleWidgets.PROVIDERS.length;kind++){
                    View view=VehicleWidgets.layout(a,9000+kind,kind,kind<2?260:100,kind<2?240:100)
                            .apply(a,new FrameLayout(a));
                    require(view!=null,"widget layout "+kind);
                }
                if(!restricted){
                    // Exercise the real dashboard completion callback and buttons without starting a command worker.
                    String rpm=RakApiVehicle.id("rpm");
                    JSONObject saved=c.states.get(rpm);
                    String baseline=saved.optString("last_changed");
                    require(!baseline.isEmpty(),"command baseline");
                    a.dismissBanner();
                    try{
                        for(boolean changes:new boolean[]{false,true}){
                            RakCommandJob job=new RakCommandJob(c,"autolaunch_on",2);
                            c.rakCommand=job;c.beginAction(job.key);c.render();
                            require(c.pendingAction!=null&&WidgetCommand.appCommand.get(),"command waiting lock");
                            require(!c.usableCommand(2)&&!c.usableCommand(0),"both command groups locked");
                            LinearLayout buttons=(LinearLayout)c.actions.getChildAt(0);
                            require(buttons.getChildCount()==2&&!buttons.getChildAt(0).isEnabled()&&!buttons.getChildAt(1).isEnabled(),"both actual buttons disabled");
                            job.baseline=baseline;job.mayHaveExecuted=true;job.status="sent";
                            c.rakCommandFinished(job,"synthetic accepted");c.render();
                            require(c.pendingAction!=null&&WidgetCommand.appCommand.get()&&a.actionBanner==null,"sent is not success or failure");
                            if(changes){
                                String after=java.time.Instant.parse(baseline).plusMillis(1).toString();
                                JSONObject stale=new JSONObject(saved.toString()).put("state","800");
                                c.states.put(rpm,stale);c.checkAction();
                                require(c.pendingAction!=null&&a.actionBanner==null,"stale target not confirmation");
                                c.states.put(rpm,new JSONObject(stale.toString()).put("last_changed",after));c.checkAction();
                                require(c.pendingAction==null&&!WidgetCommand.appCommand.get()&&a.actionBanner!=null,"target observation success");
                                a.dismissBanner();c.states.put(rpm,saved);
                            }else{
                                c.actionTimeout.run();
                                require(c.pendingAction==null&&!WidgetCommand.appCommand.get()&&a.actionBanner==null,"silent timeout");
                            }
                            c.render();
                            require(c.completionGroup==0&&c.completionAt>0&&c.usableCommand(2),"completion animation and restored button");
                        }
                    }finally{c.states.put(rpm,saved);c.clearAction();a.dismissBanner();}
                }
                // Build an actual native scenario form; no mutation from this test.
                LinearLayout form=a.vertical();
                RakScenarioEditor editor=new RakScenarioEditor(c,form);
                LinearLayout spacing=a.vertical();
                android.widget.Button first=editor.button(spacing,"Первый",()->{});
                android.widget.Button second=editor.button(spacing,"Второй",()->{});
                require(((LinearLayout.LayoutParams)second.getLayoutParams()).topMargin>=a.dp(DesignTokens.GAP),"dynamic scenario button gap");
                require(((LinearLayout.LayoutParams)first.getLayoutParams()).width==-1,"scenario button width");
                editor.name.setText("Synthetic UI form");
                editor.at.setText("08:30");editor.days[0].setChecked(true);
                JSONObject spec=editor.spec();
                require("start".equals(spec.getString("action")),"form action");
                require("08:30".equals(spec.getJSONObject("trigger").getString("at")),"form time");
                require(spec.isNull("conditions"),"empty conditions");
                editor.triggerType.setSelection(4);editor.trigger(4);
                boolean missing=false;try{editor.spec();}catch(IllegalArgumentException invalid){missing=true;}
                require(missing,"reset trigger cannot be saved");
                editor.triggerType.setSelection(0);editor.trigger(0);
                RakScenarioEditor.Group group=editor.conditions;
                RakScenarioEditor.Leaf leaf=editor.new Leaf(group.children,group);group.nodes.add(leaf);group.refresh();
                LinearLayout header=(LinearLayout)leaf.box.getChildAt(0);
                require("Удалить проверку".contentEquals(header.getChildAt(1).getContentDescription()),"accessible removal cross");
                header.getChildAt(1).performClick();
                require(group.nodes.isEmpty()&&group.children.getChildCount()==0,"cross removes condition");
            });
            if(!restricted){
                AtomicReference<HistoryClient.Reader> reader=new AtomicReference<>();
                ui(()->{
                    require(HistoryScreen.sensorAllowed(a.cloud),"history availability");
                    reader.set(new HistoryClient.Reader(a.cloud,Collections.singletonList(RakApiVehicle.id("speed"))));
                });
                try(HistoryClient.Reader r=reader.get()){
                    AtomicReference<HistoryClient.Result> result=new AtomicReference<>();
                    AtomicReference<Exception> error=new AtomicReference<>();
                    CountDownLatch finished=new CountDownLatch(1);
                    long end=System.currentTimeMillis();
                    r.read(end-300000,end,true,(data,failure)->{result.set(data);error.set(failure);finished.countDown();});
                    require(finished.await(25,TimeUnit.SECONDS),"history completion");
                    require(error.get()==null&&result.get()!=null&&result.get().points.containsKey(RakApiVehicle.id("speed")),"logical history reader");
                }
            }
            // Exercise a live capability downgrade, including stale data included in a snapshot.
            ui(()->{
                CloudScreen c=a.cloud;
                if(!restricted){
                    HistoryScreen journal=new HistoryScreen(c,Collections.emptyList(),true,"Synthetic journal","");
                    c.history=journal;
                    require(journal.valid(),"journal before permission loss");
                }
                android.app.Dialog map=new android.app.Dialog(a);
                a.vehicleMapDialog=map;
                map.setOnDismissListener(d->{if(a.vehicleMapDialog==map)a.vehicleMapDialog=null;});
                map.show();
                JSONObject denied=new JSONObject().put("permissions",new org.json.JSONArray())
                        .put("vehicle_data_available",false).put("location_available",false)
                        .put("history_available",false).put("commands_available",false);
                JSONObject stale=new JSONObject().put("value",52).put("quality","unverified").put("unit","km/h");
                c.rakSnapshot(denied,new JSONObject().put("speed",stale),
                        new JSONObject().put("latitude",stale).put("longitude",stale),false,System.currentTimeMillis(),false);
                require(!map.isShowing(),"map dismissed after capability downgrade");
                require(c.history==null,"history closed after capability downgrade");
                require(c.mapCoordinates()==null&&c.exactSensor("speed").isEmpty(),"denied scopes ignored");
                require(c.command("autolaunch_on")==null,"command removed on downgrade");
                SharedPreferences cache=context.getSharedPreferences(VehicleWidgets.CACHE,0);
                require(cache.getString("cmd_autolaunch_on","").isEmpty(),"widget command cleared on downgrade");
                require(cache.getString("speed","").isEmpty(),"widget telemetry cleared on downgrade");
            });
        }finally{
            instrumentation.runOnMainSync(a::finish);
            instrumentation.waitForIdleSync();
        }
    }
}
