package org.example;

import java.util.*;
import org.jf.dexlib2.iface.Method;
import static org.example.DexFlow.*;
import static org.example.CapabilityEngine.*;

/** Demand model for a local map of literal class tokens supplied by a module
 * selected from an instance's fixed Class[] field. Never scan all subtypes. */
final class ClassRegistry {
    private ClassRegistry(){}
    private static V uncast(V value){
        while(value.kind().equals("cast")&&value.args().size()==1)value=value.args().getFirst();
        return value;
    }

    static V lookup(V map,V key){
        if(!map.kind().equals("return")||map.args().size()!=1)return null;
        V factory=uncast(map.args().getFirst());
        if(!factory.kind().equals("return")||factory.args().size()!=2||
            !factory.id().contains("(Ljava/lang/Class;)L"))return null;
        V element=uncast(factory.args().get(1));
        if(!element.kind().equals("array_element")||element.args().size()!=2)return null;
        V list=uncast(element.args().getFirst());
        if(!list.kind().equals("return")||!list.id().endsWith("()[Ljava/lang/Class;")||
            !list.args().equals(List.of(factory.args().getFirst()))||factory.args().getFirst().equals(UNKNOWN))return null;
        if(!Objects.equals(owner(list.id()),owner(factory.id())))return null;
        // Keep the provider and selector symbols, without recursively expanding
        // two copies of the same object expression at every call.
        return expr("class_registry","java.lang.Class",map.id(),List.of(
            V.of("method",null,factory.id()),V.of("method",null,list.id()),element.args().get(1),key));
    }

    private static List<V> tokens(Summary init,V array){
        if(!"[Ljava/lang/Class;".equals(array.type()))return null;
        if(array.kind().equals("array"))return array.args();
        if(!array.kind().equals("array_new")||array.args().size()!=1)return null;
        Long count=number(array.args().getFirst());
        if(count==null||count<1||count>32)return null;
        V[] values=new V[count.intValue()];
        for(Write w:init.writes())if(w.receiver().equals(array)){
            if(!w.field().startsWith("$element:"))return null;
            int slot;
            try{slot=Integer.parseInt(w.field().substring(9));}
            catch(NumberFormatException dynamic){return null;}
            if(slot<0||slot>=values.length||values[slot]!=null)return null;
            values[slot]=w.value();
        }
        if(Arrays.asList(values).contains(null))return null;
        return List.of(values);
    }

    static V resolve(V expression,CapabilityEngine engine,Job job,CapabilityEngine.Host h,int depth,Set<String> visiting){
        var idx=engine.idx;
        Method factory=idx.resolve(expression.args().get(0).id());
        Method getter=idx.resolve(expression.args().get(1).id());
        Method provider=idx.resolve(expression.id());
        if(factory==null||getter==null||provider==null)return UNKNOWN;
        Summary fs=engine.flow.summary(factory),gs=engine.flow.summary(getter);
        if(fs.truncated()||gs.truncated()||gs.returns().size()!=1)return UNKNOWN;
        boolean constructs=fs.returns().stream().map(ClassRegistry::uncast).anyMatch(v->
            ReflectiveFactories.CLASS_NEW.equals(v.id())&&v.args().size()==1&&v.args().getFirst().kind().equals("param")&&v.args().getFirst().id().equals("1"));
        V field=gs.returns().getFirst();
        if(!constructs||!field.kind().equals("field")||!idx.finalFields.contains(field.id())
            ||field.args().size()!=1||!field.args().getFirst().kind().equals("param")||!field.args().getFirst().id().equals("0"))return UNKNOWN;
        List<V> classes=null;
        for(String writer:idx.fieldWriters.getOrDefault(field.id(),Set.of())){
            Method m=idx.resolve(writer);
            if(m==null||!m.getName().equals("<init>")||!m.getDefiningClass().equals(getter.getDefiningClass()))return UNKNOWN;
            Summary init=engine.flow.summary(m);
            if(init.truncated())return UNKNOWN;
            for(Write w:init.writes())if(field.id().equals(w.field())){
                V arr=w.value();
                var tokens=tokens(init,arr);
                if(tokens==null||tokens.size()>32||tokens.stream().anyMatch(v->!knownClass(v)))return UNKNOWN;
                if(classes!=null&&!classes.equals(tokens))return UNKNOWN;
                classes=tokens;
            }
        }
        if(classes==null)return UNKNOWN;
        Long selected=number(engine.eval(expression.args().get(2),job,h,depth+1,new HashSet<>(visiting)));
        V key=engine.eval(expression.args().get(3),job,h,depth+1,new HashSet<>(visiting));
        V result=null;
        for(int i=0;i<classes.size();i++){
            if(selected!=null&&selected!=i)continue;
            String type=classes.get(i).type();
            if(!idx.subtype(type,owner(expression.id())))continue;
            Method ctor=idx.resolve(desc(type)+"-><init>()V");
            if(ctor==null||!ctor.getDefiningClass().equals(desc(type))||(ctor.getAccessFlags()&1)==0)continue;
            Method concrete=engine.virtualTarget(type,provider);
            if(concrete==null)continue;
            Summary table=engine.flow.summary(concrete);
            if(table.truncated()||table.branched()||table.returns().size()!=1)continue;
            V fresh=table.returns().getFirst();
            if(!fresh.kind().equals("new")||!Set.of("java.util.HashMap","java.util.LinkedHashMap").contains(fresh.type()))continue;
            if(table.calls().stream().anyMatch(call->!StaticMapConstants.safeCall(call,fresh)))continue;
            Map<String,V> entries=new LinkedHashMap<>();
            for(Write w:table.writes()){
                if(!w.receiver().equals(fresh)||!w.field().equals("$map_entry")||w.value().args().size()!=2){entries.clear();break;}
                V k=w.value().args().getFirst(),v=w.value().args().get(1);
                if(!k.kind().equals("literal")||!"java.lang.String".equals(k.type())||!knownClass(v)){entries.clear();break;}
                if(entries.putIfAbsent(k.literal(),v)!=null){entries.clear();break;}
            }
            for(V k:alternatives(key)){
                if(k.kind().equals("literal")){
                    if("java.lang.String".equals(k.type()))result=union(result,entries.get(k.literal()));
                }else{
                    h.gaps.add("class_registry_dynamic_key:"+expression.id());
                    for(V v:entries.values())result=union(result,v);
                }
            }
        }
        return result==null?UNKNOWN:result;
    }
}
