package org.example;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.DexFileFactory;
final class FieldWriterPriorityFixture {
 static void run()throws Exception{
  Path apk=Files.createTempFile("field-priority-", ".dex");
  try{
   DexFileFactory.writeDexFile(apk.toString(),InheritedWebViewWrapperProbe.build("holder"));
   long deadline=System.nanoTime()+30_000_000_000L;
   var index=new CapabilityIndex();index.read(apk,deadline);
   var engine=new CapabilityEngine(index,new ApkInventory(),deadline);
   var host=engine.new Host("holder.Host");
   var writer=index.resolve("Lholder/Holder;->ensure()V");
   var actual=DexFlow.V.of("object","holder.Holder","one");
   var known=new CapabilityEngine.Job(writer,List.of(actual),List.of(),true);
   var unknown=new CapabilityEngine.Job(writer,List.of(DexFlow.UNKNOWN),List.of(),true);
   if(!engine.concreteCapabilitySeed(host,known)||engine.concreteCapabilitySeed(host,unknown))throw new AssertionError("Field writer priority requires a concrete receiver");
   var viewMethod=CapabilitySelfTest.method("Landroid/webkit/WebView;","delegate",List.of(),1,1,List.of(CapabilitySelfTest.end()),false);
   String methodId=CapabilityIndex.key(viewMethod);index.relevant.add(methodId);
   var viewJob=new CapabilityEngine.Job(viewMethod,List.of(DexFlow.V.of("view","android.webkit.WebView","actual-view")),List.of(),true);
   if(!engine.concreteCapabilitySeed(host,viewJob))throw new AssertionError("Concrete WebView delegation lost priority");
   var missingView=new CapabilityEngine.Job(viewMethod,List.of(DexFlow.V.of("field_object","android.webkit.WebView","unresolved-view")),List.of(),true);
   if(engine.concreteCapabilitySeed(host,missingView))throw new AssertionError("Unresolved WebView gained concrete priority");
   index.relevant.remove(methodId);
   if(engine.concreteCapabilitySeed(host,viewJob))throw new AssertionError("Unrelated method gained priority");
   if(!host.heap.isEmpty()||!host.facts.isEmpty()||!host.queue.isEmpty())throw new AssertionError("Priority must not evaluate effects");
   System.out.println("FieldWriterPriorityFixture PASS: concrete receiver required; no heap, fact, or queue effects.");
  }finally{Files.deleteIfExists(apk);}
 }
}
