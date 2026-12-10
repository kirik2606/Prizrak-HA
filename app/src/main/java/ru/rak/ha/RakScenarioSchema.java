package ru.rak.ha;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Version 1 descriptive catalog. No execution, entity IDs, or service dispatch. All writes are revalidated by HA. */
final class RakScenarioSchema {
    static final int LEGACY=0, DYNAMIC=1, UNSUPPORTED=-1;
    static final int MAX_ITEMS=128, MAX_TEXT=4096;
    private static final Set<String> TYPES=new HashSet<>(Arrays.asList("string","integer","number","boolean","time","enum","multi_enum","field","field_operator","field_value"));
    final JSONObject name,conditions;
    final Map<String,JSONObject> fields=new LinkedHashMap<>(),triggers=new LinkedHashMap<>(),actions=new LinkedHashMap<>();
    final int maxScenarios,maxConditions,maxDepth;
    static int mode(JSONObject caps){
        if(!caps.has("scenario_schema_version"))return LEGACY;
        Object v=caps.opt("scenario_schema_version");
        return v instanceof Integer&&(Integer)v==1?DYNAMIC:UNSUPPORTED;
    }
    static void require(boolean valid){if(!valid)throw new IllegalArgumentException("Неподдерживаемая или некорректная схема сценария");}
    static String string(JSONObject o,String k){
        Object v=o.opt(k);require(v instanceof String&&!((String)v).isEmpty()&&((String)v).length()<=MAX_TEXT);return (String)v;
    }
    static JSONArray array(JSONObject o,String key){
        JSONArray a=o.optJSONArray(key);require(a!=null&&a.length()<=MAX_ITEMS);return a;
    }
    static List<JSONObject> objects(JSONArray a){
        require(a!=null&&a.length()<=MAX_ITEMS);List<JSONObject> out=new ArrayList<>();
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);require(o!=null);out.add(o);}return out;
    }
    static int integer(JSONObject o,String key,int min,int max){
        Object v=o.opt(key);require(v instanceof Integer&&(Integer)v>=min&&(Integer)v<=max);return (Integer)v;
    }
    static boolean bool(JSONObject o,String k){Object v=o.opt(k);require(v instanceof Boolean);return Boolean.TRUE.equals(v);}
    static boolean scalar(Object v){return v instanceof String&&((String)v).length()<=MAX_TEXT||v instanceof Boolean||v instanceof Number&&Double.isFinite(((Number)v).doubleValue());}
    static boolean equal(Object a,Object b){return a instanceof Number&&b instanceof Number?Double.compare(((Number)a).doubleValue(),((Number)b).doubleValue())==0:a!=null&&a.equals(b);}
    static boolean optionExists(JSONArray options,Object value){for(JSONObject o:objects(options))if(equal(o.opt("value"),value))return true;return false;}
    static String optionLabel(JSONArray options,Object value){for(JSONObject o:objects(options))if(equal(o.opt("value"),value))return string(o,"label");return "Неизвестный вариант";}
    static void options(JSONArray a){
        List<Object> seen=new ArrayList<>();for(JSONObject o:objects(a)){Object v=o.opt("value");require(scalar(v));string(o,"label");for(Object old:seen)require(!equal(old,v));seen.add(v);}
    }
    RakScenarioSchema(JSONObject schema){
        require(integer(schema,"schema_version",1,1)==1);
        JSONObject limits=schema.optJSONObject("limits");require(limits!=null);
        maxScenarios=integer(limits,"max_scenarios",1,100);maxConditions=integer(limits,"max_conditions",1,100);maxDepth=integer(limits,"max_group_depth",1,8);
        integer(limits,"max_triggers",1,1);integer(limits,"max_actions",1,1);
        name=schema.optJSONObject("name");conditions=schema.optJSONObject("conditions");
        require(name!=null&&conditions!=null&&"name".equals(string(name,"key"))&&"string".equals(string(name,"type"))&&bool(name,"required"));
        descriptor(name,new LinkedHashMap<>());
        index(fields,array(schema,"fields"));index(triggers,array(schema,"triggers"));index(actions,array(schema,"actions"));
        bool(conditions,"optional");options(array(conditions,"groups"));for(JSONObject g:objects(array(conditions,"groups")))require(g.opt("value") instanceof String);array(conditions,"leaf");
    }
    private static void index(Map<String,JSONObject> map,JSONArray rows){
        for(JSONObject row:objects(rows)){String id=string(row,"id");string(row,"label");require(id.length()<=128&&map.put(id,row)==null);}
    }
    boolean fieldSupported(JSONObject f){
        try{String type=string(f,"type");require("number".equals(type)||"boolean".equals(type));bool(f,"available");require(f.isNull("unit")||f.opt("unit") instanceof String);options(array(f,"operators"));return true;}catch(RuntimeException e){return false;}
    }
    boolean availableField(JSONObject f,JSONObject d,boolean available){
        return f!=null&&fieldSupported(f)&&(!available||Boolean.TRUE.equals(f.opt("available")))&&(!d.has("field_type")||d.opt("field_type").equals(f.opt("type")));
    }
    private static void bounds(JSONObject d,String lower,String upper){
        if(d.has(lower))require(d.opt(lower) instanceof Number&&Double.isFinite(((Number)d.opt(lower)).doubleValue()));
        if(d.has(upper))require(d.opt(upper) instanceof Number&&Double.isFinite(((Number)d.opt(upper)).doubleValue()));
        if(d.has(lower)&&d.has(upper))require(d.optDouble(lower)<=d.optDouble(upper));
    }
    private static void lengths(JSONObject d,String lower,String upper,int max){
        int lo=d.has(lower)?integer(d,lower,0,max):0,hi=d.has(upper)?integer(d,upper,0,max):max;require(lo<=hi);
    }
    static void descriptor(JSONObject d,Map<String,JSONObject> previous){
        String key=string(d,"key"),type=string(d,"type");string(d,"label");bool(d,"required");
        require(key.length()<=128&&TYPES.contains(type)&&!previous.containsKey(key));
        if(d.has("field_type"))require("field".equals(type)&&Arrays.asList("number","boolean").contains(d.opt("field_type")));
        if("field_operator".equals(type)||"field_value".equals(type))require(previous.containsKey(string(d,"field_from"))&&"field".equals(previous.get(string(d,"field_from")).opt("type")));
        if(d.has("unit_from"))require(previous.containsKey(string(d,"unit_from"))&&"field".equals(previous.get(string(d,"unit_from")).opt("type")));
        if("enum".equals(type)||"multi_enum".equals(type))options(array(d,"options"));
        bounds(d,"minimum","maximum");lengths(d,"min_length","max_length",MAX_TEXT);lengths(d,"min_items","max_items",MAX_ITEMS);
        if(d.has("multiline"))bool(d,"multiline");if(d.has("literal"))bool(d,"literal");
        // Unknown semantic metadata must not silently change a supported descriptor.
        Set<String> supported=new HashSet<>(Arrays.asList("key","label","description","type","required","default","minimum","maximum","min_length","max_length","multiline","literal","options","min_items","max_items","field_type","field_from","unit_from"));
        for(java.util.Iterator<String> it=d.keys();it.hasNext();)require(supported.contains(it.next()));
    }
    Map<String,JSONObject> descriptors(JSONArray params){
        Map<String,JSONObject> out=new LinkedHashMap<>();for(JSONObject d:objects(params)){descriptor(d,out);out.put(string(d,"key"),d);}return out;
    }
    void constraints(JSONObject item,Map<String,JSONObject> params,JSONObject values){
        if(!item.has("constraints"))return;
        for(JSONObject constraint:objects(array(item,"constraints"))){
            require("different".equals(string(constraint,"type")));JSONArray keys=array(constraint,"keys");
            require(keys.length()==2&&keys.opt(0) instanceof String&&keys.opt(1) instanceof String);
            String a=keys.optString(0),b=keys.optString(1);require(!a.equals(b)&&params.containsKey(a)&&params.containsKey(b));
            if(values!=null)require(values.has(a)&&values.has(b)&&!equal(values.opt(a),values.opt(b)));
        }
    }
    boolean supported(JSONObject item){
        if(item==null)return false;
        try{Map<String,JSONObject> params=descriptors(array(item,"params"));require(!params.containsKey("type"));constraints(item,params,null);return true;}catch(RuntimeException e){return false;}
    }
    boolean leafSupported(){try{Map<String,JSONObject> d=descriptors(array(conditions,"leaf"));return d.keySet().equals(new HashSet<>(Arrays.asList("field","operator","value")))&&"field".equals(d.get("field").opt("type"))&&"field_operator".equals(d.get("operator").opt("type"))&&"field_value".equals(d.get("value").opt("type"));}catch(RuntimeException e){return false;}}
    boolean canOffer(JSONObject item,boolean action){
        if(!supported(item)||action&&!Boolean.TRUE.equals(item.opt("available")))return false;
        if(action&&!(item.opt("warning") instanceof String))return false;
        for(JSONObject d:objects(array(item,"params")))if("field".equals(d.opt("type"))&&bool(d,"required")&&choices(d,new JSONObject(),true).length()==0)return false;
        return true;
    }
    JSONArray choices(JSONObject d,JSONObject values,boolean onlyAvailable){
        String type=string(d,"type");if("enum".equals(type)||"multi_enum".equals(type))return array(d,"options");
        if("field_operator".equals(type)){
            JSONObject f=fields.get(values.optString(string(d,"field_from")));return f!=null&&fieldSupported(f)?array(f,"operators"):new JSONArray();
        }
        JSONArray result=new JSONArray();
        if("field".equals(type))for(JSONObject f:fields.values())if(availableField(f,d,onlyAvailable))try{result.put(new JSONObject().put("value",f.opt("id")).put("label",f.opt("label")));}catch(Exception e){throw new IllegalArgumentException(e);}
        return result;
    }
    String valueType(JSONObject d,JSONObject values){
        String type=string(d,"type");
        if("field_value".equals(type)){JSONObject f=fields.get(values.optString(string(d,"field_from")));require(f!=null&&fieldSupported(f));return string(f,"type");}
        return type;
    }
    String unit(JSONObject d,JSONObject values){
        String from=d.optString("unit_from",d.optString("field_from",""));JSONObject f=fields.get(values.optString(from));return f==null||f.isNull("unit")?"":f.optString("unit","");
    }
    void validateValue(JSONObject d,Object v,JSONObject values,boolean onlyAvailable){
        String kind=valueType(d,values);
        switch(kind){
            case "string":{
                require(v instanceof String);String s=(String)v;int n=s.codePointCount(0,s.length());
                require(n>=d.optInt("min_length",0)&&n<=d.optInt("max_length",MAX_TEXT));
                if(bool(d,"required")&&d.optInt("min_length",0)>0)require(s.codePoints().anyMatch(cp->!Character.isWhitespace(cp)&&!Character.isSpaceChar(cp)));
                if(Boolean.TRUE.equals(d.opt("literal")))require(!s.contains("{{")&&!s.contains("{%")&&!s.contains("{#"));
                for(int i=0;i<s.length();i++)require(!Character.isISOControl(s.charAt(i))||(Boolean.TRUE.equals(d.opt("multiline"))&&s.charAt(i)=='\n'));
                break;}
            case "time":require(v instanceof String&&((String)v).matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"));break;
            case "boolean":require(v instanceof Boolean);break;
            case "integer":case "number":{
                require(v instanceof Number);double n=((Number)v).doubleValue();require(Double.isFinite(n)&&n>=d.optDouble("minimum",-Double.MAX_VALUE)&&n<=d.optDouble("maximum",Double.MAX_VALUE));
                if("integer".equals(kind))require(n==Math.rint(n)&&n>=Integer.MIN_VALUE&&n<=Integer.MAX_VALUE);break;}
            case "field":require(v instanceof String&&availableField(fields.get(v),d,onlyAvailable));break;
            case "enum":case "field_operator":require(optionExists(choices(d,values,onlyAvailable),v));break;
            case "multi_enum":{
                require(v instanceof JSONArray);JSONArray a=(JSONArray)v;require(a.length()>=d.optInt("min_items",0)&&a.length()<=d.optInt("max_items",MAX_ITEMS));
                List<Object> seen=new ArrayList<>();for(int i=0;i<a.length();i++){Object x=a.opt(i);require(optionExists(choices(d,values,onlyAvailable),x));for(Object old:seen)require(!equal(old,x));seen.add(x);}break;}
            default:throw new IllegalArgumentException("Неизвестный тип параметра");
        }
    }
    void validateParams(JSONArray params,JSONObject values,boolean onlyAvailable){
        require(values!=null);Map<String,JSONObject> map=descriptors(params);
        for(java.util.Iterator<String> i=values.keys();i.hasNext();)require(map.containsKey(i.next()));
        for(Map.Entry<String,JSONObject> entry:map.entrySet()){JSONObject d=entry.getValue();String k=entry.getKey();
            if(!values.has(k)){require(!bool(d,"required"));continue;}validateValue(d,values.opt(k),values,onlyAvailable);}
    }
    static JSONObject without(JSONObject o,String key)throws Exception{JSONObject v=new JSONObject(o.toString());v.remove(key);return v;}
    int validateCondition(JSONObject node,int depth,boolean onlyAvailable)throws Exception{
        require(node!=null&&depth<=maxDepth);
        if(node.has("group")){
            require(depth<maxDepth&&node.length()==2&&optionExists(array(conditions,"groups"),node.opt("group")));
            JSONArray children=array(node,"children");require(children.length()>0&&children.length()<=maxConditions);
            int count=0;for(JSONObject child:objects(children)){count+=validateCondition(child,depth+1,onlyAvailable);require(count<=maxConditions);}return count;
        }
        require(leafSupported());validateParams(array(conditions,"leaf"),node,onlyAvailable);return 1;
    }
    void validate(JSONObject spec,boolean onlyAvailable)throws Exception{validate(spec,onlyAvailable,onlyAvailable);}
    void validate(JSONObject spec,boolean onlyAvailable,boolean actionAvailable)throws Exception{
        require(spec!=null&&spec.has("conditions"));validateValue(name,spec.opt("name"),spec,onlyAvailable);
        JSONObject t=spec.optJSONObject("trigger");require(t!=null);JSONObject trigger=triggers.get(string(t,"type"));require(supported(trigger));
        JSONObject tv=without(t,"type");JSONArray tp=array(trigger,"params");validateParams(tp,tv,onlyAvailable);constraints(trigger,descriptors(tp),tv);
        JSONObject act=actions.get(string(spec,"action"));require(supported(act)&&(!actionAvailable||canOffer(act,true)));
        JSONArray ap=array(act,"params");JSONObject av=spec.optJSONObject("action_params");
        if(ap.length()==0)require(!spec.has("action_params"));else{require(av!=null);validateParams(ap,av,onlyAvailable);constraints(act,descriptors(ap),av);}
        require(spec.length()==(ap.length()==0?4:5));
        if(spec.isNull("conditions"))require(bool(conditions,"optional"));else validateCondition(spec.optJSONObject("conditions"),0,onlyAvailable);
    }
    boolean supportsSpec(JSONObject spec,boolean onlyAvailable){return supportsSpec(spec,onlyAvailable,onlyAvailable);}
    boolean supportsSpec(JSONObject spec,boolean onlyAvailable,boolean actionAvailable){try{validate(spec,onlyAvailable,actionAvailable);return true;}catch(Exception e){return false;}}
    String actionLabel(String id){JSONObject row=actions.get(id);return row==null?"Неизвестное действие":string(row,"label");}
    String warning(String id){JSONObject row=actions.get(id);return row!=null&&row.opt("warning") instanceof String?row.optString("warning"):"";}
    String describeValue(JSONObject d,Object value,JSONObject values){
        try{String type=valueType(d,values);
            if("field".equals(type)){JSONObject f=fields.get(value);return f==null?"Неизвестное показание":string(f,"label")+(Boolean.TRUE.equals(f.opt("available"))?"":" (недоступно)");}
            if("enum".equals(type)||"field_operator".equals(type))return optionLabel(choices(d,values,false),value);
            if("multi_enum".equals(type)){JSONArray a=(JSONArray)value;List<String> labels=new ArrayList<>();for(int i=0;i<a.length();i++)labels.add(optionLabel(choices(d,values,false),a.opt(i)));return android.text.TextUtils.join(", ",labels);}
            if("boolean".equals(type))return Boolean.TRUE.equals(value)?"Включено":"Выключено";
            return String.valueOf(value)+(unit(d,values).isEmpty()?"":" "+unit(d,values));
        }catch(RuntimeException e){return "Неподдерживаемое значение";}
    }
    String describeParams(JSONArray params,JSONObject values){
        if(values==null)return "Недоступно";List<String> lines=new ArrayList<>();
        for(JSONObject d:objects(params))if(values.has(string(d,"key")))lines.add(string(d,"label")+": "+describeValue(d,values.opt(string(d,"key")),values));
        return android.text.TextUtils.join("\n",lines);
    }
    String describeTrigger(JSONObject t){
        if(t==null)return "Недоступно";JSONObject row=triggers.get(t.optString("type"));if(!supported(row))return "Неподдерживаемый триггер";
        return string(row,"label")+"\n"+describeParams(array(row,"params"),t);
    }
    String describeCondition(JSONObject node){return describeCondition(node,0);}
    String describeCondition(JSONObject node,int depth){
        if(node==null)return "Нет дополнительных проверок";if(depth>maxDepth)return "Неподдерживаемая группа";
        if(node.has("group")){JSONArray children=node.optJSONArray("children");if(children==null)return "Неподдерживаемая группа";List<String> parts=new ArrayList<>();for(JSONObject child:objects(children))parts.add(describeCondition(child,depth+1));return "("+android.text.TextUtils.join(" "+optionLabel(array(conditions,"groups"),node.opt("group"))+" ",parts)+")";}
        return leafSupported()?describeParams(array(conditions,"leaf"),node):"Неподдерживаемая проверка";
    }
    String describeAction(JSONObject spec){
        JSONObject row=actions.get(spec.optString("action"));if(row==null)return "Неизвестное действие";
        return string(row,"label")+(supported(row)&&row.optJSONArray("params").length()>0?"\n"+describeParams(array(row,"params"),spec.optJSONObject("action_params")):"");
    }
}
