package ru.rak.ha;

import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A native Views form for the exact server compiler subset. It produces a spec, never executes it. */
final class RakScenarioEditor {
    final CloudScreen c;final MainActivity a;final LinearLayout root,triggerBody;
    final EditText name;final Spinner action,triggerType;final Group conditions;
    final TextView feedback; int shownTrigger=-1;
    Spinner field,direction;EditText at,start,end,minutes,hold,value;CheckBox[] days;
    static final String[] TRIGGERS={"time","interval","transition","threshold"};
    static final String[] DAYS={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
    RakScenarioEditor(CloudScreen c,LinearLayout root){
        this.c=c;this.a=c.a;this.root=root;
        feedback=a.text("",14,MainActivity.WARN);feedback.setVisibility(View.GONE);feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(feedback);
        LinearLayout identity=card(root,"Новый сценарий");
        name=edit(identity,"Название","",InputType.TYPE_CLASS_TEXT);
        name.setHint("Например, утренний прогрев");
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        LinearLayout when=card(root,"1 · Когда");
        header(when,"Событие запуска","Сбросить триггер",this::resetTrigger);
        triggerType=choice(when,"Тип события",new String[]{"В определённое время","Через заданный интервал","Когда изменится состояние","Когда значение пересечёт порог","Выберите событие…"});
        triggerBody=a.vertical();when.addView(triggerBody);
        triggerType.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(position!=shownTrigger)trigger(position);}
            public void onNothingSelected(AdapterView<?> p){}
        });
        trigger(0);
        LinearLayout checks=card(root,"2 · При каких условиях");
        checks.addView(a.text("Необязательно. Без проверок сценарий зависит от события запуска и обязательной защиты HA.",13,MainActivity.MUTED));
        conditions=new Group(checks,0,null);
        LinearLayout then=card(root,"3 · Что сделать");
        action=choice(then,"Действие",new String[]{"Автозапуск","Отмена автозапуска"});
        TextView protection=a.text("Обязательная защита отмены автозапуска: двигатель работает, центральный замок закрыт, охрана включена, скорость 0. Эти проверки выполняет HA.",13,MainActivity.WARN);
        then.addView(protection);protection.setVisibility(View.GONE);
        action.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long id){protection.setVisibility(i==1?View.VISIBLE:View.GONE);}public void onNothingSelected(AdapterView<?> p){}});
        then.addView(a.text("Не запускайте двигатель в закрытых помещениях.",13,MainActivity.WARN));
        root.addView(a.text("Время — по часовому поясу HA. После сохранения сценарий выключен до отдельного подтверждения включения.",13,MainActivity.MUTED));
    }
    LinearLayout card(LinearLayout parent,String title){
        LinearLayout box=a.vertical();box.setPadding(a.dp(12),a.dp(10),a.dp(12),a.dp(12));
        android.graphics.drawable.GradientDrawable surface=a.panel(MainActivity.BG,DesignTokens.CARD);surface.setStroke(a.dp(1),MainActivity.BORDER);box.setBackground(surface);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(DesignTokens.GAP);parent.addView(box,lp);
        if(!title.isEmpty()){TextView h=a.text(title,17,MainActivity.ACCENT);h.setTypeface(null,android.graphics.Typeface.BOLD);box.addView(h);}
        return box;
    }
    void header(LinearLayout parent,String title,String description,Runnable remove){
        LinearLayout row=new LinearLayout(a);row.setGravity(android.view.Gravity.CENTER_VERTICAL);parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        row.addView(a.text(title,14,MainActivity.TEXT),new LinearLayout.LayoutParams(0,-2,1));
        Button cross=a.button("×",false);cross.setTextSize(22);cross.setContentDescription(description);cross.setPadding(0,0,0,0);
        row.addView(cross,new LinearLayout.LayoutParams(a.dp(DesignTokens.TOUCH),a.dp(DesignTokens.TOUCH)));cross.setOnClickListener(v->remove.run());
    }
    void resetTrigger(){triggerType.setSelection(TRIGGERS.length);trigger(TRIGGERS.length);feedback("");}
    void feedback(String message){
        if(c.scenarios.dialog!=null&&c.scenarios.notice!=null){c.scenarios.feedback(message,true);return;}
        feedback.setText(message);feedback.setVisibility(message.isEmpty()?View.GONE:View.VISIBLE);
    }
    EditText edit(LinearLayout parent,String label,String initial,int type){
        TextView caption=a.text(label,14,MainActivity.MUTED);caption.setPadding(0,a.dp(DesignTokens.GAP),0,a.dp(4));parent.addView(caption);EditText e=new EditText(a);
        e.setSingleLine(true);e.setSaveEnabled(false);e.setInputType(type);e.setText(initial);a.styleField(e);parent.addView(e);return e;
    }
    Spinner choice(LinearLayout parent,String label,String[] labels){
        TextView caption=a.text(label,14,MainActivity.MUTED);caption.setPadding(0,a.dp(DesignTokens.GAP),0,a.dp(4));parent.addView(caption);Spinner s=new Spinner(a,Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,labels){
            @Override public View getView(int p,View v,ViewGroup parent){TextView t=(TextView)super.getView(p,v,parent);t.setTextColor(MainActivity.TEXT);t.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));return t;}
            @Override public View getDropDownView(int p,View v,ViewGroup parent){TextView t=(TextView)super.getDropDownView(p,v,parent);t.setTextColor(MainActivity.TEXT);t.setBackgroundColor(MainActivity.PANEL);return t;}
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(adapter);
        android.graphics.drawable.GradientDrawable surface=a.panel(MainActivity.PANEL,DesignTokens.BUTTON);surface.setStroke(a.dp(1),MainActivity.BORDER);
        s.setBackground(surface);s.setMinimumHeight(a.dp(DesignTokens.TOUCH));parent.addView(s);return s;
    }
    Button button(LinearLayout p,String label,Runnable task){Button b=a.button(label,false);RakScenarioScreen.addSpacedButton(a,p,b);b.setOnClickListener(v->task.run());return b;}
    String[] keys(boolean binary,boolean numeric){
        ArrayList<String> keys=new ArrayList<>();
        if(binary)keys.addAll(RakScenarioSpec.BINARY);if(numeric)keys.addAll(RakScenarioSpec.NUMERIC);
        Collections.sort(keys);return keys.toArray(new String[0]);
    }
    String[] labels(String[] keys){String[] labels=new String[keys.length];for(int i=0;i<keys.length;i++){String[] m=c.metricSpec(keys[i]);labels[i]=(m==null?keys[i]:m[1])+(RakScenarioSpec.NUMERIC.contains(keys[i])&&!HistoryLogic.nativeUnit(keys[i]).isEmpty()?" ("+HistoryLogic.nativeUnit(keys[i])+")":"");}return labels;}
    String[] triggerFields;
    void trigger(int index){
        shownTrigger=index;triggerBody.removeAllViews();days=null;field=direction=null;at=start=end=minutes=hold=value=null;
        if(index==4){triggerBody.addView(a.text("Выберите, когда должен запускаться сценарий.",13,MainActivity.MUTED));return;}
        if(index==0){at=edit(triggerBody,"Время (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);weekdays();}
        else if(index==1){minutes=edit(triggerBody,"Интервал, минут (5–1440)","",InputType.TYPE_CLASS_NUMBER);start=edit(triggerBody,"Начало окна (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);end=edit(triggerBody,"Конец окна (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);weekdays();triggerBody.addView(a.text("Если окно переходит через полночь, день относится к его началу.",12,MainActivity.MUTED));}
        else if(index==2){
            triggerFields=keys(true,false);field=choice(triggerBody,"Датчик",labels(triggerFields));direction=choice(triggerBody,"Переход",new String[]{"Из выключенного во включённое","Из включённого в выключенное"});hold=edit(triggerBody,"Удержание нового состояния, секунд (0–86400)","0",InputType.TYPE_CLASS_NUMBER);
        }else{
            triggerFields=keys(false,true);field=choice(triggerBody,"Датчик",labels(triggerFields));direction=choice(triggerBody,"Пересечение",new String[]{"Выше порога","Ниже порога"});
            value=edit(triggerBody,"Порог в указанной единице","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
            hold=edit(triggerBody,"Удержание, секунд (0–86400)","0",InputType.TYPE_CLASS_NUMBER);
        }
    }
    void weekdays(){
        triggerBody.addView(a.text("Дни недели",14,MainActivity.TEXT));days=new CheckBox[7];LinearLayout row=null;int columns=a.getResources().getConfiguration().screenWidthDp<400?3:4;
        for(int i=0;i<7;i++){if(i%columns==0){row=new LinearLayout(a);triggerBody.addView(row);}CheckBox check=new CheckBox(a);check.setText(DAYS[i]);check.setTextColor(MainActivity.TEXT);check.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));row.addView(check,new LinearLayout.LayoutParams(0,-2,1));days[i]=check;}
    }
    JSONArray selectedDays(){JSONArray out=new JSONArray();for(int i=0;i<days.length;i++)if(days[i].isChecked())out.put(i);return out;}
    static String text(EditText e){return e.getText().toString().trim();}
    static int integer(EditText e){return Integer.parseInt(text(e));}
    static double number(EditText e){return Double.parseDouble(text(e).replace(',','.'));}
    JSONObject spec()throws Exception{
        int index=triggerType.getSelectedItemPosition();
        if(index<0||index>=TRIGGERS.length||index!=shownTrigger)throw new IllegalArgumentException("Выберите событие запуска");
        JSONObject t=new JSONObject().put("type",TRIGGERS[index]);
        if(index==0)t.put("at",text(at)).put("weekdays",selectedDays());
        else if(index==1)t.put("minutes",integer(minutes)).put("start",text(start)).put("end",text(end)).put("weekdays",selectedDays());
        else if(index==2){boolean from=direction.getSelectedItemPosition()==1;t.put("field",triggerFields[field.getSelectedItemPosition()]).put("from",from).put("to",!from).put("hold_seconds",integer(hold));}
        else t.put("field",triggerFields[field.getSelectedItemPosition()]).put("direction",direction.getSelectedItemPosition()==0?"above":"below").put("value",number(value)).put("hold_seconds",integer(hold));
        JSONObject out=new JSONObject().put("name",text(name)).put("action",action.getSelectedItemPosition()==0?"start":"stop").put("trigger",t).put("conditions",conditions.nodes.isEmpty()?JSONObject.NULL:conditions.json());
        RakScenarioSpec.validate(out);return out;
    }
    interface Node { JSONObject json()throws Exception; int leaves(); }
    final class Group implements Node{
        final LinearLayout box,children;final Spinner group;final List<Node> nodes=new ArrayList<>();final int depth;
        Group(LinearLayout parent,int depth,Group owner){
            this.depth=depth;box=depth==0?a.vertical():card(parent,"");
            if(depth==0)parent.addView(box);
            if(owner!=null)header(box,"Группа проверок","Удалить группу",()->{owner.nodes.remove(this);parent.removeView(box);owner.refresh();});
            group=choice(box,"Должны выполняться",new String[]{"Все проверки","Хотя бы одна проверка"});
            children=a.vertical();box.addView(children);
            button(box,"+ Добавить проверку",()->{if(conditions.leaves()>=10||nodes.size()>=10){feedback("Не более 10 проверок или элементов группы.");return;}feedback("");nodes.add(new Leaf(children,this));refresh();});
            if(depth==0)button(box,"+ Группа проверок",()->{if(nodes.size()>=10){feedback("Не более 10 элементов группы.");return;}feedback("");nodes.add(new Group(children,depth+1,this));refresh();});
            refresh();
        }
        void refresh(){group.setVisibility(nodes.size()>1?View.VISIBLE:View.GONE);
            int i=box.indexOfChild(group);if(i>0)box.getChildAt(i-1).setVisibility(group.getVisibility());
        }
        public int leaves(){int count=0;for(Node n:nodes)count+=n.leaves();return count;}
        public JSONObject json()throws Exception{JSONArray items=new JSONArray();for(Node n:nodes)items.put(n.json());return new JSONObject().put("group",group.getSelectedItemPosition()==0?"and":"or").put("children",items);}
    }
    final class Leaf implements Node{
        final LinearLayout box,operatorBox;final String[] keys;final Spinner sensor;Spinner operator,booleanValue;EditText numericValue;
        Leaf(LinearLayout parent,Group owner){
            box=card(parent,"");header(box,"Проверка","Удалить проверку",()->{owner.nodes.remove(this);parent.removeView(box);owner.refresh();});
            keys=keys(true,true);sensor=choice(box,"Показание",labels(keys));
            operatorBox=a.vertical();box.addView(operatorBox);
            sensor.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long id){update();}public void onNothingSelected(AdapterView<?> p){}});
            update();

        }
        void update(){
            operatorBox.removeAllViews();
            if(RakScenarioSpec.NUMERIC.contains(keys[sensor.getSelectedItemPosition()])){
                operator=choice(operatorBox,"Сравнение",new String[]{"Больше","Меньше"});numericValue=edit(operatorBox,"Значение","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);booleanValue=null;
            }else{operator=choice(operatorBox,"Сравнение",new String[]{"Равно","Не равно"});booleanValue=choice(operatorBox,"Состояние",new String[]{"Выключено","Включено"});numericValue=null;}
        }
        public int leaves(){return 1;}
        public JSONObject json()throws Exception{
            String key=keys[sensor.getSelectedItemPosition()];boolean numeric=RakScenarioSpec.NUMERIC.contains(key);
            String op=numeric?(operator.getSelectedItemPosition()==0?"gt":"lt"):(operator.getSelectedItemPosition()==0?"eq":"ne");
            return new JSONObject().put("field",key).put("operator",op).put("value",numeric?(Object)number(numericValue):(Object)(booleanValue.getSelectedItemPosition()==1));
        }
    }
}
