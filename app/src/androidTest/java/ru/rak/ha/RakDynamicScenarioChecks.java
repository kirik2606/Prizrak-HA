package ru.rak.ha;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.widget.LinearLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.concurrent.atomic.AtomicReference;

/** Synthetic catalog and actual loopback HA. Never execute an autonomous trigger. */
final class RakDynamicScenarioChecks {
    static void require(boolean value,String label){if(!value)throw new AssertionError(label);}
    static JSONObject spec(String action)throws Exception{
        JSONObject out=new JSONObject().put("name","Synthetic "+action).put("trigger",new JSONObject().put("type","time")
            .put("at","12:34").put("weekdays",new JSONArray().put(0))).put("conditions",JSONObject.NULL).put("action",action);
        if("notify".equals(action))out.put("action_params",new JSONObject().put("title","Synthetic title").put("message","Literal\nmessage"));
        return out;
    }
    static RakScenarioSchema read(Context c)throws Exception{
        try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){
            require(RakScenarioSchema.mode(s.capabilities())==RakScenarioSchema.DYNAMIC,"schema version advertised");
            return s.scenarioSchema();
        }
    }
    static void restricted(Context c)throws Exception{
        try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){
            RakScenarioSchema schema=s.scenarioSchema();
            require(!schema.canOffer(schema.actions.get("guard_on"),true)&&!schema.canOffer(schema.actions.get("guard_off"),true),"denied guard actions hidden");
            require(schema.canOffer(schema.actions.get("notify"),true),"notify available");
            require(!schema.supportsSpec(spec("guard_on"),true),"denied guard spec");
            require(schema.supportsSpec(spec("guard_on"),false),"old guard readable");
            // Deliberately falsify the local presentation-only catalog. The real server must still refuse.
            schema.actions.get("guard_on").put("available",true);
            boolean refused=false;try{s.createDynamic(spec("guard_on"),schema,true);}catch(RakApiTransport.Refused expected){refused=true;}
            require(refused,"server independently rejects denied guard action");
        }
        try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){require(s.scenarios().getJSONArray("scenarios").length()==0,"no rejected mutation");}
    }
    static void wire(Context c)throws Exception{
        for(String action:new String[]{"start","stop","guard_on","guard_off","notify"}){
            try(RakApiSession s=RakApiSession.connect(c,RakApiProfiles.active(c))){
                require(RakScenarioSchema.mode(s.capabilities())==RakScenarioSchema.DYNAMIC,"dynamic mode");
                RakScenarioSchema schema=s.scenarioSchema();
                require(schema.canOffer(schema.actions.get(action),true)&&!schema.warning(action).isEmpty(),"catalog action/warning "+action);
                require(s.scenarios().getJSONArray("scenarios").length()==0,"initial empty");
                JSONObject spec=spec(action);
                require(schema.supportsSpec(spec,true),"valid dynamic spec "+action);
                boolean rejected=false;try{s.createDynamic(spec,schema,false);}catch(IllegalArgumentException expected){rejected=true;}
                require(rejected,"confirmation required");
                if("notify".equals(action)){
                    JSONObject invalid=spec(action);invalid.getJSONObject("action_params").put("message","{{not_literal}}");
                    require(!schema.supportsSpec(invalid,true),"template rejected");
                }
                JSONObject created=s.createDynamic(spec,schema,true);String id=created.getString("scenario_id");
                require(!created.getBoolean("enabled"),"created disabled");
                JSONObject actual=s.scenarioDynamic(id);require(actual.getBoolean("supported"),"dynamic get supported");
                JSONObject got=actual.getJSONObject("spec");
                require(action.equals(got.getString("action"))&&schema.supportsSpec(got,true),"round trip "+action);
                if("notify".equals(action))require("Literal\nmessage".equals(got.getJSONObject("action_params").getString("message")),"literal multiline round trip");
                if(!"start".equals(action)&&!"stop".equals(action))require(!s.scenario(id).getBoolean("supported"),"legacy never misinterprets new action");
                JSONObject copy=s.copyDynamic(id,"Synthetic copy",schema,true);String cid=copy.getString("scenario_id");
                require(!copy.getBoolean("enabled")&&!cid.equals(id),"copy disabled");
                require(action.equals(s.scenarioDynamic(cid).getJSONObject("spec").getString("action")),"copy action");
                s.deleteScenario(cid,true);
                // The HA autonomous grant is deliberately NOT enabled by the harness.
                require(s.enableDynamic(id,true).getBoolean("enabled"),"dynamic enable");
                require(!s.setScenarioEnabled(id,false,true).getBoolean("enabled"),"common disable");
                s.deleteScenario(id,true);
                require(s.scenarios().getJSONArray("scenarios").length()==0,"removed both");
                s.scenarioResults("");
            }
        }
    }
    static JSONObject param(String key,String type,Object defaultValue)throws Exception{
        JSONObject d=new JSONObject().put("key",key).put("label","Synthetic "+key).put("type",type).put("required",true);
        if(defaultValue!=null)d.put("default",defaultValue);return d;
    }
    static JSONObject entry(String id,JSONArray params,boolean available)throws Exception{
        return new JSONObject().put("id",id).put("label","Synthetic "+id).put("params",params).put("available",available).put("warning","Synthetic warning");
    }
    static JSONObject raw(RakScenarioSchema schema)throws Exception{
        return new JSONObject().put("schema_version",1).put("locale","ru").put("name",schema.name)
            .put("limits",new JSONObject().put("max_scenarios",schema.maxScenarios).put("max_triggers",1)
                .put("max_conditions",schema.maxConditions).put("max_group_depth",schema.maxDepth).put("max_actions",1))
            .put("conditions",schema.conditions).put("fields",new JSONArray(schema.fields.values()))
            .put("triggers",new JSONArray(schema.triggers.values())).put("actions",new JSONArray(schema.actions.values()));
    }
    static RakScenarioSchema extended(RakScenarioSchema schema)throws Exception{
        JSONObject raw=raw(schema);
        JSONArray operators=new JSONArray().put(RakDynamicScenarioEditor.option("gt","Выше"));
        raw.getJSONArray("fields").put(new JSONObject().put("id","future_metric").put("label","Future metric")
            .put("type","number").put("unit","kPa").put("available",true).put("operators",operators));
        raw.getJSONArray("fields").put(new JSONObject().put("id","unavailable_metric").put("label","Unavailable")
            .put("type","number").put("unit","kPa").put("available",false).put("operators",operators));
        raw.getJSONArray("fields").put(new JSONObject().put("id","unknown_metric").put("label","Unknown")
            .put("type","future_type").put("unit",JSONObject.NULL).put("available",true).put("operators",operators));
        JSONArray opts=new JSONArray().put(RakDynamicScenarioEditor.option("new_choice","Новый вариант"));
        JSONArray params=new JSONArray().put(param("source","field","future_metric").put("field_type","number"))
            .put(param("comparison","field_operator","gt").put("field_from","source"))
            .put(param("threshold","field_value",5.5).put("field_from","source").put("minimum",1).put("maximum",10))
            .put(param("mode","enum","new_choice").put("options",opts))
            .put(param("options","multi_enum",new JSONArray().put("new_choice")).put("options",opts).put("min_items",1))
            .put(param("active","boolean",true)).put(param("clock","time","08:00"))
            .put(param("count","integer",3).put("minimum",1).put("maximum",5));
        raw.getJSONArray("triggers").put(entry("future_trigger",params,true));
        raw.getJSONArray("actions").put(entry("future_action",new JSONArray()
            .put(param("message","string","Literal\ntext").put("literal",true).put("multiline",true).put("max_length",100))
            .put(param("optional","string",null).put("required",false)),true));
        raw.getJSONArray("actions").put(entry("future_unknown",new JSONArray().put(param("x","unknown_type",null)),true));
        raw.getJSONArray("actions").put(entry("future_denied",new JSONArray(),false));
        raw.getJSONArray("triggers").put(entry("future_constraint",new JSONArray(),true)
            .put("constraints",new JSONArray().put(new JSONObject().put("type","unknown_constraint").put("keys",new JSONArray()))));
        return new RakScenarioSchema(raw);
    }
    static boolean has(RakDynamicScenarioEditor.Choice c,String id){for(JSONObject o:c.options)if(id.equals(o.opt("value")))return true;return false;}
    static void select(RakDynamicScenarioEditor.Choice c,String id){
        for(int i=0;i<c.options.size();i++)if(id.equals(c.options.get(i).opt("value"))){c.view.setSelection(i+1);return;}
        throw new AssertionError("Missing choice "+id);
    }
    static void ui(Instrumentation instrumentation,Context context)throws Exception{
        RakScenarioSchema schema=read(context),future=extended(schema);
        require(RakScenarioSchema.mode(new JSONObject())==RakScenarioSchema.LEGACY,"legacy only absent");
        require(RakScenarioSchema.mode(new JSONObject().put("scenario_schema_version",2))==RakScenarioSchema.UNSUPPORTED,"unknown version");
        require(RakScenarioSchema.mode(new JSONObject().put("scenario_schema_version","1"))==RakScenarioSchema.UNSUPPORTED,"wrong version type");
        boolean invalid=false;try{new RakScenarioSchema(raw(schema).put("schema_version",2));}catch(IllegalArgumentException expected){invalid=true;}
        require(invalid,"unknown catalog version rejected");
        require(!future.canOffer(future.actions.get("future_unknown"),true)&&!future.canOffer(future.triggers.get("future_constraint"),false),"unknown primitive/constraint not offered");
        require("Synthetic future_action".equals(future.actionLabel("future_action"))&&"Неизвестное действие".equals(future.actionLabel("not_in_catalog")),"journal names dynamic");
        MainActivity a=(MainActivity)instrumentation.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            AtomicReference<Throwable> error=new AtomicReference<>();
            instrumentation.runOnMainSync(()->{
                try{
                    LinearLayout root=a.vertical();
                    RakDynamicScenarioEditor editor=new RakDynamicScenarioEditor(a.cloud,root,schema);
                    editor.identity.parameters.get("name").edit.setText("Synthetic UI");
                    select(editor.trigger.selector,"time");editor.trigger.render();editor.trigger.form.parameters.get("at").edit.setText("08:30");
                    for(String action:new String[]{"start","stop","guard_on","guard_off","notify"}){
                        select(editor.action.selector,action);editor.action.render();
                        if("notify".equals(action)){
                            editor.action.form.parameters.get("title").edit.setText("Synthetic");
                            editor.action.form.parameters.get("message").edit.setText("Line one\nLine two");
                        }
                        JSONObject spec=editor.spec();require(action.equals(spec.getString("action")),"UI action "+action);
                        require(spec.getJSONObject("trigger").getJSONArray("weekdays").length()==7,"catalog default days");
                    }
                    RakDynamicScenarioEditor extra=new RakDynamicScenarioEditor(a.cloud,a.vertical(),future);
                    require(!has(extra.action.selector,"future_unknown")&&!has(extra.action.selector,"future_denied")&&!has(extra.trigger.selector,"future_constraint"),"hidden unsupported elements");
                    extra.identity.parameters.get("name").edit.setText("Future test");
                    select(extra.trigger.selector,"future_trigger");extra.trigger.render();
                    select(extra.action.selector,"future_action");extra.action.render();
                    RakDynamicScenarioEditor.Parameter field=extra.trigger.form.parameters.get("source");
                    require(has(field.choice,"future_metric")&&!has(field.choice,"unknown_metric")&&!has(field.choice,"unavailable_metric"),"field choices filtered");
                    JSONObject built=extra.spec();JSONObject trigger=built.getJSONObject("trigger");
                    require("future_trigger".equals(trigger.getString("type"))&&"future_action".equals(built.getString("action")),"new IDs round trip");
                    require(trigger.get("count") instanceof Integer&&trigger.getDouble("threshold")==5.5&&trigger.getBoolean("active"),"typed parameters");
                    require("new_choice".equals(trigger.getJSONArray("options").getString(0)),"multi_enum value");
                    require(!built.getJSONObject("action_params").has("optional"),"optional parameter omitted");
                    require(future.describeTrigger(trigger).contains("kPa"),"dynamic units");
                    require(future.describeAction(built).contains("Literal\ntext"),"dynamic details");
                    extra.trigger.form.parameters.get("threshold").edit.setText("99");
                    boolean rejected=false;try{extra.spec();}catch(IllegalArgumentException expected){rejected=true;}
                    require(rejected,"numeric range checked");
                    extra.trigger.reset();
                    rejected=false;try{extra.spec();}catch(IllegalArgumentException expected){rejected=true;}
                    require(rejected,"trigger cross clears mandatory selection");
                }catch(Throwable failure){error.set(failure);}
            });
            if(error.get()!=null)throw new AssertionError("Dynamic UI assertion",error.get());
        }finally{instrumentation.runOnMainSync(a::finish);instrumentation.waitForIdleSync();}
    }
}
