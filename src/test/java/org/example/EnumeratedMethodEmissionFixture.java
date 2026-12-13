package org.example;
import java.util.*;
import static org.example.ServiceConstructorArrayProbe.*;
import static org.example.DexFlow.*;
final class EnumeratedMethodEmissionFixture {
 static void run(){
  String api="Lemit/Api;",annotation="android.webkit.JavascriptInterface";
  var publicMethod=method(api,"exported",List.of(),"V",1,1,List.of(end()),true);
  var hidden=method(api,"hidden",List.of(),"V",2,1,List.of(end()),true);
  var unrelated=method(api,"unrelated",List.of(),"V",1,1,List.of(end()),false);
  var index=new CapabilityIndex();index.byClass.put("emit.Api",List.of(publicMethod,hidden,unrelated));
  var engine=new CapabilityEngine(index,new ApkInventory(),System.nanoTime()+30_000_000_000L);
  var host=engine.new Host("emit.Host");V target=V.of("object","emit.Api","api-one"),map=V.of("object","java.util.HashMap","map-one"),view=V.of("object","android.webkit.WebView","view-one");
  var registration=new EnumeratedMethodRegistrations.Bound(target,annotation,"Lemit/Router;->register()V",10);
  host.enumeratedMethodMaps.put(map.id(),Set.of(registration));
  V selected=expr("return","java.lang.Object","Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;",List.of(map,UNKNOWN));
  var invoke=new Call(ReflectionProtocols.INVOKE,1,List.of(selected,target,UNKNOWN),false,false,false);
  var job=new CapabilityEngine.Job(publicMethod,List.of(target),List.of("emit.Host"),true);
  EnumeratedMethodRegistrations.emit(engine,host,job,invoke);
  if(!host.facts.isEmpty())throw new AssertionError("Uninstalled transport emitted");
  host.activeClientContext=expr("installed_client_context","setter","site",List.of(view,V.of("object","emit.Router","router-one")));
  var wrong=new Call(invoke.method(),1,List.of(selected,V.of("object","emit.Api","api-two"),UNKNOWN),false,false,false);
  EnumeratedMethodRegistrations.emit(engine,host,job,wrong);
  if(!host.facts.isEmpty())throw new AssertionError("Different target object emitted");
  host.enumeratedMethodMaps.clear();EnumeratedMethodRegistrations.emit(engine,host,job,invoke);
  if(!host.facts.isEmpty())throw new AssertionError("Unregistered map emitted");
  host.enumeratedMethodMaps.put(map.id(),Set.of(registration));EnumeratedMethodRegistrations.emit(engine,host,job,invoke);
  if(host.facts.size()!=1)throw new AssertionError("Expected one candidate");
  var fact=host.facts.values().iterator().next();
  if(((List<?>)fact.get("members")).size()!=1||!fact.get("members").toString().contains("exported")||!"not_proven".equals(fact.get("argument_compatibility")))throw new AssertionError("Annotation/access/candidate boundaries lost");
  System.out.println("EnumeratedMethodEmissionFixture PASS: installation, same map/target, public annotation and candidate uncertainty.");
 }
}
