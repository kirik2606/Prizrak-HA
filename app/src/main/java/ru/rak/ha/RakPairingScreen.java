package ru.rak.ha;

import android.text.InputType;
import android.widget.*;
import org.json.JSONObject;

/** The existing settings page; no HA token, Wi-Fi name, or plaintext invitation is persisted. */
final class RakPairingScreen {
    final CloudScreen c;
    MainActivity a(){return c.a;}
    volatile int generation;
    volatile String code="";
    final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();
    RakQrScanner scanner; Button scanButton;
    TextView qrStatus; ProgressBar qrProgress; Button qrPair; EditText qrInput;
    RakPairingScreen(CloudScreen c){this.c=c;}
    void cancel(){generation++;RakQrScanner old=scanner;scanner=null;scanButton=null;if(old!=null)old.close();}
    boolean current(int g){return generation==g&&a().resumed&&!a().gate.locked&&"cloud_settings".equals(a().page)&&!OnlineSettings.direct(c.p);}
    interface Operation { void run(int g)throws Exception; }
    void work(Button button,Operation operation,Runnable success){work(button,operation,success,null,null,()->{});}
    void work(Button button,Operation operation,Runnable success,TextView status,ProgressBar progress,Runnable finished){
        if(!busy.compareAndSet(false,true)){a().notice("Дождитесь завершения предыдущей операции");return;}
        int g=++generation;button.setEnabled(false);if(progress!=null)progress.setVisibility(android.view.View.VISIBLE);
        new Thread(()->{
            Exception error=null;
            try{operation.run(g);}catch(Exception e){error=e;}finally{busy.set(false);}
            final Exception failure=error;
            c.ui.post(()->{
                if(!current(g))return;
                button.setEnabled(true);if(progress!=null)progress.setVisibility(android.view.View.GONE);finished.run();
                if(failure==null)success.run();
                else {
                    String message=SecureStorage.needsAuth(failure)?SecureStorage.error(failure):
                        failure instanceof RakApiProfiles.AddressFailure?((RakApiProfiles.AddressFailure)failure).result+"\nНастройки не сохранены":
                        failure instanceof RakApiTransport.Refused&&((RakApiTransport.Refused)failure).forbidden?"Доступ ещё не одобрен или отозван в HA":
                        RakConnectionLog.explanation(failure,"Не удалось выполнить операцию RAK HA. Проверьте адрес, QR и разрешения.");
                    if(status!=null)status.setText(message);else a().notice(message);
                }
            });
        },"rak-pair-settings").start();
    }
    Button button(String text,boolean primary,Runnable action){
        Button b=a().button(text,primary);a().root.addView(b);b.setOnClickListener(v->action.run());return b;
    }
    ProgressBar progress(){ProgressBar p=new ProgressBar(a(),null,android.R.attr.progressBarStyleHorizontal);p.setIndeterminate(true);p.setVisibility(android.view.View.GONE);a().root.addView(p,new LinearLayout.LayoutParams(-1,a().dp(4)));return p;}
    void show(){
        MainActivity a=a();a.base("cloud_settings","Home Assistant","RAK HA Integration 2.0.0 · HTTPS API v2");
        a.settingsBack(()->OnlineSettings.show(a));
        int intro=a.root.getChildCount();
        a.root.addView(a.text("Создайте приглашение QR v2 в RAK HA Integration 2.0.0. Для существующей пары обновите адрес, не удаляя ключ телефона. Сопряжение требует подтверждения администратора HA. Приложение не использует долгосрочный токен.",14,MainActivity.MUTED));
        if(SecureStorage.present(c.p,SecureStorage.Kind.HA))a.root.addView(a.text("Старое подключение сохранено до успешного подтверждения нового. Оно не используется для запросов.",14,MainActivity.WARN));
        a.wrapCard(intro,"Подключение",R.drawable.ic_guard_status);
        int vehicle=a.root.getChildCount();
        EditText alias=c.field("Название автомобиля","Автомобиль",c.p.getString("cloud_name",""),InputType.TYPE_CLASS_TEXT);
        button("Сохранить название",false,()->{c.p.edit().putString("cloud_name",alias.getText().toString().trim()).apply();a.notice("Название сохранено");});
        a.wrapCard(vehicle,"Автомобиль",R.drawable.ic_nav_car);
        if(RakApiProfiles.configured(c.p)){
            int start=a.root.getChildCount();
            a.root.addView(a.text("Сопряжение сохранено · при смене IP или порта укажите новый HTTPS-адрес",16,MainActivity.TEXT));
            EditText local=c.field("Локальный адрес","https://192.168.1.100:PORT","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            EditText external=c.field("Внешний HTTPS-адрес","https://ha.example.org","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            Button save=a.button("Проверить и сохранить адреса",true);a.root.addView(save);save.setEnabled(false);local.setEnabled(false);external.setEnabled(false);
            work(save,g->{RakApiIdentity.Profile p=RakApiProfiles.active(a);if(p==null)throw new IllegalStateException();c.ui.post(()->{if(current(g)){local.setText(p.local);external.setText(p.external);local.setEnabled(true);external.setEnabled(true);}});},()->save.setEnabled(true));
            ProgressBar addressProgress=progress();
            TextView addressStatus=a.text("",14,MainActivity.MUTED);a.root.addView(addressStatus);
            save.setOnClickListener(v->{if(busy.get()||!local.isEnabled()||!external.isEnabled()||!OnlineSettings.canSwitch(a))return;
                String l=local.getText().toString().trim(),e=external.getText().toString().trim();
                c.pause();local.setEnabled(false);external.setEnabled(false);addressStatus.setText("Проверяем адреса…");
                work(save,g->{if(!current(g))throw new IllegalStateException();RakApiProfiles.editAddresses(a,l,e,()->current(g));},
                    ()->{addressStatus.setText("Адреса проверены и сохранены"+(l.isEmpty()?" · локальный не указан":"")+(e.isEmpty()?" · внешний не указан":""));c.resetSource();if(a.resumed)c.resume();},
                    addressStatus,addressProgress,()->{local.setEnabled(true);external.setEnabled(true);});
            });
            a.wrapCard(start,"Адреса · автоматически по доступности",R.drawable.ic_signal);
            diagnosticButtons(local,external);
            int manage=a.root.getChildCount();
            Button forget=a.button("Удалить сопряжение",false);a.root.addView(forget);forget.setOnClickListener(v->new UiDialog(a).setTitle("Удалить локальное сопряжение?").setMessage("Отзовите доступ этого устройства также в HA.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->{
                if(busy.get()||!OnlineSettings.canSwitch(a))return;c.pause();
                work(forget,g->{if(current(g))RakApiProfiles.forgetActive(a);},()->{DashboardSnapshot.clearSource(a,false);c.resetSource();VehicleWidgets.clear(a);show();});
            }).show());
            a.wrapCard(manage,"Управление подключением",R.drawable.ic_nav_settings);
        }
        if(!RakApiProfiles.configured(c.p))diagnosticButtons(null,null);
        if(RakApiProfiles.awaitingApproval(c.p)){
            int pending=a.root.getChildCount();
            a.root.addView(a.text(code.isEmpty()?"Ожидается подтверждение администратора HA. Если код сравнения потерян, отмените сопряжение и создайте новый QR.":"Сравните код с HA: "+code,18,MainActivity.TEXT));
            Button confirm=a.button("Проверить подтверждение в HA",true);a.root.addView(confirm);
            confirm.setOnClickListener(v->{if(busy.get()||!OnlineSettings.canSwitch(a))return;c.pause();work(confirm,g->{
                RakApiIdentity.Profile p=RakApiProfiles.pending(a);if(p==null||!current(g))throw new IllegalStateException();
                try(RakApiSession s=RakApiSession.connect(a,p)){RakApiProfiles.promote(a,p,s,()->current(g));}
            },()->{code="";DashboardSnapshot.clearSource(a,false);c.resetSource();VehicleWidgets.clear(a);if(a.resumed)c.resume();c.show();});});
            Button cancel=a.button("Отменить ожидающее сопряжение",false);a.root.addView(cancel);
            cancel.setOnClickListener(v->work(cancel,g->{if(current(g))RakApiProfiles.cancelPending(a);},()->{code="";show();}));
            a.wrapCard(pending,"Подтверждение сопряжения",R.drawable.ic_lock);
        }else{
            int start=a.root.getChildCount();
            scanButton=button("Сканировать QR камерой",true,this::requestScan);
            qrProgress=progress();qrStatus=a.text("",14,MainActivity.MUTED);a.root.addView(qrStatus);
            a.root.addView(a.text("Или вставьте содержимое QR вручную",13,MainActivity.MUTED));
            EditText qr=new EditText(a);qr.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            qr.setHint("Содержимое QR-приглашения");qr.setSaveEnabled(false);qr.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
            qr.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);qr.setMaxLines(5);a.styleField(qr);a.root.addView(qr);
            Button pair=a.button("Подключить / обновить адрес по QR",true);a.root.addView(pair);
            qrPair=pair;qrInput=qr;
            pair.setOnClickListener(v->{if(busy.get()||!OnlineSettings.canSwitch(a))return;String raw=qr.getText().toString();qr.setText("");begin(pair,raw);});
            a.wrapCard(start,"Новое сопряжение",R.drawable.ic_lock);
        }
    }
    void diagnosticButtons(EditText local,EditText external){
        MainActivity a=a();int start=a.root.getChildCount();
        Button l=a.button("Проверить локальное подключение",false),e=a.button("Проверить внешнее подключение",false);
        a.root.addView(l);a.root.addView(e);ProgressBar progress=progress();TextView status=a.text("",14,MainActivity.MUTED);a.root.addView(status);
        l.setEnabled(local!=null);e.setEnabled(external!=null);
        l.setOnClickListener(v->testRoute(l,e,local,false,status,progress));
        e.setOnClickListener(v->testRoute(e,l,external,true,status,progress));
        button("Скачать логи",true,()->{if(!busy.get())a.exportRakLogs();else status.setText("Дождитесь окончания проверки");});
        button("Очистить логи",false,()->{if(busy.get())return;new UiDialog(a).setTitle("Очистить журнал подключения?").setNegativeButton("Отмена",null).setPositiveButton("Очистить",(d,k)->{
            if(busy.get()||!a.resumed||a.gate.locked)return;
            try{RakConnectionLog.clear(a);status.setText("Журнал очищен");}catch(Exception failure){status.setText("Не удалось очистить журнал");}
        }).show();});
        a.wrapCard(start,"Диагностика подключения",R.drawable.ic_signal);
    }
    void testRoute(Button target,Button other,EditText input,boolean external,TextView status,ProgressBar progress){
        MainActivity a=a();if(busy.get()||input==null||!input.isEnabled()||!OnlineSettings.canSwitch(a))return;
        String origin=input.getText().toString().trim(),label=external?"Внешнее":"Локальное";
        if(origin.isEmpty()){status.setText(label+" подключение: адрес не указан");return;}
        c.pause();other.setEnabled(false);status.setText(label+" подключение: проверяем…");
        work(target,g->{if(!current(g))throw new IllegalStateException();RakApiIdentity.Profile p=RakApiProfiles.active(a);RakApiProfiles.checkAddress(a,p,origin,external);},
            ()->status.setText(label+" подключение: защищённое соединение и авторизация подтверждены"),
            status,progress,()->other.setEnabled(true));
    }
    void requestScan(){
        if(scanButton==null||busy.get()||!a().resumed||a().gate.locked)return;
        if(!a().granted(android.Manifest.permission.CAMERA)){a().requestPermissions(new String[]{android.Manifest.permission.CAMERA},RakQrScanner.REQUEST_CAMERA);return;}
        openScanner();
    }
    void permissionResult(boolean granted){
        if(!granted){a().notice("Камера не разрешена. Можно ввести QR вручную.");return;}
        c.ui.post(()->{if(a().resumed&&!a().gate.locked&&"cloud_settings".equals(a().page)){if(scanButton==null)show();openScanner();}});
    }
    void openScanner(){
        if(scanButton==null||busy.get()||!a().resumed||a().gate.locked||RakApiProfiles.awaitingApproval(c.p))return;
        if(scanner!=null)scanner.close();
        Button target=scanButton;scanner=new RakQrScanner(a(),raw->begin(target,raw));scanner.show();
    }
    void begin(Button button,String raw){
        MainActivity a=a();if(!OnlineSettings.canSwitch(a)||busy.get())return;
        final RakApiIdentity.Invitation invitation;
        try{invitation=RakApiIdentity.Invitation.parse(raw);}catch(Exception e){if(qrStatus!=null)qrStatus.setText("Недействительное или просроченное QR-приглашение");else a.notice("Недействительное или просроченное QR-приглашение");return;}
        Button camera=scanButton,manual=qrPair;EditText input=qrInput;
        c.pause();if(camera!=null)camera.setEnabled(false);if(manual!=null)manual.setEnabled(false);if(input!=null)input.setEnabled(false);
        if(qrStatus!=null)qrStatus.setText("Приглашение проверено · защищённое соединение…");
        work(button,g->{
            if(!current(g)){invitation.discard();return;}
            if(RakApiProfiles.updateFromInvitation(a,invitation,()->current(g))){
                code="";
                c.ui.post(()->{if(current(g)){c.resetSource();if(a.resumed)c.resume();}});
                return;
            }
            RakApiIdentity.Pending candidate=RakApiIdentity.pair(a,invitation,()->c.ui.post(()->{if(current(g)&&qrStatus!=null)qrStatus.setText("Защищённое соединение установлено · сопряжение…");}));
            boolean saved=false;
            try{if(!current(g))return;RakApiProfiles.savePending(a,candidate);saved=true;code=candidate.code;}
            finally{if(!saved)RakApiIdentity.delete(candidate.profile.alias);}
        },this::show,qrStatus,qrProgress,()->{if(camera!=null)camera.setEnabled(true);if(manual!=null)manual.setEnabled(true);if(input!=null)input.setEnabled(true);scanButton=camera;});
    }
}
