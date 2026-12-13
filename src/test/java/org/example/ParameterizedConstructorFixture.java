package org.example;
import java.nio.file.*;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.*;
import org.jf.dexlib2.immutable.instruction.*;
import org.jf.dexlib2.immutable.reference.*;
import static org.example.CapabilitySelfTest.*;
import static org.example.DexFlow.*;

final class ParameterizedConstructorFixture {
 static void run()throws Exception {
  String holder="Lparameterized/Holder;",field=holder+"->view:"+W;
  var ctor=method(holder,"<init>",List.of(W),1,2,List.of(new ImmutableInstruction22c(Opcode.IPUT_OBJECT,1,0,new ImmutableFieldReference(holder,"view",W)),end()),false);
  var caller=method(A,"create",List.of(),1,1,List.of(end()),false);
  Path file=Files.createTempFile("parameterized-constructor",".dex");
  try {
   DexFileFactory.writeDexFile(file.toString(),new ImmutableDexFile(Opcodes.getDefault(),List.of(clazz(holder,"Ljava/lang/Object;",ctor),clazz(A,"Landroid/app/Activity;",caller))));
   long deadline=System.nanoTime()+30_000_000_000L;
   var index=new CapabilityIndex();index.read(file,deadline);
   var engine=new CapabilityEngine(index,new ApkInventory(),deadline);
   for(String id:List.of("first","second")){
    var host=engine.new Host(id);
    var job=new CapabilityEngine.Job(caller,List.of(V.of("host","test.AppActivity",id)),List.of(id),false);
    var types=V.of("object","[Ljava/lang/Class;","types");
    host.arrayLengths.put(types.id(),1L);
    engine.applyWrite(host,"$element:0",types,V.of("class","android.webkit.WebView",W));
    V lookup=ReflectiveFactories.resolve(expr("return","java.lang.reflect.Constructor",ReflectiveFactories.PUBLIC_CONSTRUCTOR,List.of()),List.of(V.of("class","parameterized.Holder",holder),types),engine,job,host,0,new HashSet<>());
    check(lookup.kind().equals("reflect_constructor"),"Exact nonempty lookup missing");
    var array=V.of("object","[Ljava/lang/Object;","arguments");
    var view=V.of("view","android.webkit.WebView",id+"View");
    host.arrayLengths.put(array.id(),1L);engine.applyWrite(host,"$element:0",array,view);
    V created=ReflectiveFactories.resolve(expr("return_reflective_factory:10","java.lang.Object",ReflectiveFactories.CONSTRUCTOR_NEW,List.of()),List.of(lookup,array),engine,job,host,0,new HashSet<>());
    check(created.kind().equals("object"),"Constructor was not materialized");
    check(ConstructorCaptures.pureInitialization(ctor,engine,new HashSet<>(),0),"Pure field capture was not summarized");
    check(host.queue.isEmpty(),"Already materialized pure constructor was redundantly queued");
    V nullable=ReflectiveFactories.resolve(expr("return_reflective_factory:10","java.lang.Object",ReflectiveFactories.CONSTRUCTOR_NEW,List.of()),List.of(union(lookup,V.literal("number","0")),array),engine,job,host,0,new HashSet<>());
    check(created.equals(nullable),"Throwing null branch erased a normal constructor result");
    V unresolved=ReflectiveFactories.resolve(expr("return_reflective_factory:10","java.lang.Object",ReflectiveFactories.CONSTRUCTOR_NEW,List.of()),List.of(union(lookup,V.of("unknown","java.lang.reflect.Constructor","dynamic")),array),engine,job,host,0,new HashSet<>());
    check(alternatives(unresolved).contains(created)&&alternatives(unresolved).stream().anyMatch(v->v.kind().equals("unknown")),"Mixed constructor origins lost either actual allocation or unknown provenance");
    V onlyUnknown=ReflectiveFactories.resolve(expr("return_reflective_factory:10","java.lang.Object",ReflectiveFactories.CONSTRUCTOR_NEW,List.of()),List.of(V.of("unknown","java.lang.reflect.Constructor","dynamic"),array),engine,job,host,0,new HashSet<>());
    check(onlyUnknown.equals(UNKNOWN),"Unknown constructor invented a concrete allocation");
    V arrayUnion=union(array,V.of("unknown","[Ljava/lang/Object;","unknown_array"));
    V mixedElement=engine.arrayElement(host,arrayUnion,V.literal("number","0"),"java.lang.Object");
    check(alternatives(mixedElement).contains(view)&&alternatives(mixedElement).stream().anyMatch(v->v.kind().equals("unknown")),"Mixed array read lost known or unknown origin");
    check(view.equals(host.heap.get(CapabilityEngine.heapKey(field,created))),"Actual view lost or crossed hosts");
    V nullCast=engine.eval(expr("cast","java.lang.String","cast",List.of(V.literal("number","0"))),job,host,0,new HashSet<>());
    check(nullCast.equals(V.literal("number","0"))&&!nullCast.equals(V.literal("java.lang.String","0")),"Reference cast confused null with the string zero");
    V fieldRead=expr("field","android.webkit.WebView",field,List.of(union(created,V.literal("number","0"))));
    check(engine.eval(fieldRead,job,host,0,new HashSet<>()).equals(view),"Null instance field branch invented an unresolved receiver");
    V unknownRead=expr("field","android.webkit.WebView",field,List.of(union(created,V.of("unknown","parameterized.Holder","unknown_holder"))));
    check(!engine.eval(unknownRead,job,host,0,new HashSet<>()).equals(view),"Unknown instance field branch was dropped");
    check(engine.eval(expr("field","android.webkit.WebView",field,List.of(V.literal("number","0"))),job,host,0,new HashSet<>()).equals(UNKNOWN),"Null-only field read produced a receiver");
    var secondArray=V.of("object","[Ljava/lang/Object;","secondArguments");
    var secondView=V.of("view","android.webkit.WebView",id+"OtherView");
    host.arrayLengths.put(secondArray.id(),1L);engine.applyWrite(host,"$element:0",secondArray,secondView);
    V another=ReflectiveFactories.resolve(expr("return_reflective_factory:20","java.lang.Object",ReflectiveFactories.CONSTRUCTOR_NEW,List.of()),List.of(lookup,secondArray),engine,job,host,0,new HashSet<>());
    check(!created.id().equals(another.id()),"Distinct reflection sites collapsed");
    check(view.equals(host.heap.get(CapabilityEngine.heapKey(field,created)))&&secondView.equals(host.heap.get(CapabilityEngine.heapKey(field,another))),"Two views mixed in same host");
    check(ReflectiveFactories.compatible(V.of("object","unrelated.Type","other"),W,index)==null,"Wrong reference type accepted");
    check(ReflectiveFactories.compatible(V.literal("number","1"),"Z",index)==null,"Unboxed primitive accepted as reflection object");
    check(ReflectiveFactories.compatible(expr("boxed_boolean","java.lang.Boolean","boolean",List.of(V.literal("number","1"))),"Z",index).equals(V.literal("number","1")),"Boolean boxing lost");
    host.arrays.get(types.id()).put("*",UNKNOWN);
    check(ReflectiveFactories.elements(types,host)==null,"Unknown array write accepted");
   }
  } finally {Files.deleteIfExists(file);}
  System.out.println("ParameterizedConstructorFixture PASS");
 }
}
