package org.example;

import java.util.*;
import org.jf.dexlib2.iface.Method;
import static org.example.CapabilityEngine.*;
import static org.example.DexFlow.*;

/** Match client-local registrations to installations by exact allocation, in either order. */
final class ClientListeners {
    private record Binding(String api,String site,V delegate,String contract,Set<String> shapes,List<String> path){}
    private record Install(V view,String site,List<String> path){}
    private final Map<V,Set<Binding>> bindings=new HashMap<>();
    private final Map<V,Set<Install>> installs=new HashMap<>();
    private static final String WEAK="Ljava/lang/ref/WeakReference;";
    private static final Map<String,String> VIEW_EVENTS=Map.of(
        "Landroid/view/View;->setOnTouchListener(Landroid/view/View$OnTouchListener;)V","onTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z",
        "Landroid/view/View;->setOnLongClickListener(Landroid/view/View$OnLongClickListener;)V","onLongClick(Landroid/view/View;)Z",
        "Landroid/webkit/WebView;->evaluateJavascript(Ljava/lang/String;Landroid/webkit/ValueCallback;)V","onReceiveValue(Ljava/lang/Object;)V");

    void observe(CapabilityEngine engine,CapabilityEngine.Host h,Job job,Call call,Method declared){
        if(call.isStatic()||call.args().size()<2)return;
        String shape=VIEW_EVENTS.get(call.method());
        if(shape!=null){
            V views=engine.eval(call.args().getFirst(),job,h,0,new HashSet<>());
            for(V view:alternatives(views)){
                if(!Set.of("view","object").contains(view.kind())||!engine.idx.webview(view.type()))continue;
                V listeners=engine.eval(call.args().getLast(),job,h,0,new HashSet<>());
                String contract=CapabilityIndex.cls(parameters(call.method().substring(call.method().indexOf('(')+1,call.method().indexOf(')'))).getLast());
                for(V listener:alternatives(listeners)){
                    if(!concrete(listener)||!engine.idx.subtype(listener.type(),contract))continue;
                    var method=engine.idx.resolve(desc(listener.type())+"->"+shape);
                    if(method==null||method.getImplementation()==null||(method.getAccessFlags()&9)!=1)continue;
                    var members=List.of(Map.<String,Object>of("signature",engine.idx.methodId(method),
                        "name",method.getName(),"display",CapabilityIndex.display(method)));
                    String site=engine.idx.methodId(job.method())+"@"+call.offset();
                    emit(engine,h,new Install(view,site,job.path()),null,
                        new Binding(call.method(),site,listener,contract,Set.of(shape),job.path()),members);
                }
            }
            return;
        }
        if(declared==null||call.args().size()!=2||declared.getParameterTypes().size()!=1
            ||!declared.getReturnType().equals("V"))return;
        String formal=declared.getParameterTypes().getFirst().toString();
        boolean weak=formal.equals(WEAK);
        var contract=engine.idx.classes.get(CapabilityIndex.cls(formal));
        if(!weak&&(contract==null||(contract.getAccessFlags()&0x200)==0))return;
        if(!engine.idx.client(owner(call.method()))){
            if(declared.getImplementation()!=null||engine.idx.byShape.getOrDefault(CapabilityIndex.shape(declared),List.of()).stream()
                .noneMatch(m->engine.idx.client(CapabilityIndex.cls(m.getDefiningClass()))))return;
        }
        V raw=call.args().get(1);
        if(weak){
            if(!raw.kind().equals("new")||!"java.lang.ref.WeakReference".equals(raw.type()))return;
            var ctors=engine.flow.constructors(job.method(),raw);
            if(ctors.size()!=1||!ctors.getFirst().method().equals(WEAK+"-><init>(Ljava/lang/Object;)V"))return;
            raw=ctors.getFirst().args().get(1);
        }
        V receivers=engine.eval(call.args().getFirst(),job,h,0,new HashSet<>());
        // A cache miss may allocate one concrete client alongside a
        // deferred lookup. Never join two distinct concrete receivers.
        List<V> clients=alternatives(receivers).stream().filter(ClientListeners::concrete).toList();
        if(clients.size()!=1)return;
        V client=clients.getFirst();
        if(!client.kind().equals("object")||!engine.idx.client(client.type()))return;
        Method actual=call.isDirect()||call.isSuper()?declared:engine.virtualTarget(client.type(),declared);
        if(actual==null||actual.getImplementation()==null)return;
        Summary setter=engine.flow.summary(actual);
        if(setter.truncated())return;
        for(Write w:setter.writes()){
            if(!param(w.receiver(),"0")||!param(w.value(),"1")||w.field().startsWith("$"))continue;
            V delegate=engine.eval(raw,job,h,0,new HashSet<>());
            if(!concrete(delegate))continue;
            var dispatches=dispatches(engine,client.type(),w.field(),weak);
            for(var entry:dispatches.entrySet()){
                if(!engine.idx.subtype(delegate.type(),entry.getKey()))continue;
                var b=new Binding(engine.idx.methodId(actual),engine.idx.methodId(job.method())+"@"+call.offset(),
                    delegate,entry.getKey(),entry.getValue(),job.path());
                if(bindings.computeIfAbsent(client,k->new HashSet<>()).add(b))
                    for(Install install:installs.getOrDefault(client,Set.of()))join(engine,h,install,client,b);
            }
        }
    }
    private static boolean concrete(V v){return v.type()!=null&&Set.of("host","object","view").contains(v.kind());}
    private static boolean param(V v,String id){return v.kind().equals("param")&&v.id().equals(id);}

    private static Map<String,Set<String>> dispatches(CapabilityEngine engine,String type,String field,boolean weak){
        var result=new HashMap<String,Set<String>>();
        var todo=new ArrayDeque<Method>();
        for(Method m:engine.idx.hierarchyMethods(type))if(engine.idx.standardClientCallback(type,m))todo.add(m);
        Set<String> seen=new HashSet<>();
        while(!todo.isEmpty()&&seen.size()<64){
            Method m=todo.remove();
            if(!seen.add(engine.idx.methodId(m)))continue;
            var summary=engine.flow.summary(m);
            if(summary.truncated())continue;
            for(Call c:summary.calls()){
                if(c.isStatic()||c.args().isEmpty())continue;
                V receiver=c.args().getFirst();
                if(param(receiver,"0")&&engine.idx.subtype(type,owner(c.method()))){
                    Method child=engine.idx.resolve(c.method());
                    if(child!=null&&child.getImplementation()!=null&&engine.idx.client(owner(c.method()))
                        &&(c.isDirect()||c.isSuper()||child.equals(engine.virtualTarget(type,child))))todo.add(child);
                }
                if(weak){
                    if(!receiver.kind().equals("cast")||receiver.args().size()!=1)continue;
                    receiver=receiver.args().getFirst();
                    if(!receiver.kind().equals("return")||receiver.args().size()!=1||
                        !Set.of(WEAK+"->get()Ljava/lang/Object;","Ljava/lang/ref/Reference;->get()Ljava/lang/Object;").contains(receiver.id()))continue;
                    receiver=receiver.args().getFirst();
                }
                if(!receiver.kind().equals("field")||!field.equals(receiver.id())||
                    receiver.args().size()!=1||!param(receiver.args().getFirst(),"0"))continue;
                var declaration=engine.idx.classes.get(owner(c.method()));
                if(declaration!=null&&(declaration.getAccessFlags()&0x200)!=0)
                    result.computeIfAbsent(owner(c.method()),k->new HashSet<>()).add(c.method().substring(c.method().indexOf("->")+2));
            }
        }
        return result;
    }

    void install(CapabilityEngine engine,CapabilityEngine.Host h,V client,V view,String site,Job job){
        if(!client.kind().equals("object")||!engine.idx.client(client.type())||!concrete(view)||!engine.idx.webview(view.type()))return;
        Install install=new Install(view,site,job.path());
        if(installs.computeIfAbsent(client,k->new HashSet<>()).add(install))
            for(Binding binding:bindings.getOrDefault(client,Set.of()))join(engine,h,install,client,binding);
    }
    private void join(CapabilityEngine engine,CapabilityEngine.Host h,Install install,V client,Binding binding){
        var contract=new CapabilityIndex.CustomCallback("",binding.contract,binding.shapes);
        var members=engine.customCallbackMembers(binding.delegate.type(),contract).stream()
            .filter(m->Boolean.TRUE.equals(m.get("dispatch_observed"))).toList();
        if(!members.isEmpty())emit(engine,h,install,client,binding,members);
    }
    private static void emit(CapabilityEngine engine,CapabilityEngine.Host h,Install install,V client,Binding b,List<Map<String,Object>> members){
        Map<String,Object> fact=new LinkedHashMap<>();
        fact.put("activity",h.activity);fact.put("kind","callback");fact.put("name",name(b.api));
        fact.put("api",b.api);fact.put("site",b.site);fact.put("implementation",b.delegate.type());
        fact.put("members",members);fact.put("binding_status","candidate");fact.put("conditional",true);
        fact.put("webview",Map.of("id",install.view.id(),"type",install.view.type()));
        fact.put("delegate_object_id",b.delegate.id());fact.put("evidence",b.path);
        fact.put("callback_contract",b.contract);
        fact.put("resolution",client==null?"webview_listener":"installed_client_listener");
        if(client!=null){
            fact.put("installed_client_object_id",client.id());
            fact.put("installation_site",install.site);fact.put("installation_evidence",install.path);
        }
        engine.add(h,fact);
    }
}
