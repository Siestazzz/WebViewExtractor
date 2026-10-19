package org.example;
import java.nio.file.*;import java.util.*;import org.jf.dexlib2.DexFileFactory;import static org.example.DexFlow.*;import static org.example.ServiceConstructorArrayProbe.*;
/** Only existing valid, reachable startup certificates survive an independent Host install. */
final class BootstrapMapCertificateFixture {
 static void run()throws Exception{
  Path dex=Files.createTempFile("bootstrap-map-certificate-",".dex");try{
   DexFileFactory.writeDexFile(dex.toString(),IntegerSwitchFactoryFixture.build(200,false,false));long deadline=System.nanoTime()+30_000_000_000L;var idx=new CapabilityIndex();idx.read(dex,deadline);var engine=new CapabilityEngine(idx,new ApkInventory(),deadline);
   var method=idx.resolve(IntegerSwitchFactoryFixture.ROUTER+"->select(Ljava/lang/String;)"+PRODUCT);var job=new CapabilityEngine.Job(method,List.of(V.literal("java.lang.String","switchfactory.Slot130")),List.of("startup-actual-read"),false);
   var startup=engine.new Host("application:certificate.App");expect(engine,job,startup,true);
   V map=startup.heap.get(CapabilityEngine.heapKey(IntegerSwitchFactoryFixture.ROUTER+"->ids:"+MAP,V.of("static","switchfactory.Router",IntegerSwitchFactoryFixture.ROUTER)));
   startup.maps.put("unreachable",new HashMap<>(Map.of("x",V.literal("number","7"))));startup.constantMapSnapshots.add("unreachable");
   var state=ApplicationBootstrap.snapshot(startup,"certificate.App",System.nanoTime(),deadline);
   for(String mutation:List.of("put","clear","remove","putAll","alias","escape")){
    var first=engine.new Host("first:"+mutation);var second=engine.new Host("second:"+mutation);state.install(first);state.install(second);
    if(!first.constantMapSnapshots.equals(Set.of(map.id()))||!second.constantMapSnapshots.equals(Set.of(map.id())))throw new AssertionError("Reachable certificate lost or unrelated certificate copied: "+first.constantMapSnapshots);
    expect(engine,job,first,true);expect(engine,job,second,true);
    if(mutation.equals("alias"))engine.applyWrite(first,"Lalias/Holder;->value:"+MAP,V.of("object","alias.Holder","holder"),map);
    else if(mutation.equals("escape"))engine.invalidateConstantMapEscape(first,job,new Call("Lunknown/Helper;->consume("+MAP+")V",0,List.of(map),true,false,false));
    else if(mutation.equals("put"))engine.applyWrite(first,"$map_entry",map,expr("map_entry",null,"entry",List.of(V.literal("java.lang.String","switchfactory.Slot130"),IntegerConstants.resolve(IntegerConstants.BOX,List.of(V.literal("number","0"))))));
    else engine.applyWrite(first,"$map_mutation:"+MAP+"->"+mutation+"()V",map,UNKNOWN);
    expect(engine,job,first,false);expect(engine,job,second,true);
   }
   startup.constantMapSnapshots.clear();var uncertified=ApplicationBootstrap.snapshot(startup,"certificate.App",System.nanoTime(),deadline);var target=engine.new Host("uncertified");uncertified.install(target);expect(engine,job,target,false);
   if(!target.constantMapSnapshots.isEmpty())throw new AssertionError("Existing Map recertified without initializer evidence");
   System.out.println("BootstrapMapCertificateFixture PASS: actual initializer, reachable certificate transfer, six local invalidations, independent hosts and no invented certificate.");
  }finally{Files.deleteIfExists(dex);}
 }
 static void expect(CapabilityEngine e,CapabilityEngine.Job j,CapabilityEngine.Host h,boolean known){V v=IntegerSwitchFactoryFixture.select(e,j,h,130);if(known?!v.kind().equals("object")||!Objects.equals(v.type(),"switchfactory.Slot130"):!v.kind().equals("unknown"))throw new AssertionError("Startup certificate selection "+known+": "+v);}
 public static void main(String[]args)throws Exception{run();}
}
