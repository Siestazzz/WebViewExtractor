package org.example;

import java.util.*;
import org.jf.dexlib2.iface.Method;
import static org.example.CapabilityEngine.*;
import static org.example.DexFlow.*;

/** Follow startup-only edges. Never use manifest-independent class names as roots. */
final class StartupRegistry {
    private static final String ATTACH="attachBaseContext(Landroid/content/Context;)V";
    private static final String DECLARED="Ljava/lang/Class;->getDeclaredMethod(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;";
    private static boolean p(V v,int slot){return v.kind().equals("param")&&v.id().equals(Integer.toString(slot));}
    static void observe(CapabilityEngine e,CapabilityEngine.Host h,Job job,Call call,Method target){
        if(target.getImplementation()==null)return;
        if(!call.isStatic()&&call.args().size()==2&&CapabilityIndex.shape(job.method()).equals(ATTACH)
            &&p(call.args().getFirst(),0)&&p(call.args().get(1),1)){
            var actual=call.isSuper()||call.isDirect()?target:e.virtualTarget(job.args().getFirst().type(),target);
            if(actual!=null&&e.idx.calls.getOrDefault(e.idx.methodId(actual),Set.of()).contains(ReflectiveFactories.CLASS_NEW))
                e.enqueue(h,actual,job.args(),job.path(),true);
        }
        if(call.args().size()==5&&!call.isStatic()&&"attach".equals(call.args().get(2).literal())
            &&call.method().endsWith("(Ljava/lang/Object;Ljava/lang/String;[Ljava/lang/Class;[Ljava/lang/Object;)V")){
            V types=call.args().get(3),values=call.args().get(4);
            if(!types.kind().equals("array")||!values.kind().equals("array")||types.args().size()!=1||values.args().size()!=1
                ||!knownClass(types.args().getFirst())||!"android.content.Context".equals(types.args().getFirst().type()))return;
            for(Call invoke:e.flow.summary(target).calls()){
                if(!StaticReflection.INVOKE.equals(invoke.method())||invoke.args().size()!=3||
                    !p(invoke.args().get(1),1)||!p(invoke.args().get(2),4))continue;
                V lookup=invoke.args().getFirst();
                if(!lookup.kind().equals("return")||lookup.args().size()!=3||!p(lookup.args().get(0),1)
                    ||!p(lookup.args().get(1),2)||!p(lookup.args().get(2),3)
                    ||!e.idx.calls.getOrDefault(lookup.id(),Set.of()).contains(DECLARED))continue;
                V app=e.eval(call.args().get(1),job,h,0,new HashSet<>());
                V context=e.eval(values.args().getFirst(),job,h,0,new HashSet<>());
                if(!app.kind().equals("object")||!e.idx.subtype(app.type(),"android.app.Application")
                    ||!context.kind().equals("object")||!e.idx.subtype(context.type(),"android.app.Application"))continue;
                Method attach=e.idx.resolve(desc(app.type())+"->"+ATTACH);
                if(attach!=null&&attach.getImplementation()!=null)
                    e.enqueue(h,attach,List.of(app,context),e.extend(job.path(),"application_attach:"+app.type()),true);
            }
        }
        if(call.isStatic()&&call.args().size()==3&&knownClass(call.args().get(0))
            &&"java.lang.String".equals(call.args().get(1).type())&&call.args().get(1).kind().equals("literal")
            &&call.args().get(2).kind().equals("new"))register(e,h,job,call,target);
        // Generated startup tables frequently split one static entry into
        // groups of no-arg initializers. Only follow bounded, static edges.
        if(call.isStatic()&&call.method().endsWith("()V")&&job.path().stream().anyMatch(x->x.startsWith("static_reflection_invoke:"))
            &&job.path().size()<20)
            e.enqueue(h,target,List.of(),job.path(),true);
    }
    private record Table(V field,String bucketType){}
    private static final String CLASS_NAME="Ljava/lang/Class;->getName()Ljava/lang/String;";
    private static final String PUT="->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    // Match registration by data flow. The static wrapper passes the same
    // three arguments to a writer. That writer stores a bucket indexed by
    // Class.getName(), with a second literal key inside that very bucket.
    private static Table table(CapabilityEngine e,Method wrapper){
        Summary entry=e.flow.summary(wrapper);
        if(entry.truncated())return null;
        for(Call call:entry.calls()){
            if(call.isStatic()||call.args().size()<4||!p(call.args().get(1),0)
                ||!p(call.args().get(2),1)||!p(call.args().get(3),2))continue;
            Method writer=e.idx.resolve(call.method());
            if(writer==null)continue;
            Summary body=e.flow.summary(writer);
            if(body.truncated())continue;
            for(Call store:body.calls()){
                if(!store.method().endsWith(PUT)||store.args().size()!=3||!e.idx.map(owner(store.method())))continue;
                V field=store.args().get(0),outer=store.args().get(1),bucket=store.args().get(2);
                if(!field.kind().equals("field")||!field.args().getFirst().kind().equals("static")
                    ||!e.idx.finalFields.contains(field.id())||!CLASS_NAME.equals(outer.id())
                    ||outer.args().size()!=1||!p(outer.args().getFirst(),1))continue;
                String type=null;
                boolean valid=true;
                for(V choice:alternatives(bucket)){
                    if(choice.kind().equals("new")){type=choice.type();continue;}
                    V source=choice.kind().equals("cast")?choice.args().getFirst():choice;
                    if(!source.kind().equals("return")||!source.id().endsWith("->get(Ljava/lang/Object;)Ljava/lang/Object;")
                        ||!source.args().equals(List.of(field,outer)))valid=false;
                }
                if(!valid||type==null||!e.idx.subtype(type,"java.util.concurrent.ConcurrentHashMap")&&!e.idx.map(type))continue;
                for(Call put:body.calls()){
                    if(put.isStatic()||put.args().size()<3||!bucket.equals(put.args().getFirst())
                        ||!p(put.args().get(1),2)||!p(put.args().get(2),3))continue;
                    if(put.method().endsWith(PUT))return new Table(field,type);
                    Method custom=e.idx.resolve(put.method());
                    if(custom==null||!custom.getDefiningClass().equals(desc(type)))continue;
                    Summary operation=e.flow.summary(custom);
                    if(!operation.truncated()&&operation.calls().stream().anyMatch(c->c.method().endsWith(PUT)
                        &&c.args().size()==3&&p(c.args().get(0),0)&&p(c.args().get(1),1)&&p(c.args().get(2),2)))
                        return new Table(field,type);
                }
            }
        }
        return null;
    }
    private static void register(CapabilityEngine e,CapabilityEngine.Host h,Job job,Call call,Method target){
        V api=call.args().get(0),alias=call.args().get(1),record=call.args().get(2);
        var constructors=e.flow.constructors(job.method(),record);
        if(constructors.size()!=1)return;
        Call create=constructors.getFirst();
        if(create.args().size()<3||!api.equals(create.args().get(1))||!knownClass(create.args().get(2))
            ||!e.idx.subtype(create.args().get(2).type(),api.type()))return;
        Table table=table(e,target);
        if(table==null)return;
        V map=e.eval(table.field,job,h,0,new HashSet<>());
        if(!map.kind().equals("object"))return;
        e.applyWrite(h,table.field.id(),table.field.args().getFirst(),map);
        String name=mapKey(V.literal("java.lang.String",api.type()));
        V bucket=h.maps.computeIfAbsent(map.id(),k->new HashMap<>()).computeIfAbsent(name,
            key->V.of("object",table.bucketType,"bucket:"+map.id()+"|"+key));
        if(!bucket.kind().equals("object")||!table.bucketType.equals(bucket.type()))return;
        V actual=e.eval(record,job,h,0,new HashSet<>());
        if(!actual.kind().equals("object"))return;
        Map<String,V> entries=h.maps.computeIfAbsent(bucket.id(),k->new HashMap<>());
        V old=entries.putIfAbsent(mapKey(alias),actual);
        if(old!=null&&!old.equals(actual)){
            entries.put(mapKey(alias),UNKNOWN);
            h.gaps.add("startup_registry_duplicate:"+table.field.id());
        }
    }
}
