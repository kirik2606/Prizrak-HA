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
    RakPairingScreen(CloudScreen c){this.c=c;}
    void cancel(){generation++;RakQrScanner old=scanner;scanner=null;scanButton=null;if(old!=null)old.close();}
    boolean current(int g){return generation==g&&a().resumed&&!a().gate.locked&&"cloud_settings".equals(a().page)&&!OnlineSettings.direct(c.p);}
    interface Operation { void run(int g)throws Exception; }
    void work(Button button,Operation operation,Runnable success){
        if(!busy.compareAndSet(false,true)){a().notice("Дождитесь завершения предыдущей операции");return;}
        int g=++generation;button.setEnabled(false);
        new Thread(()->{
            Exception error=null;
            try{operation.run(g);}catch(Exception e){error=e;}finally{busy.set(false);}
            final Exception failure=error;
            c.ui.post(()->{
                if(!current(g))return;
                button.setEnabled(true);
                if(failure==null)success.run();
                else a().notice(SecureStorage.needsAuth(failure)?SecureStorage.error(failure):
                        failure instanceof RakApiTransport.Refused&&((RakApiTransport.Refused)failure).forbidden?"Доступ ещё не одобрен или отозван в HA":"Не удалось выполнить операцию RAK HA. Проверьте адрес, QR и разрешения.");
            });
        },"rak-pair-settings").start();
    }
    Button button(String text,boolean primary,Runnable action){
        Button b=a().button(text,primary);a().root.addView(b);b.setOnClickListener(v->action.run());return b;
    }
    void show(){
        MainActivity a=a();a.base("cloud_settings","Home Assistant","RAK HA Integration · API v1");
        a.settingsBack(()->OnlineSettings.show(a));
        int intro=a.root.getChildCount();
        a.root.addView(a.text("Создайте приглашение QR в RAK HA Integration. Сопряжение требует подтверждения администратора HA. Приложение не использует долгосрочный токен.",14,MainActivity.MUTED));
        if(SecureStorage.present(c.p,SecureStorage.Kind.HA))a.root.addView(a.text("Старое подключение сохранено до успешного подтверждения нового. Оно не используется для запросов.",14,MainActivity.WARN));
        a.wrapCard(intro,"Подключение",R.drawable.ic_guard_status);
        int vehicle=a.root.getChildCount();
        EditText alias=c.field("Название автомобиля","Автомобиль",c.p.getString("cloud_name",""),InputType.TYPE_CLASS_TEXT);
        button("Сохранить название",false,()->{c.p.edit().putString("cloud_name",alias.getText().toString().trim()).apply();a.notice("Название сохранено");});
        a.wrapCard(vehicle,"Автомобиль",R.drawable.ic_nav_car);
        if(RakApiProfiles.configured(c.p)){
            int start=a.root.getChildCount();
            a.root.addView(a.text("Сопряжение сохранено",16,MainActivity.TEXT));
            EditText local=c.field("Локальный адрес","http://192.168.1.100:8123","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            EditText external=c.field("Внешний HTTPS-адрес","https://ha.example.org","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            Button save=a.button("Проверить и сохранить адреса",true);a.root.addView(save);save.setEnabled(false);local.setEnabled(false);external.setEnabled(false);
            work(save,g->{RakApiIdentity.Profile p=RakApiProfiles.active(a);if(p==null)throw new IllegalStateException();c.ui.post(()->{if(current(g)){local.setText(p.local);external.setText(p.external);local.setEnabled(true);external.setEnabled(true);}});},()->save.setEnabled(true));
            save.setOnClickListener(v->{if(busy.get()||!local.isEnabled()||!external.isEnabled()||!OnlineSettings.canSwitch(a))return;String l=local.getText().toString().trim(),e=external.getText().toString().trim();c.pause();work(save,g->{if(!current(g))return;RakApiProfiles.editAddresses(a,l,e,()->current(g));},()->{c.resetSource();if(a.resumed)c.resume();show();});});
            a.wrapCard(start,"Адреса · автоматически по доступности",R.drawable.ic_signal);
            int manage=a.root.getChildCount();
            Button forget=a.button("Удалить сопряжение",false);a.root.addView(forget);forget.setOnClickListener(v->new UiDialog(a).setTitle("Удалить локальное сопряжение?").setMessage("Отзовите доступ этого устройства также в HA.").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(d,k)->{
                if(busy.get()||!OnlineSettings.canSwitch(a))return;c.pause();
                work(forget,g->{if(current(g))RakApiProfiles.forgetActive(a);},()->{DashboardSnapshot.clearSource(a,false);c.resetSource();VehicleWidgets.clear(a);show();});
            }).show());
            a.wrapCard(manage,"Управление подключением",R.drawable.ic_nav_settings);
        }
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
            a.root.addView(a.text("Или вставьте содержимое QR вручную",13,MainActivity.MUTED));
            EditText qr=new EditText(a);qr.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            qr.setHint("Содержимое QR-приглашения");qr.setSaveEnabled(false);qr.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
            qr.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);qr.setMaxLines(5);a.styleField(qr);a.root.addView(qr);
            Button pair=a.button("Подключить по приглашению",true);a.root.addView(pair);
            pair.setOnClickListener(v->{if(!OnlineSettings.canSwitch(a))return;String raw=qr.getText().toString();qr.setText("");begin(pair,raw);});
            a.wrapCard(start,"Новое сопряжение",R.drawable.ic_lock);
        }
        int navigation=a.root.getChildCount();
        button("К автомобилю",false,()->{if(a.haConfigured()){if(a.resumed)c.resume();c.show();}else OnlineSettings.show(a);});
        a.wrapCard(navigation,"Возврат",R.drawable.ic_nav_car);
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
        try{invitation=RakApiIdentity.Invitation.parse(raw);}catch(Exception e){a.notice("Недействительное или просроченное QR-приглашение");return;}
        c.pause();
        work(button,g->{
            if(!current(g)){invitation.discard();return;}
            RakApiIdentity.Pending candidate=RakApiIdentity.pair(a,invitation);
            boolean saved=false;
            try{if(!current(g))return;RakApiProfiles.savePending(a,candidate);saved=true;code=candidate.code;}
            finally{if(!saved)RakApiIdentity.delete(candidate.profile.alias);}
        },this::show);
    }
}
