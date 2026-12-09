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
    Spinner field,direction;EditText at,start,end,minutes,hold,value;CheckBox[] days;
    static final String[] TRIGGERS={"time","interval","transition","threshold"};
    static final String[] DAYS={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};
    RakScenarioEditor(CloudScreen c,LinearLayout root){
        this.c=c;this.a=c.a;this.root=root;
        name=edit(root,"Название","",InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        action=choice(root,"Действие",new String[]{"Автозапуск","Отмена автозапуска"});
        triggerType=choice(root,"Триггер",new String[]{"Время и дни недели","Интервал в заданном окне","Изменение состояния","Пересечение порога"});
        triggerBody=a.vertical();root.addView(triggerBody);
        triggerType.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int position,long id){trigger(position);}
            public void onNothingSelected(AdapterView<?> p){}
        });
        trigger(0);
        root.addView(a.text("Условия · необязательно",17,MainActivity.TEXT));
        root.addView(a.text("AND — все условия; OR — хотя бы одно. До 10 условий и двух уровней групп.",12,MainActivity.MUTED));
        conditions=new Group(root,0,null);
        root.addView(a.text("Время и дни недели относятся к часовому поясу HA. Сценарий создаётся выключенным. Источник и единицы измерения проверяет HA.",13,MainActivity.MUTED));
        root.addView(a.text("Отмена автозапуска: сервер дополнительно требует RPM > 0, закрытый центральный замок, включённую охрану и скорость 0. Эти условия нельзя убрать или объединить через OR.",13,MainActivity.WARN));
        root.addView(a.text("Не запускайте двигатель в закрытых помещениях.",13,MainActivity.WARN));
    }
    EditText edit(LinearLayout parent,String label,String initial,int type){
        parent.addView(a.text(label,14,MainActivity.TEXT));EditText e=new EditText(a);
        e.setSingleLine(true);e.setSaveEnabled(false);e.setInputType(type);e.setText(initial);a.styleField(e);parent.addView(e);return e;
    }
    Spinner choice(LinearLayout parent,String label,String[] labels){
        parent.addView(a.text(label,14,MainActivity.TEXT));Spinner s=new Spinner(a,Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,labels){
            @Override public View getView(int p,View v,ViewGroup parent){TextView t=(TextView)super.getView(p,v,parent);t.setTextColor(MainActivity.TEXT);t.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));return t;}
            @Override public View getDropDownView(int p,View v,ViewGroup parent){TextView t=(TextView)super.getDropDownView(p,v,parent);t.setTextColor(MainActivity.TEXT);t.setBackgroundColor(MainActivity.PANEL);return t;}
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(adapter);
        s.setBackground(a.panel(MainActivity.BG,DesignTokens.BUTTON));s.setMinimumHeight(a.dp(DesignTokens.TOUCH));parent.addView(s);return s;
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
        triggerBody.removeAllViews();days=null;field=direction=null;at=start=end=minutes=hold=value=null;
        if(index==0){at=edit(triggerBody,"Время (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);weekdays();}
        else if(index==1){minutes=edit(triggerBody,"Интервал, минут (5–1440)","",InputType.TYPE_CLASS_NUMBER);start=edit(triggerBody,"Начало окна (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);end=edit(triggerBody,"Конец окна (ЧЧ:ММ)","",InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME);weekdays();triggerBody.addView(a.text("Если окно переходит через полночь, день относится к его началу.",12,MainActivity.MUTED));}
        else if(index==2){
            triggerFields=keys(true,false);field=choice(triggerBody,"Датчик",labels(triggerFields));direction=choice(triggerBody,"Переход",new String[]{"OFF → ON","ON → OFF"});hold=edit(triggerBody,"Удержание нового состояния, секунд (0–86400)","0",InputType.TYPE_CLASS_NUMBER);
        }else{
            triggerFields=keys(false,true);field=choice(triggerBody,"Датчик",labels(triggerFields));direction=choice(triggerBody,"Пересечение",new String[]{"Выше порога","Ниже порога"});
            value=edit(triggerBody,"Порог в указанной единице","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);
            hold=edit(triggerBody,"Удержание, секунд (0–86400)","0",InputType.TYPE_CLASS_NUMBER);
        }
    }
    void weekdays(){
        triggerBody.addView(a.text("Дни недели",14,MainActivity.TEXT));days=new CheckBox[7];LinearLayout row=null;
        for(int i=0;i<7;i++){if(i%4==0){row=new LinearLayout(a);triggerBody.addView(row);}CheckBox check=new CheckBox(a);check.setText(DAYS[i]);check.setTextColor(MainActivity.TEXT);check.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));row.addView(check,new LinearLayout.LayoutParams(0,-2,1));days[i]=check;}
    }
    JSONArray selectedDays(){JSONArray out=new JSONArray();for(int i=0;i<days.length;i++)if(days[i].isChecked())out.put(i);return out;}
    static String text(EditText e){return e.getText().toString().trim();}
    static int integer(EditText e){return Integer.parseInt(text(e));}
    static double number(EditText e){return Double.parseDouble(text(e).replace(',','.'));}
    JSONObject spec()throws Exception{
        int index=triggerType.getSelectedItemPosition();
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
            this.depth=depth;box=a.vertical();box.setPadding(a.dp(depth==0?0:10),a.dp(6),0,a.dp(6));parent.addView(box);
            group=choice(box,depth==0?"Логика условий":"Вложенная группа",new String[]{"AND · все","OR · любое"});
            children=a.vertical();box.addView(children);
            button(box,"+ Условие",()->{if(conditions.leaves()>=10){a.notice("Не более 10 условий");return;}nodes.add(new Leaf(children,this));});
            if(depth==0)button(box,"+ Вложенная группа",()->{if(nodes.size()>=10){a.notice("Не более 10 элементов группы");return;}nodes.add(new Group(children,depth+1,this));});
            if(owner!=null)button(box,"Удалить группу",()->{owner.nodes.remove(this);parent.removeView(box);});
        }
        public int leaves(){int count=0;for(Node n:nodes)count+=n.leaves();return count;}
        public JSONObject json()throws Exception{JSONArray items=new JSONArray();for(Node n:nodes)items.put(n.json());return new JSONObject().put("group",group.getSelectedItemPosition()==0?"and":"or").put("children",items);}
    }
    final class Leaf implements Node{
        final LinearLayout box,operatorBox;final String[] keys;final Spinner sensor;Spinner operator,booleanValue;EditText numericValue;
        Leaf(LinearLayout parent,Group owner){
            box=a.vertical();box.setPadding(a.dp(8),a.dp(6),0,a.dp(6));parent.addView(box);keys=keys(true,true);sensor=choice(box,"Датчик условия",labels(keys));
            operatorBox=a.vertical();box.addView(operatorBox);
            sensor.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int i,long id){update();}public void onNothingSelected(AdapterView<?> p){}});
            update();
            button(box,"Удалить условие",()->{owner.nodes.remove(this);parent.removeView(box);});
        }
        void update(){
            operatorBox.removeAllViews();
            if(RakScenarioSpec.NUMERIC.contains(keys[sensor.getSelectedItemPosition()])){
                operator=choice(operatorBox,"Сравнение",new String[]{"Больше","Меньше"});numericValue=edit(operatorBox,"Значение","",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);booleanValue=null;
            }else{operator=choice(operatorBox,"Сравнение",new String[]{"Равно","Не равно"});booleanValue=choice(operatorBox,"Состояние",new String[]{"OFF","ON"});numericValue=null;}
        }
        public int leaves(){return 1;}
        public JSONObject json()throws Exception{
            String key=keys[sensor.getSelectedItemPosition()];boolean numeric=RakScenarioSpec.NUMERIC.contains(key);
            String op=numeric?(operator.getSelectedItemPosition()==0?"gt":"lt"):(operator.getSelectedItemPosition()==0?"eq":"ne");
            return new JSONObject().put("field",key).put("operator",op).put("value",numeric?(Object)number(numericValue):(Object)(booleanValue.getSelectedItemPosition()==1));
        }
    }
}
