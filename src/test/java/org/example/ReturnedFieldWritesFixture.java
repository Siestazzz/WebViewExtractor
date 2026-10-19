package org.example;
import java.nio.file.*;import java.util.*;import org.jf.dexlib2.*;import org.jf.dexlib2.immutable.*;import org.jf.dexlib2.immutable.instruction.*;import org.jf.dexlib2.iface.instruction.Instruction;import org.jf.dexlib2.immutable.reference.*;import static org.example.DexFlow.*;import static org.example.ServiceConstructorArrayProbe.*;
final class ReturnedFieldWritesFixture {
 static final String CELL="Ldemand/Cell;",HELPER="Ldemand/Helper;",P0="demand.First",P1="demand.Second";
 static ImmutableDexFile build(String mode){List<Instruction> code=new ArrayList<>();code.add(make(0,CELL));code.add(call(Opcode.INVOKE_DIRECT,CELL,"<init>",List.of(),"V",0));
  if(mode.equals("early"))code.add(get(1,0,CELL,"item",OBJ));
  code.add(put(4,0,CELL,"item",OBJ));
  if(mode.equals("unrelated")){code.add(make(2,"Ldemand/Second;"));code.add(new ImmutableInstruction21c(Opcode.SPUT_OBJECT,2,new ImmutableFieldReference(HELPER,"unrelated",OBJ)));}
  if(mode.equals("two")){code.add(make(2,CELL));code.add(make(3,"Ldemand/Second;"));code.add(put(3,2,CELL,"item",OBJ));}
  if(mode.equals("recursive")){code.add(call(Opcode.INVOKE_STATIC,HELPER,"pick",List.of(OBJ),OBJ,4));code.add(result(3));code.add(put(3,0,CELL,"item",OBJ));}
  if(!mode.equals("early"))code.add(get(1,mode.equals("alias")?4:0,CELL,"item",OBJ));
  if(mode.equals("later")){code.add(make(3,"Ldemand/Second;"));code.add(put(3,0,CELL,"item",OBJ));}
  code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,1));
  return new ImmutableDexFile(Opcodes.getDefault(),List.of(clazz(CELL,OBJ,List.of(),List.of(field(CELL,"item",OBJ)),method(CELL,"<init>",List.of(),"V",0x10001,1,List.of(end()),false)),clazz(HELPER,OBJ,List.of(),List.of(new ImmutableField(HELPER,"unrelated",OBJ,9,null,Set.of(),Set.of())),method(HELPER,"pick",List.of(OBJ),OBJ,9,5,code,false)),clazz("Ldemand/First;",OBJ,List.of(),List.of()),clazz("Ldemand/Second;",OBJ,List.of(),List.of())));
 }
 static void run()throws Exception{
  for(String mode:List.of("plain","unrelated","two","early","later","alias","unknown","recursive")){
   Path dex=Files.createTempFile("returned-field-",".dex");try{DexFileFactory.writeDexFile(dex.toString(),build(mode));long deadline=System.nanoTime()+20_000_000_000L;var idx=new CapabilityIndex();idx.read(dex,deadline);var e=new CapabilityEngine(idx,new ApkInventory(),deadline);var h=e.new Host("demand.Host");var m=idx.resolve(HELPER+"->pick("+OBJ+")"+OBJ);V argument=V.of("object",mode.equals("alias")?"demand.Cell":P0,"first");if(mode.equals("unknown"))argument=UNKNOWN;var j=new CapabilityEngine.Job(m,List.of(argument),List.of("actual-call"),true);V result=e.eval(expr("return","java.lang.Object",CapabilityIndex.key(m),List.of(argument)),j,h,0,new HashSet<>());
    boolean positive=Set.of("plain","unrelated","two").contains(mode);if(positive?!alternatives(result).stream().anyMatch(v->v.kind().equals("object")&&P0.equals(v.type())):alternatives(result).stream().anyMatch(v->v.kind().equals("object")&&Set.of(P0,P1).contains(v.type())))throw new AssertionError(mode+": "+result+" "+h.gaps);
    if(h.heap.keySet().stream().anyMatch(k->k.contains("unrelated")))throw new AssertionError("Unrelated write executed");
    if((mode.equals("early")||mode.equals("later"))&&h.gaps.stream().noneMatch(g->g.startsWith("returned_field_write_order_unresolved:")))throw new AssertionError("Ordering uncertainty hidden");
    if(positive){V other=V.of("object",P1,"second");var secondJob=new CapabilityEngine.Job(m,List.of(other),List.of("second-call"),true);V second=e.eval(expr("return","java.lang.Object",CapabilityIndex.key(m),List.of(other)),secondJob,h,0,new HashSet<>());
     if(alternatives(second).stream().noneMatch(v->P1.equals(v.type()))||alternatives(second).stream().anyMatch(v->P0.equals(v.type())))throw new AssertionError("Same-type fresh receiver contexts merged: "+second);
    }
    System.out.println("ReturnedFieldWritesFixture "+mode+" "+result);
   }finally{Files.deleteIfExists(dex);}
  }
 }
 public static void main(String[]args)throws Exception{run();}
}
