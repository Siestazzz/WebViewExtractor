package org.example;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import static org.example.CapabilitySelfTest.*;
import static org.example.DexFlow.*;
final class CollectionCopyFixture {
 static void run()throws Exception {
  String owner="Lcopy/Factory;",list="Ljava/util/ArrayList;";
  var copy=method(owner,"copy",List.of("Ljava/util/Collection;"),9,2,List.of(make(0,list),invoke(Opcode.INVOKE_DIRECT,list,"<init>",List.of("Ljava/util/Collection;"),"V",0,1),new ImmutableInstruction11x(Opcode.RETURN_OBJECT,0)),false);
  Path file=Files.createTempFile("collection-copy",".dex");
  try{
   DexFileFactory.writeDexFile(file.toString(),new ImmutableDexFile(Opcodes.getDefault(),List.of(clazz(owner,"Ljava/lang/Object;",copy))));
   long deadline=System.nanoTime()+30_000_000_000L;
   var index=new CapabilityIndex();index.read(file,deadline);
   var engine=new CapabilityEngine(index,new ApkInventory(),deadline);
   var host=engine.new Host("copy.Host");
   var actual=index.resolve(CapabilityIndex.key(copy));var summary=engine.flow.summary(actual);
   check(summary.writes().stream().anyMatch(w->w.field().equals("$contentsAll")),"Copy effect missing");
   V allocation=summary.returns().get(0);
   var expected=summary.calls().stream().filter(c->c.method().contains("-><init>(")&&!c.args().isEmpty()&&c.args().get(0).equals(allocation)).toList();
   check(engine.flow.constructors(actual,allocation).equals(expected),"Allocation constructor template differs from full scan");
   check(engine.flow.constructors(actual,V.of("new","java.util.ArrayList","different_site")).isEmpty(),"Constructor template crossed allocation sites");
   List<V> results=new ArrayList<>();
   for(String id:List.of("a","b")){
    var source=V.of("object","java.util.ArrayList",id);
    var view=V.of("view","android.webkit.WebView",id+"View");
    engine.applyWrite(host,"$contents",source,view);
    var job=new CapabilityEngine.Job(actual,List.of(source),List.of("copy.Host"),true);
    var result=engine.eval(summary.returns().get(0),job,host,0,new HashSet<>());
    check(engine.elements(host,result,"android.webkit.WebView").equals(view),"Copy lost or mixed elements");
    check(!result.id().equals(source.id()),"Copy aliased original collection");
    results.add(result);
   }
   check(!results.get(0).id().equals(results.get(1).id()),"Different input contexts collapsed");
   check(!DexFlow.collectionCopy("Lapp/ArrayList;-><init>(Ljava/util/Collection;)V"),"Custom constructor inferred");
   check(!DexFlow.collectionCopy("Ljava/util/ArrayList;-><init>(I)V"),"Capacity constructor copied elements");
  }finally{Files.deleteIfExists(file);}
  System.out.println("CollectionCopyFixture PASS");
 }
}
