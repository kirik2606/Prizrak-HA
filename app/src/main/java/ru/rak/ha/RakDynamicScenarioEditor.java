package ru.rak.ha;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Native Views renderer for descriptor primitives. IDs and option values are supplied exclusively by HA. */
final class RakDynamicScenarioEditor {
    final CloudScreen c;final MainActivity a;final RakScenarioSchema schema;
    final Form identity;final Picker trigger,action;final Group conditions;
    RakDynamicScenarioEditor(CloudScreen c,LinearLayout root,RakScenarioSchema schema){
        this.c=c;this.a=c.a;this.schema=schema;
        LinearLayout identityCard=card(root,"Новый сценарий");
        identity=new Form(identityCard,new JSONArray().put(schema.name));
        trigger=new Picker(card(root,"1 · Когда"),schema.triggers,false);
        LinearLayout checks=card(root,"2 · При каких условиях");
        note(checks,RakScenarioSchema.bool(schema.conditions,"optional")?"Необязательно. Без проверок сценарий зависит от события и обязательных правил HA.":"Добавьте проверки.");
        conditions=new Group(checks,0,null);
        action=new Picker(card(root,"3 · Что сделать"),schema.actions,true);
        note(root,"Лимит сценариев: "+schema.maxScenarios+". Время — по часовому поясу HA. Сценарий сохраняется выключенным. Включение требует отдельного подтверждения.");
    }
    void note(LinearLayout p,String text){p.addView(a.text(text,13,MainActivity.MUTED));}
    void feedback(String message){c.scenarios.feedback(message,true);}
    LinearLayout card(LinearLayout parent,String title){
        LinearLayout box=a.vertical();box.setPadding(a.dp(12),a.dp(10),a.dp(12),a.dp(12));
        android.graphics.drawable.GradientDrawable surface=a.panel(MainActivity.BG,DesignTokens.CARD);surface.setStroke(a.dp(1),MainActivity.BORDER);box.setBackground(surface);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(DesignTokens.GAP);parent.addView(box,lp);
        if(!title.isEmpty()){TextView h=a.text(title,17,MainActivity.ACCENT);h.setTypeface(null,android.graphics.Typeface.BOLD);box.addView(h);}
        return box;
    }
    void header(LinearLayout parent,String label,String description,Runnable clear){
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
        row.addView(a.text(label,14,MainActivity.TEXT),new LinearLayout.LayoutParams(0,-2,1));
        Button cross=a.button("×",false);cross.setTextSize(22);cross.setContentDescription(description);cross.setPadding(0,0,0,0);
        row.addView(cross,new LinearLayout.LayoutParams(a.dp(DesignTokens.TOUCH),a.dp(DesignTokens.TOUCH)));cross.setOnClickListener(v->clear.run());
    }
    Button button(LinearLayout parent,String label,Runnable task){Button b=a.button(label,false);RakScenarioScreen.addSpacedButton(a,parent,b);b.setOnClickListener(v->task.run());return b;}
    void caption(LinearLayout parent,String label){TextView t=a.text(label,14,MainActivity.TEXT);t.setPadding(0,a.dp(DesignTokens.GAP),0,a.dp(4));parent.addView(t);}
    static JSONObject option(Object value,String label){try{return new JSONObject().put("value",value).put("label",label);}catch(Exception e){throw new IllegalArgumentException(e);}}
    static boolean same(Object a,Object b){return a==null?b==null:RakScenarioSchema.equal(a,b);}
    final class Choice{
        final Spinner view;final List<JSONObject> options;int last=-1;
        Choice(LinearLayout p,JSONArray options,Object initial,Runnable changed){
            this.options=RakScenarioSchema.objects(options);view=new Spinner(a,Spinner.MODE_DROPDOWN);
            List<String> labels=new ArrayList<>();labels.add("Выберите…");for(JSONObject o:this.options)labels.add(RakScenarioSchema.string(o,"label"));
            ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,labels){
                @Override public View getView(int pos,View v,ViewGroup parent){TextView t=(TextView)super.getView(pos,v,parent);t.setTextColor(MainActivity.TEXT);t.setPadding(a.dp(10),a.dp(10),a.dp(8),a.dp(10));t.setText(labels.get(pos)+" ▾");t.setSingleLine(false);return t;}
                @Override public View getDropDownView(int pos,View v,ViewGroup parent){TextView t=(TextView)super.getDropDownView(pos,v,parent);t.setTextColor(MainActivity.TEXT);t.setBackgroundColor(MainActivity.PANEL);t.setPadding(a.dp(10),a.dp(10),a.dp(10),a.dp(10));t.setSingleLine(false);return t;}
            };
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);view.setAdapter(adapter);
            android.graphics.drawable.GradientDrawable bg=a.panel(MainActivity.PANEL,DesignTokens.BUTTON);bg.setStroke(a.dp(1),MainActivity.BORDER);view.setBackground(bg);view.setMinimumHeight(a.dp(DesignTokens.TOUCH));
            p.addView(view,new LinearLayout.LayoutParams(-1,-2));int pos=0;for(int i=0;i<this.options.size();i++)if(same(initial,this.options.get(i).opt("value")))pos=i+1;
            view.setSelection(pos);last=pos;
            view.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(last!=position){last=position;if(changed!=null)changed.run();}}
                public void onNothingSelected(AdapterView<?> p){}
            });
        }
        Object value(){int i=view.getSelectedItemPosition()-1;return i>=0&&i<options.size()?options.get(i).opt("value"):null;}
        void clear(){view.setSelection(0);}
    }
    final class Form{
        final Map<String,Parameter> parameters=new LinkedHashMap<>();
        boolean building=true;
        Form(LinearLayout parent,JSONArray descriptors){
            schema.descriptors(descriptors);
            for(JSONObject d:RakScenarioSchema.objects(descriptors)){
                Parameter param=new Parameter(parent,d,this);parameters.put(param.key,param);param.build();
            }
            building=false;
        }
        JSONObject context(){
            JSONObject out=new JSONObject();for(Parameter p:parameters.values())if("field".equals(p.type))try{Object v=p.read();if(v!=null)out.put(p.key,v);}catch(Exception ignored){}
            return out;
        }
        void dependencies(){
            if(building)return;building=true;
            try{JSONObject context=context();for(Parameter p:parameters.values())if(!p.dependency.isEmpty()&&!same(p.bound,context.opt(p.dependency)))p.build();}finally{building=false;}
        }
        JSONObject values()throws Exception{
            dependencies();JSONObject out=new JSONObject();for(Parameter p:parameters.values()){Object value=p.read();if(value!=null)out.put(p.key,value);}
            JSONArray descriptors=new JSONArray();for(Parameter p:parameters.values())descriptors.put(p.d);
            schema.validateParams(descriptors,out,true);return out;
        }
    }
    final class Parameter{
        final JSONObject d;final String key,type,dependency;final Form form;final LinearLayout wrapper,control;final CheckBox include;
        Choice choice;EditText edit;List<CheckBox> checks;List<Object> checkValues;Object bound;String effective="";
        Parameter(LinearLayout parent,JSONObject d,Form form){
            this.d=d;this.form=form;key=RakScenarioSchema.string(d,"key");type=RakScenarioSchema.string(d,"type");
            dependency=d.optString("field_from",d.optString("unit_from",""));
            wrapper=a.vertical();parent.addView(wrapper,new LinearLayout.LayoutParams(-1,-2));
            if(!RakScenarioSchema.bool(d,"required")){include=new CheckBox(a);include.setText(RakScenarioSchema.string(d,"label"));include.setTextColor(MainActivity.TEXT);include.setChecked(d.has("default"));wrapper.addView(include);}
            else{include=null;caption(wrapper,RakScenarioSchema.string(d,"label"));}
            if(d.opt("description") instanceof String)note(wrapper,d.optString("description"));
            control=a.vertical();wrapper.addView(control,new LinearLayout.LayoutParams(-1,-2));
            if(include!=null)include.setOnCheckedChangeListener((v,on)->{control.setVisibility(on?View.VISIBLE:View.GONE);form.dependencies();});
        }
        void build(){
            control.removeAllViews();choice=null;edit=null;checks=null;checkValues=null;
            JSONObject context=form.context();bound=dependency.isEmpty()?null:context.opt(dependency);
            if(!dependency.isEmpty()&&bound==null){note(control,"Сначала выберите показание.");effective="";return;}
            try{effective=schema.valueType(d,context);}catch(RuntimeException invalid){effective="";note(control,"Неподдерживаемый параметр.");return;}
            String unit=schema.unit(d,context);if(!unit.isEmpty())note(control,"Единица: "+unit);
            if(d.has("minimum")||d.has("maximum"))note(control,"Диапазон: "+d.optString("minimum","без нижней границы")+" … "+d.optString("maximum","без верхней границы"));
            if(d.has("min_length")||d.has("max_length"))note(control,"Длина: "+d.optString("min_length","0")+"–"+d.optString("max_length",String.valueOf(RakScenarioSchema.MAX_TEXT))+" символов");
            Object initial=d.opt("default");
            switch(effective){
                case "enum":case "field":case "field_operator":
                    choice=new Choice(control,schema.choices(d,context,true),initial,()->form.dependencies());break;
                case "boolean":
                    choice=new Choice(control,new JSONArray().put(option(false,"Выключено")).put(option(true,"Включено")),initial,null);break;
                case "multi_enum":
                    checks=new ArrayList<>();checkValues=new ArrayList<>();
                    for(JSONObject o:RakScenarioSchema.objects(schema.choices(d,context,true))){
                        Object v=o.opt("value");CheckBox b=new CheckBox(a);b.setText(RakScenarioSchema.string(o,"label"));b.setTextColor(MainActivity.TEXT);
                        b.setButtonTintList(android.content.res.ColorStateList.valueOf(MainActivity.ACCENT));b.setMinHeight(a.dp(DesignTokens.TOUCH));
                        if(initial instanceof JSONArray)for(int i=0;i<((JSONArray)initial).length();i++)if(same(v,((JSONArray)initial).opt(i)))b.setChecked(true);
                        control.addView(b);checks.add(b);checkValues.add(v);
                    }
                    if(d.has("min_items")||d.has("max_items"))note(control,"Выберите "+d.optString("min_items","0")+"–"+d.optString("max_items",String.valueOf(RakScenarioSchema.MAX_ITEMS))+" вариантов");
                    break;
                case "string":case "time":case "integer":case "number":
                    edit=new EditText(a);edit.setSaveEnabled(false);
                    boolean multiline="string".equals(effective)&&Boolean.TRUE.equals(d.opt("multiline"));
                    edit.setSingleLine(!multiline);if(multiline){edit.setMinLines(3);edit.setGravity(Gravity.TOP|Gravity.START);}
                    int input="integer".equals(effective)?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED:"number".equals(effective)?InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_SIGNED|InputType.TYPE_NUMBER_FLAG_DECIMAL:"time".equals(effective)?InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_TIME:InputType.TYPE_CLASS_TEXT|(multiline?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0);
                    edit.setInputType(input);a.styleField(edit);if("time".equals(effective))edit.setHint("ЧЧ:ММ");
                    if(initial instanceof String||initial instanceof Number)edit.setText(String.valueOf(initial));
                    control.addView(edit,new LinearLayout.LayoutParams(-1,-2));
                    break;
                default:note(control,"Неподдерживаемый параметр.");
            }
            control.setVisibility(include==null||include.isChecked()?View.VISIBLE:View.GONE);
        }
        Object read(){
            if(include!=null&&!include.isChecked())return null;
            if(choice!=null)return choice.value();
            if(checks!=null){JSONArray values=new JSONArray();for(int i=0;i<checks.size();i++)if(checks.get(i).isChecked())values.put(checkValues.get(i));return values;}
            if(edit==null)return null;
            String value=edit.getText().toString();
            if("name".equals(key)||!"string".equals(effective))value=value.trim();
            if(value.isEmpty()&&!"string".equals(effective))return null;
            try{if("integer".equals(effective))return Integer.valueOf(value);if("number".equals(effective))return Double.valueOf(value.replace(',','.'));return value;}
            catch(NumberFormatException e){throw new IllegalArgumentException(RakScenarioSchema.string(d,"label")+": проверьте число");}
        }
    }
    final class Picker{
        final Map<String,JSONObject> entries;final boolean isAction;final Choice selector;final LinearLayout body;Form form;String selected="";
        Picker(LinearLayout parent,Map<String,JSONObject> entries,boolean isAction){
            this.entries=entries;this.isAction=isAction;
            header(parent,isAction?"Действие":"Событие запуска",isAction?"Сбросить действие":"Сбросить триггер",this::reset);
            JSONArray opts=new JSONArray();
            for(JSONObject entry:entries.values())if(schema.canOffer(entry,isAction))opts.put(option(entry.opt("id"),RakScenarioSchema.string(entry,"label")));
            selector=new Choice(parent,opts,null,this::render);body=a.vertical();parent.addView(body);render();
            if(opts.length()==0)note(parent,"Нет доступных поддерживаемых вариантов.");
        }
        void reset(){selector.clear();selected="";form=null;body.removeAllViews();note(body,"Выберите вариант.");}
        void render(){
            Object v=selector.value();String id=v instanceof String?(String)v:"";
            if(id.equals(selected)&&form!=null)return;selected=id;body.removeAllViews();form=null;
            JSONObject item=entries.get(id);if(!schema.canOffer(item,isAction)){note(body,"Выберите вариант.");return;}
            if(item.opt("description") instanceof String)note(body,item.optString("description"));
            form=new Form(body,RakScenarioSchema.array(item,"params"));
            if(isAction&&!schema.warning(id).isEmpty())body.addView(a.text(schema.warning(id),13,MainActivity.WARN));
        }
        JSONObject values()throws Exception{
            render();RakScenarioSchema.require(form!=null);
            JSONObject out=form.values();JSONObject item=entries.get(selected);schema.constraints(item,schema.descriptors(RakScenarioSchema.array(item,"params")),out);return out;
        }
    }
    interface Node{JSONObject json()throws Exception;int leaves();}
    final class Group implements Node{
        final LinearLayout box,children;final Choice group;final List<Node> nodes=new ArrayList<>();final int depth;
        Group(LinearLayout parent,int depth,Group owner){
            this.depth=depth;box=depth==0?a.vertical():card(parent,"");if(depth==0)parent.addView(box);
            if(owner!=null)header(box,"Группа проверок","Удалить группу",()->{owner.nodes.remove(this);parent.removeView(box);});
            JSONArray options=RakScenarioSchema.array(schema.conditions,"groups");
            Object initial=options.length()>0?options.optJSONObject(0).opt("value"):null;
            caption(box,"Должны выполняться");group=new Choice(box,options,initial,null);children=a.vertical();box.addView(children);
            if(schema.leafSupported()&&options.length()>0){
                button(box,"+ Добавить проверку",()->{
                    if(conditions.leaves()>=schema.maxConditions||nodes.size()>=schema.maxConditions){feedback("Достигнут лимит проверок.");return;}
                    if(schema.choices(schema.descriptors(RakScenarioSchema.array(schema.conditions,"leaf")).get("field"),new JSONObject(),true).length()==0){feedback("Нет доступных показаний.");return;}
                    nodes.add(new Leaf(children,this));feedback("");
                });
                if(depth+1<schema.maxDepth)button(box,"+ Группа проверок",()->{if(nodes.size()>=schema.maxConditions){feedback("Достигнут лимит группы.");return;}nodes.add(new Group(children,depth+1,this));});
            }else note(box,"Формат проверок не поддерживается.");
        }
        public int leaves(){int count=0;for(Node n:nodes)count+=n.leaves();return count;}
        public JSONObject json()throws Exception{
            RakScenarioSchema.require(!nodes.isEmpty()&&group.value()!=null);
            JSONArray items=new JSONArray();for(Node n:nodes)items.put(n.json());
            return new JSONObject().put("group",group.value()).put("children",items);
        }
    }
    final class Leaf implements Node{
        final LinearLayout box;final Form form;
        Leaf(LinearLayout parent,Group owner){
            box=card(parent,"");header(box,"Проверка","Удалить проверку",()->{owner.nodes.remove(this);parent.removeView(box);});
            form=new Form(box,RakScenarioSchema.array(schema.conditions,"leaf"));
        }
        public int leaves(){return 1;}
        public JSONObject json()throws Exception{return form.values();}
    }
    JSONObject spec()throws Exception{
        JSONObject name=identity.values(),t=trigger.values(),act=action.values();t.put("type",trigger.selected);
        JSONObject out=new JSONObject().put("name",name.get("name")).put("trigger",t).put("action",action.selected)
                .put("conditions",conditions.nodes.isEmpty()?JSONObject.NULL:conditions.json());
        if(act.length()>0||RakScenarioSchema.array(schema.actions.get(action.selected),"params").length()>0)out.put("action_params",act);
        schema.validate(out,true);return out;
    }
}
