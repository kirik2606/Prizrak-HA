package ru.rak.ha;

import android.app.Dialog;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native HA scenarios only. Each mutation has one explicit confirmation and one API invocation. */
final class RakScenarioScreen {
    final CloudScreen c;
    final AtomicBoolean running=new AtomicBoolean();
    volatile int generation;
    volatile RakApiSession session;
    Dialog dialog;LinearLayout body;ScrollView scroll;TextView notice;String nextNotice="";
    JSONObject caps=new JSONObject();
    final Map<String,String> names=new HashMap<>();
    RakScenarioScreen(CloudScreen c){this.c=c;}
    MainActivity a(){return c.a;}
    boolean busy(){return running.get();}
    boolean permitted(String p){return RakApiVehicle.permitted(caps,"scenario."+p);}
    boolean management(){return RakApiVehicle.available(caps,"scenario_management_available");}
    boolean available(){return !c.a.demo()&&!OnlineSettings.direct(c.p)&&c.ready&&
            (RakApiVehicle.permitted(c.rakCaps,"scenario.read")||RakApiVehicle.available(c.rakCaps,"scenario_management_available"));}
    boolean valid(int g){return generation==g&&c.active&&c.attached&&a().resumed&&!a().gate.locked&&!OnlineSettings.direct(c.p);}
    void close(){
        generation++;RakApiSession s=session;if(s!=null)s.close();Dialog old=dialog;dialog=null;body=null;scroll=null;notice=null;nextNotice="";
        if(old!=null)old.dismiss();
    }
    void open(){
        if(!available()||!a().resumed||a().gate.locked)return;
        close();MainActivity a=a();LinearLayout root=a.vertical();
        notice=a.text("",14,MainActivity.TEXT);notice.setVisibility(android.view.View.GONE);notice.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(notice,new LinearLayout.LayoutParams(-1,-2));
        scroll=new ScrollView(a);body=a.vertical();scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Dialog owned=new UiDialog(a).setTitle("Сценарии Home Assistant").setFixedView(root).setNegativeButton("Закрыть",null).show();
        dialog=owned;
        owned.setOnDismissListener(d->{a.dialogs.remove(owned);if(dialog==owned)close();});
        load();
    }
    void clear(){if(body!=null)body.removeAllViews();if(scroll!=null)scroll.scrollTo(0,0);}
    void feedback(String message,boolean error){
        if(notice==null)return;notice.setText(message);notice.setTextColor(error?MainActivity.WARN:MainActivity.ACCENT);
        notice.setVisibility(message.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);
        if(!message.isEmpty()){notice.setPadding(a().dp(10),a().dp(8),a().dp(10),a().dp(8));notice.setBackground(a().panel(MainActivity.BG,DesignTokens.CARD));}
    }
    void text(String value){body.addView(a().text(value,14,MainActivity.TEXT));}
    void note(String value){body.addView(a().text(value,13,MainActivity.MUTED));}
    // Views are added after UiDialog.show(); assign spacing at insertion, not only during dialog creation.
    static void addSpacedButton(MainActivity a,LinearLayout parent,Button button){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=a.dp(DesignTokens.GAP);
        parent.addView(button,lp);
    }
    Button button(String label,boolean primary,Runnable task){Button b=a().button(label,primary);addSpacedButton(a(),body,b);b.setOnClickListener(v->{if(dialog!=null&&valid(generation))task.run();});return b;}
    void loading(){clear();feedback("",false);note("Запрос к RAK HA…");}
    interface Operation{JSONObject run(RakApiSession s,JSONObject current)throws Exception;}
    interface Completed{void result(JSONObject data);}
    void request(boolean mutation,String permission,Operation op,Completed done){
        int g=generation;if(!valid(g)||!running.compareAndSet(false,true)){feedback("Дождитесь завершения предыдущего запроса",true);return;}
        RakApiVehicle.Access access;
        try{access=new RakApiVehicle.Access(a(),c.selected);}catch(Exception e){running.set(false);feedback("Подключение изменилось",true);return;}
        loading();
        new Thread(()->{
            JSONObject response=null,current=null;Exception error=null;boolean attempted=false;
            try(RakApiSession s=access.connect()){
                session=s;if(!valid(g)||!access.current())return;
                current=s.capabilities();
                if(permission!=null&&!RakApiVehicle.permitted(current,"scenario."+permission))throw new SecurityException();
                if(mutation&&!RakApiVehicle.available(current,"scenario_management_available"))throw new SecurityException();
                if(!valid(g)||!access.current()||SecureStorage.deviceLocked(a()))return;
                attempted=mutation;response=op.run(s,current);
            }catch(Exception e){error=e;}
            finally{
                session=null;running.set(false);
                final JSONObject result=response,newCaps=current;final Exception failure=error;final boolean uncertain=attempted&&error!=null;
                c.ui.post(()->{
                    if(!valid(g)||dialog==null)return;
                    if(newCaps!=null)caps=newCaps;
                    if(failure!=null||result==null){clear();nextNotice="";feedback(uncertain?"Результат изменения неизвестен. Обновите список HA; не повторяйте операцию автоматически.":"Операция недоступна · проверьте разрешения и состояние HA.",true);button("Обновить список",true,this::load);return;}
                    done.result(result);
                });
            }
        },"rak-scenario").start();
    }
    void load(){
        request(false,null,(s,current)->{
            if(RakApiVehicle.available(current,"scenario_management_available")&&RakApiVehicle.permitted(current,"scenario.read"))return s.scenarios();
            return new JSONObject().put("scenarios",new JSONArray());
        },this::list);
    }
    void list(JSONObject data){
        clear();feedback(nextNotice,false);nextNotice="";note("Автоматизации хранятся и выполняются в HA. Телефон не является планировщиком.");
        note(RakApiVehicle.available(caps,"scenarios_available")?"Автономное исполнение разрешено HA; условия и доступность команды проверяются на сервере.":"Автономное исполнение не разрешено или недоступно в HA.");
        button("Обновить",false,this::load);
        if(management()&&permitted("create"))button("Создать сценарий",true,this::createForm);
        if(permitted("read"))button("Результаты сценариев",false,()->results(""));
        if(!management()){note("Управление сценариями не делегировано в HA или недоступно.");return;}
        if(!permitted("read")){note("Нет права просмотра списка.");return;}
        JSONArray rows=data.optJSONArray("scenarios");names.clear();
        if(rows==null){note("Некорректный ответ HA.");return;}
        if(rows.length()==0)note("Сценариев пока нет.");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;String id=row.optString("scenario_id");
            try{RakApiWire.uuid(id);}catch(Exception e){continue;}
            String name=row.optString("name","Сценарий");names.put(id,name);
            button(name+" · "+enabled(row)+" · "+execution(row),false,()->detail(id));
        }
    }
    static String enabled(JSONObject row){Object state=row.opt("enabled");return Boolean.TRUE.equals(state)?"Включён":Boolean.FALSE.equals(state)?"Выключен":"Статус неизвестен";}
    static String execution(JSONObject row){return Boolean.TRUE.equals(row.opt("execution_available"))?"Исполнение доступно":"Исполнение недоступно";}
    static String action(String action){return "start".equals(action)?"Автозапуск":"stop".equals(action)?"Отмена автозапуска":"Неизвестное действие";}
    String field(String key){String[] m=c.metricSpec(key);return m==null?key:m[1];}
    String days(JSONArray arr){if(arr==null)return "—";StringBuilder out=new StringBuilder();for(int i=0;i<arr.length();i++){int n=arr.optInt(i,-1);if(n>=0&&n<7){if(out.length()>0)out.append(", ");out.append(RakScenarioEditor.DAYS[n]);}}return out.toString();}
    String condition(JSONObject node){
        if(node==null)return "Нет дополнительных условий";
        if(node.has("group")){JSONArray children=node.optJSONArray("children");StringBuilder out=new StringBuilder("(");if(children!=null)for(int i=0;i<children.length();i++){if(i>0)out.append("and".equals(node.optString("group"))?" И ":" ИЛИ ");out.append(condition(children.optJSONObject(i)));}return out.append(")").toString();}
        String op=node.optString("operator");String sign="gt".equals(op)?">":"lt".equals(op)?"<":"ne".equals(op)?"≠":"=";
        Object v=node.opt("value");String value=v instanceof Boolean?((Boolean)v?"Включено":"Выключено"):String.valueOf(v)+" "+HistoryLogic.nativeUnit(node.optString("field"));
        return field(node.optString("field"))+" "+sign+" "+value;
    }
    String trigger(JSONObject t){
        if(t==null)return "Недоступен";
        switch(t.optString("type")){
            case "time":return "В "+t.optString("at")+" · "+days(t.optJSONArray("weekdays"));
            case "interval":return "Каждые "+t.optInt("minutes")+" мин · "+t.optString("start")+"–"+t.optString("end")+" · "+days(t.optJSONArray("weekdays"));
            case "transition":return field(t.optString("field"))+" · "+(t.optBoolean("from")?"Включено":"Выключено")+" → "+(t.optBoolean("to")?"Включено":"Выключено")+" · "+t.optInt("hold_seconds")+" с";
            case "threshold":return field(t.optString("field"))+" · "+("above".equals(t.optString("direction"))?"выше ":"ниже ")+t.optString("value")+" "+HistoryLogic.nativeUnit(t.optString("field"))+" · "+t.optInt("hold_seconds")+" с";
            default:return "Неподдерживаемый триггер";
        }
    }
    void detail(String id){request(false,"read",(s,current)->s.scenario(id),row->{
        clear();button("‹ Список сценариев",false,this::load);
        text(names.containsKey(id)?names.get(id):"Сценарий");note(enabled(row)+" · "+execution(row));
        JSONObject spec=row.optJSONObject("spec");boolean supported=Boolean.TRUE.equals(row.opt("supported"))&&spec!=null;
        if(supported){text("Действие: "+action(spec.optString("action")));text("Триггер: "+trigger(spec.optJSONObject("trigger")));text("Условия: "+condition(spec.optJSONObject("conditions")));if("stop".equals(spec.optString("action")))note("Дополнительная обязательная защита отмены автозапуска: RPM > 0, замок закрыт, охрана включена, скорость 0.");}
        else note("Сценарий изменён в HA и не представим в поддерживаемой модели Android.");
        note("Редактирование существующего сценария — только в Home Assistant.");
        if(management()&&permitted("create")&&supported)button("Копировать выключенным",false,()->copy(id));
        if(management()&&permitted("control")){
            if(!Boolean.FALSE.equals(row.opt("enabled")))button("Выключить",false,()->confirm("Выключить сценарий?","Будущие автоматические запуски этого сценария будут отключены.",()->mutate("control",(s,current)->s.setScenarioEnabled(id,false,true))));
            if(supported&&Boolean.FALSE.equals(row.opt("enabled")))button("Включить",true,()->confirm("Включить автоматизацию HA?","Сценарий может выполнять команду без телефона при разрешении HA и выполнении условий. Не запускайте двигатель в закрытых помещениях.",()->mutate("control",(s,current)->s.setScenarioEnabled(id,true,true))));
        }
        if(management()&&permitted("delete"))button("Удалить",false,()->confirm("Удалить сценарий?","Будет удалена нативная автоматизация HA. Изменение необратимо.",()->mutate("delete",(s,current)->s.deleteScenario(id,true))));
    });}
    void confirm(String title,String message,Runnable task){
        int g=generation;new UiDialog(a()).setTitle(title).setMessage(message).setNegativeButton("Отмена",null).setPositiveButton("Подтвердить",(d,k)->{if(valid(g)&&dialog!=null)task.run();}).show();
    }
    void mutate(String permission,Operation op){request(true,permission,op,result->{nextNotice="HA подтвердил изменение сценария";load();});}
    void copy(String id){
        EditText name=new EditText(a());name.setSingleLine(true);name.setSaveEnabled(false);name.setText((names.containsKey(id)?names.get(id):"Сценарий")+" · копия");a().styleField(name);
        int g=generation;new UiDialog(a()).setTitle("Название новой копии").setView(name).setMessage("Копия будет выключена.").setNegativeButton("Отмена",null).setPositiveButton("Создать",(d,k)->{
            if(!valid(g)||dialog==null)return;try{String n=RakScenarioSpec.name(name.getText().toString().trim());mutate("create",(s,current)->{if(!RakApiVehicle.permitted(current,"scenario.read"))throw new SecurityException();JSONObject result=s.copyScenario(id,n,true);if(!Boolean.FALSE.equals(result.opt("enabled")))throw new IllegalStateException();return result;});}catch(Exception e){feedback("Проверьте название",true);}
        }).show();
    }
    void createForm(){
        clear();feedback("",false);button("‹ Список сценариев",false,this::load);RakScenarioEditor editor=new RakScenarioEditor(c,body);
        button("Сохранить сценарий",true,()->{
            try{JSONObject spec=editor.spec();confirm("Создать сценарий?","Он будет создан в HA и останется выключенным до отдельного подтверждения включения.",()->mutate("create",(s,current)->{JSONObject result=s.createScenario(spec,true);if(!Boolean.FALSE.equals(result.opt("enabled")))throw new IllegalStateException();return result;}));}
            catch(Exception e){feedback(editor.triggerType.getSelectedItemPosition()>=RakScenarioEditor.TRIGGERS.length?"Выберите событие запуска.":"Проверьте название, время, дни недели, диапазоны и условия.",true);}
        });
    }
    void results(String before){request(false,"read",(s,current)->s.scenarioResults(before),data->{
        clear();button("‹ Список сценариев",false,this::load);note("Результаты попыток автоматизации HA. Отправка не доказывает физического выполнения.");
        JSONArray rows=data.optJSONArray("rows");if(rows==null){note("Некорректный ответ HA.");return;}
        if(rows.length()==0)note("Нет результатов.");
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;String id=row.optString("scenario_id"),name=names.get(id),at=row.optString("at");try{at=java.time.OffsetDateTime.parse(at).atZoneSameInstant(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss"));}catch(Exception ignored){}
            text((name==null?"Сценарий":name)+" · "+action(row.optString("action")));note(at+" · "+RakApiVehicle.result(row));
        }
        Object next=data.opt("next_before");
        if(next instanceof String&&!next.equals(before))try{String cursor=RakApiWire.uuid((String)next);button("Следующая страница",false,()->results(cursor));}catch(Exception ignored){}
        if(!before.isEmpty())button("Последние результаты",false,()->results(""));
    });}
}
