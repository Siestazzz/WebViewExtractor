package org.example;

import java.util.*;
import org.jf.dexlib2.iface.Method;
import static org.example.DexFlow.*;

/** Registration-side certificates only; these do not install a JS transport. */
final class EnumeratedMethodRegistrations {
 static final String METHODS="Ljava/lang/Class;->getMethods()[Ljava/lang/reflect/Method;";
 static final String GET_CLASS="Ljava/lang/Object;->getClass()Ljava/lang/Class;";
 record Registration(int offset,V map,V key,V target,V gate){}
 record Bound(V target,String annotation,String registrationMethod,int offset){}
 static final class Expired extends RuntimeException { Expired(){super(null,null,false,false);} }
 static void capture(CapabilityEngine engine,CapabilityEngine.Host host,CapabilityEngine.Job job,Summary summary){
  String id=CapabilityIndex.key(job.method());
  if(!engine.idx.calls.getOrDefault(id,Set.of()).contains(METHODS)||summary.truncated())return;
  List<Registration> plans;
  try{plans=engine.enumeratedRegistrationPlans.computeIfAbsent(id,key->discover(job.method(),engine.flow.summary(job.method()),engine.idx,()->{
   if(System.nanoTime()>=engine.deadline)throw new Expired();
  }));}catch(Expired expired){host.gaps.add("enumeration_registration_deadline");return;}
  for(Registration plan:plans){
   V gate=engine.eval(plan.gate(),job,host,0,new HashSet<>());
   if(!knownClass(gate))continue;
   V map=engine.eval(plan.map(),job,host,0,new HashSet<>()),target=engine.eval(plan.target(),job,host,0,new HashSet<>());
   for(V actualMap:alternatives(map)){
    if(!actualMap.kind().equals("object")||!engine.idx.map(actualMap.type()))continue;
    for(V actualTarget:alternatives(target)){
     if(!Set.of("object","view","host").contains(actualTarget.kind())||actualTarget.type()==null)continue;
     host.enumeratedMethodMaps.computeIfAbsent(actualMap.id(),key->new LinkedHashSet<>()).add(new Bound(actualTarget,gate.type(),id,plan.offset()));
    }
   }
  }
 }
 // Associate a prompt namespace only with the map enumerated by the
 // same script producer, reached on this exact receiver.
 private static final java.util.regex.Pattern NAMESPACE=java.util.regex.Pattern.compile(
     "\\bvar\\s+([A-Za-z_$][A-Za-z0-9_$]*)\\s*=\\s*window\\.\\1\\s*=\\s*\\{");
 static void script(CapabilityEngine e,CapabilityEngine.Host h,CapabilityEngine.Job job,Call builder,Method method){
  if(method==null||builder.isStatic()||builder.args().size()!=1||!method.getReturnType().equals("Ljava/lang/String;")
      ||!e.idx.calls.getOrDefault(e.idx.methodId(method),Set.of()).contains("Ljava/util/Map;->entrySet()Ljava/util/Set;"))return;
  V self=e.eval(builder.args().getFirst(),job,h,0,new HashSet<>());
  if(!self.kind().equals("object"))return;
  Method actual=builder.isDirect()||builder.isSuper()?method:e.virtualTarget(self.type(),method);
  if(actual==null)return;
  var body=e.flow.summary(actual);
  if(body.truncated())return;
  V field=null,buffer=null;
  String name=null;
  boolean prompt=false;
  for(Call c:body.calls()){
   if(c.method().equals("Ljava/util/Map;->entrySet()Ljava/util/Set;")&&c.args().size()==1){
    if(field!=null)return;
    field=c.args().getFirst();
   }
   if(!c.method().equals("Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;")
       ||c.args().size()!=2||c.args().get(1).literal()==null)continue;
   String literal=c.args().get(1).literal();
   var match=NAMESPACE.matcher(literal);
   if(match.find()){
    if(name!=null)return;
    name=match.group(1);buffer=c.args().getFirst();
   }
   if(buffer!=null&&buffer.equals(c.args().getFirst())&&literal.contains("prompt("))prompt=true;
  }
  if(!prompt||field==null||!field.kind().equals("field")||field.args().size()!=1||
      !field.args().getFirst().kind().equals("param")||!field.args().getFirst().id().equals("0"))return;
  V map=h.heap.get(CapabilityEngine.heapKey(field.id(),self));
  if(map!=null&&map.kind().equals("object"))h.promptNamespaces.merge(map.id(),name,(a,b)->a.equals(b)?a:"");
 }
 static boolean forwardsInvoke(CapabilityEngine e,Method method){
  if(method==null||!e.idx.calls.getOrDefault(e.idx.methodId(method),Set.of()).contains(ReflectionProtocols.INVOKE))return false;
  Summary body=e.flow.summary(method);
  if(body.truncated())return false;
  for(Call c:body.calls())if(c.method().equals(ReflectionProtocols.INVOKE)&&c.args().size()==3){
   boolean same=true;
   for(int i=0;i<3;i++){
    int slot=i;
    same&=alternatives(c.args().get(i)).stream().anyMatch(v->v.kind().equals("param")&&v.id().equals(Integer.toString(slot)));
   }
   if(same)return true;
  }
  return false;
 }
 static void emit(CapabilityEngine engine,CapabilityEngine.Host host,CapabilityEngine.Job job,Call invoke){
  if(host.activeClientContext==null||invoke.args().size()!=3)return;
  V installed=host.activeClientContext;
  if(installed.args().size()!=2)return;
  V receiver=engine.eval(invoke.args().get(1),job,host,0,new HashSet<>());
  for(V mapExpression:lookupMaps(invoke.args().get(0),engine.idx)){
   V maps=engine.eval(mapExpression,job,host,0,new HashSet<>());
   for(V map:alternatives(maps))for(Bound registration:host.enumeratedMethodMaps.getOrDefault(map.id(),Set.of())){
    for(V actual:alternatives(receiver)){
     if(!Set.of("object","view","host").contains(actual.kind())||!actual.id().equals(registration.target().id())||!Objects.equals(actual.type(),registration.target().type()))continue;
     List<Map<String,Object>> members=new ArrayList<>();
     for(Method member:engine.idx.hierarchyMethods(actual.type())){
      if((member.getAccessFlags()&1)==0||member.getName().startsWith("<"))continue;
      if(member.getAnnotations().stream().noneMatch(annotation->annotation.getVisibility()==org.jf.dexlib2.AnnotationVisibility.RUNTIME&&annotation.getType().equals(CapabilityEngine.desc(registration.annotation()))))continue;
      members.add(Map.of("signature",CapabilityIndex.key(member),"display",CapabilityIndex.display(member),"name",member.getName()));
     }
     if(members.isEmpty())continue;
     for(V view:alternatives(installed.args().get(0))){
      if(view.type()==null||!engine.idx.webview(view.type()))continue;
      Map<String,Object> fact=new LinkedHashMap<>();
      fact.put("activity",host.activity);fact.put("kind","message_bridge");fact.put("name","enumerated_method_registry");
      fact.put("site",CapabilityIndex.key(job.method())+"@"+invoke.offset()+":"+registration.annotation());fact.put("api",invoke.method());
      fact.put("webview",Map.of("id",view.id(),"type",view.type()));fact.put("binding_status","candidate");fact.put("conditional",true);
      fact.put("implementation",actual.type());fact.put("members",members);fact.put("registry_object_id",map.id());fact.put("reflective_target_object_id",actual.id());
      fact.put("annotation_gate",registration.annotation());fact.put("registration_method",registration.registrationMethod());fact.put("registration_offset",registration.offset());
      String namespace=host.promptNamespaces.get(map.id());
      if(namespace!=null&&!namespace.isEmpty()&&job.path().stream().anyMatch(step->step.contains("->onJsPrompt("))){
       fact.put("registration_name",namespace);
       fact.put("registration_kind","script_namespace");
      }
      fact.put("resolution","installed_transport_same_map_enumerated_registration");fact.put("endpoint_status","registered_candidate");
      fact.put("argument_compatibility","not_proven");fact.put("registration_key_collisions","not_proven_absent");
      fact.put("evidence",CapabilityEngine.extend(job.path(),"enumerated_registration:"+registration.registrationMethod()+"@"+registration.offset()));
      engine.add(host,fact);
     }
    }
   }
  }
 }
 static Set<V> lookupMaps(V methodValue,CapabilityIndex index){
  methodValue=TransportProtocols.unwrap(methodValue);
  Set<V> result=new LinkedHashSet<>();
  if(methodValue.kind().equals("union")){
   for(V branch:methodValue.args())result.addAll(lookupMaps(branch,index));
  }else if(methodValue.kind().startsWith("return")&&methodValue.id().endsWith("->get(Ljava/lang/Object;)Ljava/lang/Object;")&&methodValue.args().size()==2&&index.map(CapabilityEngine.owner(methodValue.id())))result.add(methodValue.args().get(0));
  return result;
 }
 static boolean dispatch(Method method,Summary summary,CapabilityIndex index){
  // A traversal hint only; a partial summary cannot certify endpoint emission.
  return summary.calls().stream().anyMatch(call->call.method().equals(ReflectionProtocols.INVOKE)&&call.args().size()==3&&!lookupMaps(call.args().get(0),index).isEmpty());
 }
 static List<Registration> discover(Method method,Summary summary,CapabilityIndex index,Runnable check){
  if(summary.truncated())return List.of();
  var graph=new ReflectionProtocols.Graph(method,check);List<Registration> result=new ArrayList<>();
  for(Call put:summary.calls()){
   check.run();
   if(!put.method().endsWith("->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")||put.args().size()!=3||!index.map(CapabilityEngine.owner(put.method())))continue;
   V target=enumerationTarget(put.args().get(2));if(target==null)continue;
   for(Call annotation:summary.calls()){
    check.run();
    if(!ReflectionProtocols.ANNOTATIONS.contains(annotation.method())||annotation.args().size()!=2)continue;
    V annotated=enumerationTarget(annotation.args().get(0));
    if(!target.equals(annotated)||!TransportProtocols.unwrap(put.args().get(2)).equals(TransportProtocols.unwrap(annotation.args().get(0)))||!Set.of("class","param").contains(annotation.args().get(1).kind()))continue;
    // A loop may revisit the annotation in another iteration. Block the current
    // gate when checking its negative branch, rather than excluding every loop.
    if(!graph.gatesWithinIteration(annotation.offset(),put.offset()))continue;
    result.add(new Registration(put.offset(),put.args().get(0),put.args().get(1),target,annotation.args().get(1)));
   }
  }
  return List.copyOf(result);
 }
 static V enumerationTarget(V value){
  if(value.kind().equals("cast")&&value.args().size()==1)return enumerationTarget(value.args().get(0));
  if(value.kind().equals("union")){
   V result=null;
   for(V branch:value.args()){V target=enumerationTarget(branch);if(target==null||result!=null&&!result.equals(target))return null;result=target;}
   return result;
  }
  if(!value.kind().equals("array_element")||value.args().isEmpty())return null;
  V array=value.args().get(0);
  if(!array.kind().startsWith("return")||!array.id().equals(METHODS)||array.args().size()!=1)return null;
  V type=array.args().get(0);
  if(!type.kind().startsWith("return")||!type.id().equals(GET_CLASS)||type.args().size()!=1)return null;
  return type.args().get(0);
 }
}
