package org.example;
import java.util.*;
import org.jf.dexlib2.*;
import org.jf.dexlib2.immutable.instruction.*;
import static org.example.ServiceConstructorArrayProbe.*;
import static org.example.DexFlow.*;
final class EnumeratedMethodRegistrationFixture {
 static void run(){
  String owner="Lenumtest/Registry;",reflect="Ljava/lang/reflect/Method;",map="Ljava/util/HashMap;";
  var method=method(owner,"register",List.of(),"V",9,4,List.of(call(Opcode.INVOKE_VIRTUAL,reflect,"getAnnotation",List.of("Ljava/lang/Class;"),"Ljava/lang/annotation/Annotation;",0,1),result(3),new ImmutableInstruction21t(Opcode.IF_EQZ,3,5),call(Opcode.INVOKE_VIRTUAL,map,"put",List.of(OBJ,OBJ),OBJ,2,1,0),end()),false);
  V target=V.of("param","enumtest.Api","0"),array=expr("return","java.lang.reflect.Method",EnumeratedMethodRegistrations.METHODS,List.of(expr("return","java.lang.Class",EnumeratedMethodRegistrations.GET_CLASS,List.of(target))));
  V selected=expr("array_element",null,"array_element",List.of(array,V.literal("number","0"))),other=expr("array_element",null,"array_element",List.of(array,V.literal("number","1")));
  var annotation=new Call("Ljava/lang/reflect/Method;->getAnnotation(Ljava/lang/Class;)Ljava/lang/annotation/Annotation;",0,List.of(selected,V.of("class","enumtest.Export","Lenumtest/Export;")),false,false,false);
  var index=new CapabilityIndex();
  for(boolean same:List.of(true,false)){
   var put=new Call("Ljava/util/HashMap;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",6,List.of(V.of("param","java.util.HashMap","1"),V.literal("java.lang.String","key"),same?selected:other),false,false,false);
   var summary=new Summary(List.of(annotation,put),List.of(),List.of(),true,false);
   int found=EnumeratedMethodRegistrations.discover(method,summary,index,()->{}).size();
   if(found!=(same?1:0))throw new AssertionError("Annotation must gate the exact stored Method: "+found);
   if(!EnumeratedMethodRegistrations.discover(method,new Summary(summary.calls(),List.of(),List.of(),true,true),index,()->{}).isEmpty())throw new AssertionError("Truncated registration accepted");
  }
  System.out.println("EnumeratedMethodRegistrationFixture PASS: matching method, different array index, truncated summary.");
 }
}
