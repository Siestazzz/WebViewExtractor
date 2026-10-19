package org.example;
import java.util.*;import org.jf.dexlib2.Opcode;import org.jf.dexlib2.iface.Method;import org.jf.dexlib2.iface.instruction.*;import org.jf.dexlib2.iface.reference.FieldReference;import static org.example.DexFlow.*;
/** Limited demand effects for a fresh local object's terminal returned field. */
final class ReturnedFieldWrites {
 static void capture(Summary summary,CapabilityEngine.Job job,CapabilityEngine engine,CapabilityEngine.Host host,int depth,Set<String> visiting){
  if(summary.truncated()||summary.writes().isEmpty()||depth>12)return;
  Map<String,Set<V>> demands=new HashMap<>();Set<V> seen=Collections.newSetFromMap(new IdentityHashMap<>());
  for(V value:summary.returns())demand(value,demands,seen);
  if(demands.isEmpty())return;
  Map<String,Set<String>> terminal=terminalFields(job.method());
  for(var demand:demands.entrySet()){
   if(!terminal.containsKey(demand.getKey())){host.gaps.add("returned_field_write_order_unresolved:"+CapabilityIndex.key(job.method())+":"+demand.getKey());continue;}
   // Only the final summarized write is required. Its value already preserves
   // merged branch alternatives; unrelated fields and cached/unknown aliases stay untouched.
   for(V fresh:demand.getValue()){
    if(!terminal.get(demand.getKey()).contains(fresh.id())){host.gaps.add("returned_field_write_receiver_order_unresolved:"+CapabilityIndex.key(job.method()));continue;}
    Write selected=null;for(Write write:summary.writes())if(write.field().equals(demand.getKey())&&alternatives(write.receiver()).contains(fresh))selected=write;
    if(selected==null)continue;
    if(System.nanoTime()>=Math.min(engine.deadline,host.localDeadline)){host.gaps.add("returned_field_write_deadline");return;}
    V receiver=engine.eval(fresh,job,host,depth+1,new HashSet<>(visiting));
    if(!receiver.kind().equals("object"))continue;
    V value=engine.eval(selected.value(),job,host,depth+1,new HashSet<>(visiting));
    engine.applyWrite(host,selected.field(),receiver,value);
   }
  }
 }
 static void demand(V value,Map<String,Set<V>> fields,Set<V> seen){
  if(seen.size()>=64||!seen.add(value))return;
  if(value.kind().equals("field")&&value.args().size()==1)for(V receiver:alternatives(value.args().get(0)))if(receiver.kind().equals("new"))fields.computeIfAbsent(value.id(),k->new LinkedHashSet<>()).add(receiver);
  for(V child:value.args())demand(child,fields,seen);
 }
 static Map<String,Set<String>> terminalFields(Method method){
  if(method.getImplementation()==null)return Map.of();List<Instruction> code=new ArrayList<>();List<Integer> offsets=new ArrayList<>();int offset=0;
  for(Instruction instruction:method.getImplementation().getInstructions()){if(code.size()>=500||instruction instanceof OffsetInstruction branch&&branch.getCodeOffset()<=0)return Map.of();offsets.add(offset);code.add(instruction);offset+=instruction.getCodeUnits();}
  Map<String,Integer> lastWrite=new HashMap<>();for(int i=0;i<code.size();i++)if(code.get(i).getOpcode()==Opcode.IPUT_OBJECT&&code.get(i) instanceof ReferenceInstruction r&&r.getReference() instanceof FieldReference field)lastWrite.put(key(field),i);
  Map<String,Set<String>> result=new HashMap<>();Map<Integer,String> allocations=new HashMap<>();
  for(int i=0;i<code.size();i++){
   Instruction current=code.get(i);
   if(current.getOpcode()==Opcode.IGET_OBJECT&&current instanceof ReferenceInstruction r&&r.getReference() instanceof FieldReference field){
    String fieldKey=key(field);String fresh=allocations.get(((TwoRegisterInstruction)current).getRegisterB());
    if(fresh!=null&&lastWrite.getOrDefault(fieldKey,Integer.MAX_VALUE)<i){int register=((OneRegisterInstruction)current).getRegisterA();
     for(int j=i+1;j<Math.min(code.size(),i+5);j++){Instruction next=code.get(j);if(next.getOpcode()==Opcode.NOP||next.getOpcode()==Opcode.MONITOR_EXIT)continue;if(next.getOpcode()==Opcode.RETURN_OBJECT&&((OneRegisterInstruction)next).getRegisterA()==register)result.computeIfAbsent(fieldKey,k->new HashSet<>()).add(fresh);break;}
    }
   }
   if(current.getOpcode()==Opcode.NEW_INSTANCE)allocations.put(((OneRegisterInstruction)current).getRegisterA(),CapabilityIndex.key(method)+"@"+offsets.get(i));
   else if(Set.of(Opcode.MOVE_OBJECT,Opcode.MOVE_OBJECT_FROM16,Opcode.MOVE_OBJECT_16).contains(current.getOpcode())){var move=(TwoRegisterInstruction)current;String value=allocations.get(move.getRegisterB());if(value==null)allocations.remove(move.getRegisterA());else allocations.put(move.getRegisterA(),value);}
   else if(current.getOpcode().setsRegister()&&current instanceof OneRegisterInstruction register)allocations.remove(register.getRegisterA());
  }return result;
 }
 static String key(FieldReference field){return field.getDefiningClass()+"->"+field.getName()+":"+field.getType();}
}
