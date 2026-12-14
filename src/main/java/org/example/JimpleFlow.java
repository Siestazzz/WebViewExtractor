package org.example;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.LongAdder;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.iface.reference.TypeReference;
import soot.*;
import soot.jimple.*;
import soot.options.Options;
import java.util.function.UnaryOperator;
import static org.example.DexFlow.*;

/** One worker JVM per APK. Only the shared base-summary cache requests bodies. */
final class JimpleFlow {
    final JimpleCalls interprocedural=new JimpleCalls();
    // Retain only context-sensitive bodies. Host bindings never enter this cache.
    private record Plan(Body body,List<V> inputs,Map<Unit,Site> sites,JimpleSolver.Graph graph) {}
    private final Map<SootMethod,Plan> plans=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger planUnits=new java.util.concurrent.atomic.AtomicInteger();
    private final LongAdder directContexts=new LongAdder();
    private final FutureTask<Void> setup;
    enum Mode { VERIFY, HYBRID, FAST }
    private final Mode mode;
    private final LongAdder refined=new LongAdder(), contextFallback=new LongAdder(), solved=new LongAdder();
    private final LongAdder skipped = new LongAdder();
    private final LongAdder direct = new LongAdder(), unresolved = new LongAdder();
    private final LongAdder accepted = new LongAdder(), different = new LongAdder(),
        unsupported = new LongAdder(), errors = new LongAdder();

    static JimpleFlow start(Path apk) {
        return switch (System.getenv().getOrDefault("WEBVIEW_FLOW","dex")) {
            case "dex" -> null;
            case "jimple" -> new JimpleFlow(apk, Mode.HYBRID);
            case "jimple-fast" -> new JimpleFlow(apk, Mode.FAST);
            case "jimple-verify" -> new JimpleFlow(apk, Mode.VERIFY);
            default -> throw new IllegalArgumentException("WEBVIEW_FLOW must be dex, jimple, jimple-fast or jimple-verify");
        };
    }

    JimpleFlow(Path apk, Mode mode) {
        this.mode = mode;
        setup = new FutureTask<>(() -> { startScene(apk, true); return null; });
        Thread.ofPlatform().daemon().name("soot-load").start(setup);
    }

    void ready() throws Exception { setup.get(); }

    Map<String,Long> stats() {
        Map<String,Long> stats=new TreeMap<>();
        stats.put("directContexts",directContexts.sum());
        stats.put("plans",(long)plans.size());
        stats.put("virtualTargets",interprocedural.resolved.sum());
        stats.put("virtualFallback",interprocedural.fallback.sum());
        stats.put("returnFlows",interprocedural.returns.sum());
        stats.putAll(Map.of("refined",refined.sum(),"contextFallback",contextFallback.sum(),"solved",solved.sum(),"skipped",skipped.sum(),"direct",direct.sum(),"unresolved",unresolved.sum(),"accepted", accepted.sum(), "different", different.sum(),
                      "unsupported", unsupported.sum(), "errors", errors.sum()));
        return stats;
    }

    static void startScene(Path apk, boolean prewarm) throws Exception {
        G.reset();
        Options options = Options.v();
        options.set_src_prec(Options.src_prec_apk);
        options.set_process_multiple_dex(true);
        options.set_process_dir(List.of(apk.toString()));
        options.set_whole_program(false);
        options.set_drop_bodies_after_load(false);
        options.set_allow_phantom_refs(true);
        options.set_output_format(Options.output_format_none);
        options.set_android_jars(Objects.requireNonNull(SootReader.androidJars(), "Set ANDROID_HOME").toString());
        if (prewarm) Scene.v().loadNecessaryClasses();
        else Scene.v().loadBasicClasses();
    }

    static SootMethod resolve(Method method) {
        String owner = CapabilityIndex.cls(method.getDefiningClass());
        SootClass type = Scene.v().getSootClassUnsafe(owner,false);
        if (type == null || type.isPhantom()) return null;
        String shape = CapabilityIndex.shape(method);
        for (SootMethod candidate : type.getMethods()) {
            if (candidate.getName().equals(method.getName())
                    && shape.equals(candidate.getName() + AbstractJasminClass.jasminDescriptorOf(candidate.makeRef())))
                return candidate;
        }
        return null;
    }

    private static boolean straightLineOpcode(String op) {
        return op.startsWith("move") || op.startsWith("return") || op.equals("new-instance")
            || op.startsWith("invoke-") || op.startsWith("const-string")
            || op.startsWith("iget") || op.startsWith("iput") || op.startsWith("sget")
            || op.startsWith("sput") || op.equals("nop");
    }

    // Never publish probes from a rejected conversion.
    Summary summarize(DexFlow flow, Method method, Set<V> probes, java.util.function.Supplier<Summary> dex) {
        var impl = method.getImplementation();
        if (impl == null || System.nanoTime() >= flow.deadline) {
            unsupported.increment();
            return dex.get();
        }
        if (mode == Mode.FAST) {
            // These methods would also require DEX decoding for verification.
            // Avoid spending the shared deadline on two equivalent analyses.
            for (var ins : impl.getInstructions()) {
                if (!straightLineOpcode(ins.getOpcode().name)) {
                    skipped.increment();
                    return dex.get();
                }
            }
        }
        Run run;
        Summary result;
        try {
            SootMethod target = interprocedural.declaration(flow.idx,method);
            if (target == null) {
                unresolved.increment();
                run = null;
                result = null;
            } else {
                try {
                    run = new Run(flow, method, target.retrieveActiveBody());
                    result = run.analyze();
                    if (result == null) unsupported.increment();
                    else if (!run.simple) solved.increment();
                } finally {
                    target.releaseActiveBody();
                }
            }
        } catch (RuntimeException ex) {
            errors.increment();
            if (errors.sum() <= 3) ex.printStackTrace(System.err);
            return dex.get();
        }
        if (result == null) return dex.get();
        if (mode != Mode.VERIFY && run.simple) {
            direct.increment();
            probes.addAll(run.probes);
        } else {
            Summary original = dex.get();
            if (!result.equals(original) || !List.copyOf(run.probes).equals(List.copyOf(probes))) {
                different.increment();
                return original;
            }
        }
        if(result.branched()&&!run.manifest&&!run.probes.isEmpty()&&run.body.getUnits().size()<=500){
            int count=run.body.getUnits().size();
            if(planUnits.addAndGet(count)>150000||plans.putIfAbsent(run.body.getMethod(),new Plan(run.body,List.copyOf(run.probes),run.sites,run.graph))!=null)
                planUnits.addAndGet(-count);
        }
        accepted.increment();
        return result;
    }

    private record Site(int offset, String opcode, MethodReference method) {}

    // A verified transfer graph can be specialized without decoding DEX again.
    // Restrict direct instantiation to pure guards. An unexpected guard, host
    // lookup, conversion failure or exhausted budget always uses the reference.
    Summary refine(DexFlow flow,Method method,List<V> probes,List<V> values,UnaryOperator<V> resolver){
        SootMethod target=interprocedural.declaration(flow.idx,method);
        Plan plan=target==null?null:plans.get(target);
        if(mode!=Mode.VERIFY&&plan!=null&&plan.inputs.stream().allMatch(JimpleFlow::pureGuard)){
            Map<V,V> inputs=new LinkedHashMap<>();
            for(V probe:plan.inputs)inputs.put(probe,resolver.apply(probe));
            try {
                Run run=new Run(flow,method,plan.body);
                run.reuse(plan);
                run.resolver=v->{
                    V actual=inputs.get(v);
                    if(actual==null)throw new JimpleSolver.Limit();
                    return actual;
                };
                Summary result=run.analyze();
                if(result!=null){
                    probes.addAll(inputs.keySet());
                    values.addAll(inputs.values());
                    directContexts.increment();refined.increment();
                    return result;
                }
            }catch(JimpleSolver.Limit rejected){
                // The specialization introduced a guard absent from the verified base.
            }catch(RuntimeException ex){errors.increment();}
        }
        Summary reference=flow.decode(method,v->{
            V resolved=resolver.apply(v);probes.add(v);values.add(resolved);return resolved;
        });
        if(reference.truncated()||System.nanoTime()>=flow.deadline)return reference;
        if(target==null||mode!=Mode.VERIFY&&plan==null){contextFallback.increment();return reference;}
        Map<V,V> inputs=new LinkedHashMap<>();
        for(int i=0;i<probes.size();i++){
            V previous=inputs.put(probes.get(i),values.get(i));
            if(previous!=null&&!previous.equals(values.get(i))){contextFallback.increment();return reference;}
        }
        try {
            try{
                Run run=new Run(flow,method,plan!=null?plan.body:target.retrieveActiveBody());
                if(plan!=null)run.reuse(plan);
                run.resolver=v->inputs.getOrDefault(v,v);
                Summary result=run.analyze();
                if(reference.equals(result)&&run.probes.equals(inputs.keySet())){
                    refined.increment();
                    return result;
                }
            } finally { if(plan==null)target.releaseActiveBody(); }
        } catch(RuntimeException ex){
            errors.increment();
            if(errors.sum()<=3)ex.printStackTrace(System.err);
        }
        contextFallback.increment();
        return reference;
    }
    static boolean pureGuard(V v){
        return switch(v.kind()){
            case "param","literal","class" -> true;
            default -> false;
        };
    }

    static final class Run {
        final DexFlow flow;
        final Method method;
        final Body body;
        final Map<Unit,Site> sites = new IdentityHashMap<>();
        final Map<Local,Integer> locals = new IdentityHashMap<>();
        final Map<Integer,Call> calls = new TreeMap<>();
        final Set<Write> writes = new LinkedHashSet<>();
        final Set<V> probes = new LinkedHashSet<>();
        final boolean manifest;
        UnaryOperator<V> resolver=UnaryOperator.identity();
        V returned;
        boolean branched, simple = true;

        Run(DexFlow flow, Method method, Body body) {
            this.flow = flow;
            this.method = method;
            this.body = body;
            manifest = ManifestProtocols.consumer(flow.idx, method);
            for (Local local : body.getLocals()) locals.put(local, locals.size());
        }

        // Keep DEX offsets and dispatch modes. A changed sequence cannot safely
        // identify an object or call site, even if the target sets are equal.
        boolean mapSites() {
            var order = new ArrayDeque<Map.Entry<String,Site>>();
            int offset = 0;
            for (var ins : method.getImplementation().getInstructions()) {
                String op = ins.getOpcode().name;
                // DEX constants can be retyped or folded by Jimple. Validate
                // such methods as well as control flow and nontrivial operations.
                if (!straightLineOpcode(op)) simple = false;
                if (ins instanceof ReferenceInstruction r) {
                    if (op.startsWith("invoke-") && r.getReference() instanceof MethodReference ref)
                        order.add(Map.entry(CapabilityIndex.key(ref), new Site(offset,op,ref)));
                    if ((op.equals("new-instance") || op.equals("new-array")) && r.getReference() instanceof TypeReference t)
                        order.add(Map.entry(t.getType(), new Site(offset,op,null)));
                }
                offset += ins.getCodeUnits();
            }
            for (Unit u : body.getUnits()) {
                String id;
                if (u instanceof Stmt st && st.containsInvokeExpr()) {
                    SootMethodRef r = st.getInvokeExpr().getMethodRef();
                    id = desc(r.getDeclaringClass().getType()) + "->" + r.getName() + AbstractJasminClass.jasminDescriptorOf(r);
                } else if (u instanceof AssignStmt a && a.getRightOp() instanceof AnyNewExpr n) {
                    id = desc(n.getType());
                } else continue;
                var entry = order.poll();
                if (entry == null || !entry.getKey().equals(id)) return false;
                sites.put(u, entry.getValue());
            }
            return order.isEmpty();
        }

        static String desc(Type t) { return AbstractJasminClass.jasminDescriptorOf(t); }
        static String type(Type t) { return CapabilityIndex.cls(desc(t)); }
        static String field(FieldRef f) {
            var r = f.getFieldRef();
            return desc(r.declaringClass().getType()) + "->" + r.name() + ":" + desc(r.type());
        }
        V receiver(FieldRef f, Map<Integer,V> state) {
            if (f instanceof InstanceFieldRef instance) return value(instance.getBase(), state);
            var owner = f.getFieldRef().declaringClass();
            return V.of("static",owner.getName(),desc(owner.getType()));
        }
        V probe(V v) { probes.add(v); return resolver.apply(v); }
        V value(Value v, Map<Integer,V> state) {
            // Soot can synthesize primitive casts and constants even for a
            // straight-line body. Their types need the DEX parity check.
            if (v instanceof CastExpr || (v instanceof Constant && !(v instanceof StringConstant))) simple = false;
            if(v instanceof CaughtExceptionRef)return V.of("unknown","java.lang.Throwable","exception");
            if(v instanceof InstanceOfExpr test){
                V actual=probe(value(test.getOp(),state));
                if(actual.kind().equals("literal")&&"0".equals(actual.literal()))return V.literal("number","0");
                if(Set.of("host","object","new","class").contains(actual.kind())&&actual.type()!=null)
                    return V.literal("number",flow.idx.subtype(actual.type(),type(test.getCheckType()))?"1":"0");
                return UNKNOWN;
            }
            if (v instanceof Local l) return state.getOrDefault(locals.get(l),UNKNOWN);
            if (v instanceof ThisRef) return V.of("param",type(v.getType()),"0");
            if (v instanceof ParameterRef p)
                return V.of("param",type(p.getType()),Integer.toString(p.getIndex() + (body.getMethod().isStatic() ? 0 : 1)));
            if (v instanceof StringConstant c) return V.literal("java.lang.String",c.value);
            if (v instanceof NullConstant) return V.literal("number","0");
            if (v instanceof IntConstant c) return V.literal("number",Integer.toString(c.value));
            if (v instanceof LongConstant c) return V.literal("number",Long.toString(c.value));
            if (v instanceof ClassConstant c) return V.of("class",CapabilityIndex.cls(c.value),c.value);
            if (v instanceof FieldRef f) return expr("field",type(f.getType()),field(f),List.of(receiver(f,state)));
            if (v instanceof CastExpr c) return expr("cast",type(c.getCastType()),"cast",List.of(value(c.getOp(),state)));
            if (v instanceof ArrayRef a) return expr("array_element",null,"array_element",List.of(value(a.getBase(),state),value(a.getIndex(),state)));
            if (v instanceof BinopExpr b && (b instanceof XorExpr || b instanceof OrExpr || b instanceof AndExpr))
                return expr("int_binary","number",b instanceof XorExpr ? "xor" : b instanceof OrExpr ? "or" : "and",
                    List.of(value(b.getOp1(),state),value(b.getOp2(),state)));
            return UNKNOWN;
        }

        void transfer(Stmt st, Map<Integer,V> state) {
            V result = null;
            if (st.containsInvokeExpr()) {
                var call = st.getInvokeExpr();
                var site = sites.get(st);
                var args = new ArrayList<V>();
                if (call instanceof InstanceInvokeExpr i) args.add(value(i.getBase(),state));
                for (Value arg : call.getArgs()) args.add(value(arg,state));
                result = flow.invoke(site.method,site.opcode,site.offset,args,calls,writes,manifest,this::probe);
            }
            if (st instanceof DefinitionStmt d) {
                Value right = d.getRightOp(), left = d.getLeftOp();
                if (right instanceof AnyNewExpr) {
                    String id = flow.idx.methodId(method) + "@" + sites.get(st).offset;
                    result = right instanceof NewArrayExpr a
                        ? expr("array_new",desc(a.getType()),id,List.of(value(a.getSize(),state)))
                        : V.of("new",type(right.getType()),id);
                }
                if (result == null) result = value(right,state);
                if (left instanceof Local l) state.put(locals.get(l),result);
                else if (left instanceof FieldRef f) writes.add(new Write(field(f),receiver(f,state),result));
                else if (left instanceof ArrayRef a) writes.add(new Write("$element:" + value(a.getIndex(),state).literal(),value(a.getBase(),state),result));
            } else if (st instanceof ReturnStmt r) returned = JimpleCalls.join(returned,value(r.getOp(),state));
        }

        JimpleSolver.Graph graph;
        void reuse(Plan plan){
            sites.putAll(plan.sites);
            graph=plan.graph;
            simple=false;
        }
        Summary analyze() {
            if ((graph==null&&!mapSites()) || body.getUnits().isEmpty()) return null;
            if(!body.getTraps().isEmpty()||!method.getImplementation().getTryBlocks().isEmpty())simple=false;
            if (simple) {
                Map<Integer,V> state = new HashMap<>();
                for (Unit u : body.getUnits()) {
                    if (u.branches() || System.nanoTime()>=flow.deadline) return null;
                    transfer((Stmt)u,state);
                }
                return finish();
            }
            if(body.getUnits().size()>4096)return null;
            if(graph==null)graph=new JimpleSolver.Graph(body);
            JimpleSolver solver;
            try { solver=new JimpleSolver(graph,this); }
            catch(JimpleSolver.Limit limit){return null;}
            // Drop intermediate fixed-point effects; summarize only reachable final states.
            calls.clear();writes.clear();probes.clear();returned=null;
            branched=!body.getTraps().isEmpty();
            for(Unit u:body.getUnits()){
                var before=solver.getFlowBefore(graph.entries.get(u));
                if(before==null||!before.reachable)continue;
                var stmt=(Stmt)u;
                permitted(stmt,null,before.locals);
                transfer(stmt,new HashMap<>(before.locals));
            }
            return finish();
        }

        boolean permitted(Stmt stmt,Unit successor,Map<Integer,V> state){
            if(stmt instanceof SwitchStmt sw){
                branched=true;
                Long key=number(probe(value(sw.getKey(),state)));
                return successor==null||key==null||key<Integer.MIN_VALUE||key>Integer.MAX_VALUE||
                    successor==sw.getTargetForValue(key.intValue());
            }
            if(stmt instanceof IfStmt branch && branch.getCondition() instanceof ConditionExpr test){
                branched=true;
                String op=test instanceof EqExpr?"if-eq":test instanceof NeExpr?"if-ne":
                    test instanceof LtExpr?"if-lt":test instanceof LeExpr?"if-le":test instanceof GtExpr?"if-gt":"if-ge";
                V left=probe(value(test.getOp1(),state)),right=value(test.getOp2(),state);
                if(test.getOp2() instanceof Local)right=probe(right);
                Boolean take=condition(op,left,right);
                return successor==null||take==null||successor==(take?branch.getTarget():body.getUnits().getSuccOf(stmt));
            }
            return true;
        }

        Summary finish() {
            return new Summary(List.copyOf(calls.values()),List.copyOf(writes),
                returned==null ? List.of() : alternatives(returned),branched,false);
        }
    }
}
