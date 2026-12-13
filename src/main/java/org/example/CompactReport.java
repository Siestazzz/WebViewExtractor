package org.example;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import com.google.gson.stream.JsonWriter;

/** Display-only aggregation. The detailed report retains receiver identities. */
final class CompactReport {
    private static final List<String> CAPABILITIES=List.of("bridges","callbacks","settings");

    // One report-local table per concrete implementation. Keep each observed
    // member set intact, including partial delegations and unresolved bindings.
    private static final class CallbackIndex {
        final Map<String,Map<List<String>,Integer>> ids=new TreeMap<>();
        final JsonObject tables=new JsonObject();

        void add(JsonObject fact,Map<String,Set<Integer>> refs){
            String impl=descriptor(string(fact,"implementation"));
            SortedSet<String> signatures=new TreeSet<>();
            for(JsonElement member:array(fact,"members")){
                String signature=string(member.getAsJsonObject(),"signature");
                if(!signature.equals("unknown"))signatures.add(signature);
            }
            var variants=ids.computeIfAbsent(impl,k->new LinkedHashMap<>());
            int id=variants.computeIfAbsent(List.copyOf(signatures),k->variants.size());
            refs.computeIfAbsent(impl,k->new TreeSet<>()).add(id);
        }

        JsonObject render(){
            ids.forEach((impl,variants)->tables.add(impl,Main.JSON.toJsonTree(variants.keySet())));
            return tables;
        }
    }

    private static final class ViewGroup {
        int size;
        final SortedSet<String> bridges=new TreeSet<>(), callbacks=new TreeSet<>();
        final Set<String> settings=new TreeSet<>();
        final Map<String,Set<Integer>> callbackRefs=new TreeMap<>();

        void add(JsonObject view){
            size++;
            for(JsonElement item:array(view,"bridges"))bridges.add(item.getAsString());
            for(JsonElement item:array(view,"callbacks"))callbacks.add(item.getAsString());
            for(var ref:view.getAsJsonObject("callbackRefs").entrySet()){
                var ids=callbackRefs.computeIfAbsent(ref.getKey(),k->new TreeSet<>());
                for(var id:ref.getValue().getAsJsonArray())ids.add(id.getAsInt());
            }
            for(JsonElement item:array(view,"settings")){
                JsonObject setting=item.getAsJsonObject();
                settings.add(string(setting,"signature")+" = "+Main.JSON.toJson(setting.get("parameters")));
            }
        }

        JsonObject render(String type,Map<String,SortedSet<String>> index){
            JsonObject row=new JsonObject(), totals=new JsonObject();
            row.addProperty("signature",type);
            row.addProperty("merged_count",size);
            totals.addProperty("bridges",bridges.size());
            totals.addProperty("callbacks",callbacks.size());
            totals.addProperty("settings",settings.size());
            row.add("counts",totals);
            row.add("bridges",owners(bridges,index));
            row.add("callbacks",Main.JSON.toJsonTree(callbackRefs));
            row.add("settings",Main.JSON.toJsonTree(settings));
            return row;
        }
    }
    private static JsonArray owners(Set<String> signatures,Map<String,SortedSet<String>> index){
        Set<String> classes=new TreeSet<>();
        for(String signature:signatures){
            int split=signature.indexOf(";->");
            String owner=split<0?signature:signature.substring(0,split+1);
            classes.add(owner);
            var methods=index.computeIfAbsent(owner,k->new TreeSet<>());
            if(split>=0)methods.add(signature.substring(split+3));
        }
        return Main.JSON.toJsonTree(classes).getAsJsonArray();
    }
    private static JsonObject totals(JsonArray rows){
        JsonObject result=new JsonObject();
        for(String key:CAPABILITIES){
            int n=0;
            for(var row:rows)n+=row.getAsJsonObject().getAsJsonObject("counts").get(key).getAsInt();
            result.addProperty(key,n);
        }
        return result;
    }
    private static void groupMethods(JsonObject report){
        JsonObject meta=report.getAsJsonObject("metadata");
        meta.addProperty("schema_version",7);
        meta.addProperty("projection","class_method_index");
        meta.addProperty("counts_semantics","Distinct signatures per Activity and WebView type, summed across groups. Includes candidates and class fallbacks. merged_count counts source entries.");
        meta.addProperty("layout","methods is the Bridge union by class. callbacks[implementation] lists zero-based variants in callback_methods[implementation]. Empty variants denote class fallbacks. Settings: signature = JSON argument array.");
        Map<String,SortedSet<String>> index=new TreeMap<>();
        int viewCount=0;
        JsonArray hosts=report.getAsJsonArray("activities");
        for(var element:hosts){
            JsonObject host=element.getAsJsonObject();
            Map<String,ViewGroup> groups=new TreeMap<>();
            for(var item:array(host,"webviews")){
                JsonObject view=item.getAsJsonObject();
                groups.computeIfAbsent(string(view,"signature"),k->new ViewGroup()).add(view);
            }
            JsonArray views=new JsonArray();
            groups.forEach((name,group)->views.add(group.render(name,index)));
            viewCount+=views.size();
            host.add("original_counts",host.get("counts"));
            JsonObject counts=totals(views);
            counts.addProperty("webviews",views.size());
            host.add("counts",counts);
            host.add("webviews",sorted(views));
        }
        report.add("original_counts",report.get("counts"));
        JsonObject counts=totals(hosts);
        counts.addProperty("activities",hosts.size());
        counts.addProperty("webviews",viewCount);
        report.add("counts",counts);
        report.add("activities",sorted(hosts));
        report.add("methods",Main.JSON.toJsonTree(index));
    }
    static void writeFormatted(JsonObject report, Writer out) throws IOException {
        JsonWriter writer=Main.COMPACT_JSON.newJsonWriter(out);
        writeRow(writer,report);
    }
    private static void writeRow(JsonWriter writer, JsonObject row) throws IOException {
        writer.beginObject();
        for(var entry:row.entrySet()){
            String key=entry.getKey();
            JsonElement value=entry.getValue();
            writer.name(key);
            switch(key){
                case "activities", "webviews" -> {
                    writer.beginArray();
                    for(JsonElement item:value.getAsJsonArray())writeRow(writer,item.getAsJsonObject());
                    writer.endArray();
                }
                case "counts", "original_counts" -> writer.jsonValue(Main.JSON.toJson(value));
                default -> Main.COMPACT_JSON.toJson(value,writer);
            }
        }
        writer.endObject();
    }
    static JsonArray array(JsonObject o,String key){return o.has(key)&&o.get(key).isJsonArray()?o.getAsJsonArray(key):new JsonArray();}
    static String string(JsonObject o,String key){return o.has(key)&&!o.get(key).isJsonNull()?o.get(key).getAsString():"unknown";}
    static String descriptor(String s){return s.equals("unknown")||s.startsWith("L")&&s.endsWith(";")?s:"L"+s.replace('.','/')+";";}
    static JsonObject counts(int activities,int views,int bridges,int settings,int callbacks){
        JsonObject c=new JsonObject();c.addProperty("activities",activities);c.addProperty("webviews",views);c.addProperty("bridges",bridges);c.addProperty("settings",settings);c.addProperty("callbacks",callbacks);return c;
    }
    static JsonObject project(JsonObject full){
        JsonObject out=new JsonObject(),meta=new JsonObject();
        meta.addProperty("sort_order","bridges DESC, callbacks DESC, settings DESC, signature ASC");
        for(String key:List.of("package","version","apk_sha256","status","wall_seconds","target_seconds","hard_seconds"))if(full.has(key))meta.add(key,full.get(key));
        if(full.has("metrics")){JsonObject m=full.getAsJsonObject("metrics");for(String key:List.of("elapsed_seconds","processed_activities","manifest_activities","started_activities","initial_pass_activities","traversal_finished_activities","budget_exhausted_activities","pending_activities","not_started_activities","initial_pass_seconds","scheduling_stage","discarded_contexts","provisional_facts"))if(m.has(key))meta.add(key,m.get(key));}
        meta.addProperty("detailed_report","capabilities.json");
        meta.addProperty("settings_semantics","Observed argument alternatives, not final state; null means unresolved.");
        CallbackIndex callbackIndex=new CallbackIndex();
        out.add("metadata",meta);JsonArray hosts=new JsonArray();int tv=0,tb=0,ts=0,tc=0;
        for(JsonElement ae:array(full,"activities")){
            JsonObject a=ae.getAsJsonObject(),host=new JsonObject();host.addProperty("signature",descriptor(string(a,"activity")));
            Map<String,JsonObject> identities=new LinkedHashMap<>();Map<String,List<JsonObject>> facts=new LinkedHashMap<>();
            for(JsonElement fe:array(a,"facts")){JsonObject f=fe.getAsJsonObject();if(!f.has("webview"))continue;JsonObject w=f.getAsJsonObject("webview");String id=w.toString();identities.putIfAbsent(id,w);facts.computeIfAbsent(id,k->new ArrayList<>()).add(f);}
            JsonArray views=new JsonArray();int hb=0,hs=0,hc=0;
            for(var entry:facts.entrySet()){
                Map<String,Set<Integer>> refs=new TreeMap<>();
                TreeSet<String> bridges=new TreeSet<>(),callbacks=new TreeSet<>();TreeMap<String,JsonObject> settings=new TreeMap<>();
                for(JsonObject f:entry.getValue()){
                    String kind=string(f,"kind");
                    if(kind.equals("callback"))callbackIndex.add(f,refs);
                    if(kind.equals("bridge")||kind.equals("message_bridge")||kind.equals("callback")){
                        Set<String> target=kind.equals("callback")?callbacks:bridges;JsonArray members=array(f,"members");
                        for(JsonElement me:members){String sig=string(me.getAsJsonObject(),"signature");if(!sig.equals("unknown"))target.add(sig);}
                        if(members.isEmpty())target.add(descriptor(string(f,"implementation")));
                    }else if(kind.equals("setting")||kind.equals("global_setting")){
                        JsonObject setting=new JsonObject();String api=string(f,"api");setting.addProperty("signature",api);
                        JsonArray params=new JsonArray(),args=array(f,"arguments");List<String> types=parameters(api);int start=Math.max(0,args.size()-types.size());
                        for(int i=0;i<types.size();i++)params.add(start+i<args.size()?value(args.get(start+i).getAsJsonObject(),types.get(i)):JsonNull.INSTANCE);
                        setting.add("parameters",params);settings.put(setting.toString(),setting);
                    }
                }
                JsonObject view=new JsonObject();view.addProperty("signature",descriptor(string(identities.get(entry.getKey()),"type")));
                view.add("callbackRefs",Main.JSON.toJsonTree(refs));
                view.add("counts",counts(0,1,bridges.size(),settings.size(),callbacks.size()));
                view.add("bridges",Main.JSON.toJsonTree(bridges));JsonArray ss=new JsonArray();settings.values().forEach(ss::add);view.add("settings",ss);view.add("callbacks",Main.JSON.toJsonTree(callbacks));views.add(view);
                hb+=bridges.size();hs+=settings.size();hc+=callbacks.size();
            }
            host.add("counts",counts(1,views.size(),hb,hs,hc));host.add("webviews",sorted(views));hosts.add(host);tv+=views.size();tb+=hb;ts+=hs;tc+=hc;
        }
        out.add("counts",counts(hosts.size(),tv,tb,ts,tc));out.add("activities",hosts);groupMethods(out);
        out.add("callback_methods",callbackIndex.render());
        return out;
    }
    static JsonArray sorted(JsonArray items){
        List<JsonObject> rows=new ArrayList<>();items.forEach(e->rows.add(e.getAsJsonObject()));
        Comparator<JsonObject> order=(a,b)->{
            for(String key:List.of("bridges","callbacks","settings")){
                int cmp=Integer.compare(b.getAsJsonObject("counts").get(key).getAsInt(),a.getAsJsonObject("counts").get(key).getAsInt());
                if(cmp!=0)return cmp;
            }
            return string(a,"signature").compareTo(string(b,"signature"));
        };
        rows.sort(order);JsonArray result=new JsonArray();rows.forEach(result::add);return result;
    }
    /** Project from compact to guarantee identical counts and ordering without re-analysis. */
    static JsonObject countsOnly(JsonObject compact){
        JsonObject result=compact.deepCopy();
        result.remove("methods");
        result.remove("callback_methods");
        result.getAsJsonObject("metadata").remove("layout");
        result.getAsJsonObject("metadata").addProperty("projection","counts_only");
        for(JsonElement host:array(result,"activities"))for(JsonElement view:array(host.getAsJsonObject(),"webviews")){
            JsonObject row=view.getAsJsonObject();row.remove("bridges");row.remove("settings");row.remove("callbacks");
        }
        return result;
    }
    static List<String> parameters(String signature){
        List<String> types=new ArrayList<>();int i=signature.indexOf('(')+1,end=signature.indexOf(')');if(i==0||end<0)return types;
        while(i<end){int start=i;while(signature.charAt(i)=='[')i++;if(signature.charAt(i)=='L')i=signature.indexOf(';',i)+1;else i++;types.add(signature.substring(start,i));}return types;
    }
    static JsonElement value(JsonObject v,String type){
        if(string(v,"kind").equals("union")){TreeMap<String,JsonElement> alternatives=new TreeMap<>();for(JsonElement a:array(v,"args")){JsonElement val=value(a.getAsJsonObject(),type);alternatives.put(val.toString(),val);}JsonArray values=new JsonArray();alternatives.values().forEach(values::add);JsonObject result=new JsonObject();result.add("alternatives",values);return result;}
        if(!v.has("literal")||v.get("literal").isJsonNull())return JsonNull.INSTANCE;
        String literal=v.get("literal").getAsString();if(type.equals("Z")){if(literal.equals("1")||literal.equals("true"))return new JsonPrimitive(true);if(literal.equals("0")||literal.equals("false"))return new JsonPrimitive(false);}
        return new JsonPrimitive(literal);
    }
}
