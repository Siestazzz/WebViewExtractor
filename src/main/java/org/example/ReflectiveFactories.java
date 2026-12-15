package org.example;

import java.util.*;
import org.jf.dexlib2.iface.Method;
import static org.example.DexFlow.*;

/** Actual, resolved reflection construction; no global class or service enumeration. */
final class ReflectiveFactories {
    static final String FOR_NAME="Ljava/lang/Class;->forName(Ljava/lang/String;)Ljava/lang/Class;";
    static final String FOR_NAME_LOADER="Ljava/lang/Class;->forName(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;";
    static final String CLASS_NEW="Ljava/lang/Class;->newInstance()Ljava/lang/Object;";
    static final String CONSTRUCTORS="Ljava/lang/Class;->getDeclaredConstructors()[Ljava/lang/reflect/Constructor;";
    static final String PUBLIC_CONSTRUCTOR="Ljava/lang/Class;->getConstructor([Ljava/lang/Class;)Ljava/lang/reflect/Constructor;";
    static final String CONSTRUCTOR_NEW="Ljava/lang/reflect/Constructor;->newInstance([Ljava/lang/Object;)Ljava/lang/Object;";
    static final Set<String> APIS=Set.of(FOR_NAME,FOR_NAME_LOADER,CLASS_NEW,CONSTRUCTORS,PUBLIC_CONSTRUCTOR,CONSTRUCTOR_NEW);
    static V resolve(V expression,List<V> args,CapabilityEngine engine,CapabilityEngine.Job job,CapabilityEngine.Host host,int depth,Set<String> visiting){
        if(!APIS.contains(expression.id()))return null;
        if(args.isEmpty())return UNKNOWN;
        V result=null;boolean unresolved=false;
        for(V receiver:alternatives(args.get(0))){
            // Null receivers throw before reflection can return a value. Retain
            // real unknown alternatives, but do not erase another normal result.
            if(!expression.id().equals(FOR_NAME)&&receiver.kind().equals("literal")&&"0".equals(receiver.literal()))continue;
            V value=UNKNOWN;
            if(expression.id().equals(FOR_NAME)&&args.size()==1||expression.id().equals(FOR_NAME_LOADER)&&args.size()==3){
                if(receiver.literal()!=null&&engine.idx.classes.containsKey(receiver.literal()))value=V.of("class",receiver.literal(),CapabilityEngine.desc(receiver.literal()));
                else host.gaps.add("reflective_class_name_unresolved:"+CapabilityIndex.key(job.method()));
            }else if(expression.id().equals(CLASS_NEW)&&args.size()==1&&receiver.kind().equals("class")){
                Method ctor=engine.idx.byClass.getOrDefault(receiver.type(),List.of()).stream().filter(m->m.getName().equals("<init>")&&m.getParameterTypes().isEmpty()).findFirst().orElse(null);
                value=create(expression,receiver.type(),ctor,engine,job,host,depth,visiting);
            }else if(expression.id().equals(PUBLIC_CONSTRUCTOR)&&args.size()==2&&receiver.kind().equals("class")){
                List<V> parameters="[Ljava/lang/Class;".equals(args.get(1).type())?elements(args.get(1),host):null;
                List<String> types=new ArrayList<>();
                if(parameters!=null)for(V parameter:parameters){
                    if(!parameter.kind().equals("class")){parameters=null;break;}
                    types.add(parameter.id());
                }
                if(parameters!=null){
                    Method ctor=engine.idx.resolve(CapabilityEngine.desc(receiver.type())+"-><init>("+String.join("",types)+")V");
                    if(ctor!=null&&CapabilityIndex.cls(ctor.getDefiningClass()).equals(receiver.type())&&(ctor.getAccessFlags()&1)!=0)
                        value=V.of("reflect_constructor",receiver.type(),CapabilityIndex.key(ctor));
                    else host.gaps.add("reflective_public_constructor_lookup_unresolved:"+receiver.type());
                }else host.gaps.add("reflective_constructor_parameter_types_unresolved:"+receiver.type());
            }else if(expression.id().equals(CONSTRUCTORS)&&args.size()==1&&receiver.kind().equals("class")){
                List<Method> constructors=engine.idx.byClass.getOrDefault(receiver.type(),List.of()).stream().filter(m->m.getName().equals("<init>")).toList();
                // Reflection array order is unspecified. Only a singleton is exact.
                if(constructors.size()==1){
                    value=V.of("object","[Ljava/lang/reflect/Constructor;","reflective_constructors:"+receiver.type()+"|"+engine.allocationContext(job));
                    host.arrayLengths.put(value.id(),1L);
                    engine.applyWrite(host,"$element:0",value,V.of("reflect_constructor",receiver.type(),CapabilityIndex.key(constructors.get(0))));
                }else host.gaps.add("reflective_constructor_array_order_unresolved:"+receiver.type());
            }else if(expression.id().equals(CONSTRUCTOR_NEW)&&args.size()==2&&receiver.kind().equals("reflect_constructor")){
                List<V> arguments=elements(args.get(1),host);
                Method ctor=engine.idx.resolve(receiver.id());
                if(arguments!=null&&ctor!=null&&arguments.size()==ctor.getParameterTypes().size()){
                    List<V> bound=new ArrayList<>();boolean valid=true;
                    for(int i=0;i<arguments.size();i++){
                        V argument=arguments.get(i);String expected=ctor.getParameterTypes().get(i).toString();
                        V resolved=compatible(argument,expected,engine.idx);
                        if(resolved==null){valid=false;break;}bound.add(resolved);
                    }
                    if(valid)value=create(expression,receiver.type(),ctor,engine,job,host,depth,visiting,bound);
                    else host.gaps.add("reflective_constructor_argument_type_unresolved:"+receiver.type());
                }else host.gaps.add("reflective_constructor_arguments_unresolved:"+receiver.type());
            }else host.gaps.add("reflective_factory_receiver_unresolved:"+expression.id());
            if(value.equals(UNKNOWN))unresolved=true;
            else result=union(result,value);
        }
        if(result==null)return UNKNOWN;
        // A failed proof for one alternative must not erase another actual Class
        // origin. Keep an explicit unknown branch; never widen it to APK subtypes.
        return unresolved?union(result,V.of("unknown",expression.type(),"reflective_factory_unresolved:"+expression.id())):result;
    }
    static List<V> elements(V array,CapabilityEngine.Host host){
        Long size=host.arrayLengths.get(array.id());
        Map<String,V> values=host.arrays.getOrDefault(array.id(),Map.of());
        if(size==null||size<0||size>256||values.containsKey("*"))return null;
        List<V> result=new ArrayList<>();
        for(int i=0;i<size;i++){V value=values.get(String.valueOf(i));if(value==null)return null;result.add(value);}
        return result;
    }
    static V compatible(V value,String expected,CapabilityIndex index){
        V result=null;
        for(V option:alternatives(value)){
            V converted=null;
            if(expected.equals("I")&&option.kind().equals("boxed_integer"))converted=V.literal("number",option.literal());
            else if(expected.equals("Z")&&option.kind().equals("boxed_boolean"))converted=option.args().get(0);
            else if(expected.startsWith("L")||expected.startsWith("[")){
                if(option.kind().equals("literal")&&"number".equals(option.type())&&"0".equals(option.literal()))converted=option;
                else if(option.type()!=null&&!option.kind().equals("unknown")&&index.subtype(option.type(),CapabilityIndex.cls(expected)))converted=option;
            }
            if(converted==null)return null;
            result=union(result,converted);
        }return result;
    }
    static V create(V expression,String type,Method ctor,CapabilityEngine engine,CapabilityEngine.Job job,CapabilityEngine.Host host,int depth,Set<String> visiting){
        return create(expression,type,ctor,engine,job,host,depth,visiting,List.of());
    }
    static V create(V expression,String type,Method ctor,CapabilityEngine engine,CapabilityEngine.Job job,CapabilityEngine.Host host,int depth,Set<String> visiting,List<V> arguments){
        var declaration=engine.idx.classes.get(type);
        if(declaration==null||(declaration.getAccessFlags()&1)==0||(declaration.getAccessFlags()&(0x200|0x400))!=0||ctor==null||(ctor.getAccessFlags()&1)==0||ctor.getParameterTypes().size()!=arguments.size()){
            host.gaps.add("reflective_public_noarg_constructor_unresolved:"+type);return UNKNOWN;
        }
        V object=V.of("object",type,"reflective_factory:"+CapabilityIndex.key(job.method())+"@"+expression.kind()+":"+expression.id()+"|"+engine.allocationContext(job)+"|"+type);
        List<V> actual=new ArrayList<>();actual.add(object);actual.addAll(arguments);
        engine.materializeConstructor(ctor,actual,job,host,depth+1,new HashSet<>(visiting));
        return object;
    }
}
