package org.example;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import soot.jimple.Stmt;
import java.util.*;
import org.jf.dexlib2.iface.Method;
import soot.*;
import static org.example.JimpleFlow.startScene;
import soot.toolkits.graph.ExceptionalUnitGraph;
import soot.toolkits.scalar.SimpleLocalDefs;

/**
 * Run in a fresh JVM with the test classpath, ANDROID_HOME and arguments
 * {@code apk sampleSizeOrTraceFile [workers]}. A trace has one full DEX
 * method ID per line, e.g. the sorted keys of the scheduler's shared flow cache.
 * Set -Dsoot.prewarm=true to load class signatures while indexing.
 * Only requested bodies are converted. Exit 2 signals incomplete processing
 * or different invoke target sets. Equal sets do not establish equal summaries.
 */
public final class SelectiveJimpleBenchmark {
    private static double elapsed(long start) {
        return (System.nanoTime() - start) / 1e9;
    }

    public static void main(String[] args) throws Exception {
        Path apk = Path.of(args[0]).toAbsolutePath();
        long start = System.nanoTime(), deadline = start + 285_000_000_000L;
        var index = new CapabilityIndex();
        boolean prewarm = Boolean.getBoolean("soot.prewarm");
        var setup = new FutureTask<Double>(() -> {
            startScene(apk, true);
            return elapsed(start);
        });
        if (prewarm) Thread.ofPlatform().daemon().start(setup);
        index.read(apk, deadline);
        if (prewarm) System.out.printf(Locale.ROOT, "prewarm_s=%.3f%n", setup.get());
        var methods = new ArrayList<Method>();
        if (args[1].matches("[0-9]+")) {
            int limit = Integer.parseInt(args[1]);
            for (String id : new TreeSet<>(index.relevant)) {
                Method method = index.methods.get(id);
                if (method != null && method.getImplementation() != null) methods.add(method);
            }
            Collections.shuffle(methods, new Random(42));
            if (limit < methods.size()) methods.subList(limit, methods.size()).clear();
        } else {
            for (String id : Files.readAllLines(Path.of(args[1])))
                methods.add(Objects.requireNonNull(index.methods.get(id), id));
        }
        int workers = args.length > 2 ? Integer.parseInt(args[2]) : 8;
        if (methods.isEmpty() || new HashSet<>(methods).size() != methods.size())
            throw new IllegalArgumentException("Expected unique method IDs and a nonempty sample");
        System.out.printf(Locale.ROOT, "index_s=%.3f sample=%d workers=%d%n", elapsed(start), methods.size(), workers);
        var flow = new DexFlow(index, deadline);
        var errors = new AtomicInteger();
        var completed = new AtomicInteger();
        var missing = new AtomicInteger();
        var extra = new AtomicInteger();
        var truncated = new AtomicInteger();
        var invokes = new ConcurrentHashMap<Method, Set<String>>();
        var lostRaw = new AtomicInteger();
        var synthetic = new AtomicInteger();
        var empty = new AtomicInteger();
        try (var pool = new ForkJoinPool(workers)) {
            long dexStart = System.nanoTime();
            pool.submit(() -> methods.parallelStream().forEach(method -> {
                if (flow.summary(method).truncated()) truncated.incrementAndGet();
            })).get();
            System.out.printf(Locale.ROOT, "dex_s=%.3f truncated=%d%n", elapsed(dexStart), truncated.get());
            long sootStart = System.nanoTime();
            if (!prewarm) startScene(apk, false);
            System.out.printf(Locale.ROOT, "setup_s=%.3f classes=%d%n", elapsed(sootStart), Scene.v().getClasses().size());
            var targets = new LinkedHashMap<Method,SootMethod>();
            for (Method method : methods) {
                if (System.nanoTime() >= deadline) break;
                if (method.getImplementation() == null) {
                    empty.incrementAndGet();
                    continue;
                }
                try {
                    if (!prewarm) Scene.v().forceResolve(CapabilityIndex.cls(method.getDefiningClass()), SootClass.BODIES);
                    targets.put(method, Objects.requireNonNull(JimpleFlow.resolve(method),"unresolved target"));
                } catch (RuntimeException ex) {
                    if (errors.incrementAndGet() <= 3) ex.printStackTrace(System.err);
                }
            }
            long conversion = System.nanoTime();
            System.out.printf(Locale.ROOT, "resolved=%d no_body=%d setup_and_resolve_s=%.3f%n",
                targets.size(), empty.get(), elapsed(sootStart));
            pool.submit(() -> targets.entrySet().parallelStream().forEach(pair -> {
                if (System.nanoTime() >= deadline) return;
                SootMethod target = pair.getValue();
                try {
                    Body body = target.retrieveActiveBody();
                    new SimpleLocalDefs(new ExceptionalUnitGraph(body));
                    Set<String> actual = new HashSet<>();
                    for (Unit unit : body.getUnits()) {
                        if (!(unit instanceof Stmt stmt) || !stmt.containsInvokeExpr()) continue;
                        SootMethodRef ref = stmt.getInvokeExpr().getMethodRef();
                        actual.add("L" + ref.getDeclaringClass().getName().replace('.', '/') + ";->"
                            + ref.getName() + AbstractJasminClass.jasminDescriptorOf(ref));
                    }
                    invokes.put(pair.getKey(), actual);
                    int count = completed.incrementAndGet();
                    if (count % 10000 == 0)
                        System.out.printf(Locale.ROOT, "n=%d soot_s=%.3f%n", count, elapsed(sootStart));
                } catch (RuntimeException ex) {
                    if (errors.incrementAndGet() <= 3) ex.printStackTrace(System.err);
                } finally {
                    target.releaseActiveBody();
                }
            })).get();
            double sootSeconds = elapsed(sootStart);
            double bodySeconds = elapsed(conversion);
            long compare = System.nanoTime();
            pool.submit(() -> invokes.entrySet().parallelStream().forEach(pair -> {
                var dex = flow.cache.get(index.methodId(pair.getKey()));
                if (!dex.truncated()) {
                    var actual = pair.getValue();
                    Set<String> expected = new HashSet<>();
                    for (var call : dex.calls()) expected.add(call.method());
                    if (!actual.equals(expected)) {
                        var raw = new HashSet<String>();
                        for (var ins : pair.getKey().getImplementation().getInstructions()) {
                            if (ins.getOpcode().name.startsWith("invoke-")
                                    && ins instanceof ReferenceInstruction r
                                    && r.getReference() instanceof MethodReference m)
                                raw.add(CapabilityIndex.key(m));
                        }
                        var lost = new HashSet<>(expected);
                        lost.removeAll(actual);
                        if (!lost.isEmpty()) {
                            missing.incrementAndGet();
                            if (raw.containsAll(lost)) lostRaw.incrementAndGet();
                        }
                        if (!raw.containsAll(actual)) synthetic.incrementAndGet();
                    }
                    if (!expected.containsAll(actual)) extra.incrementAndGet();
                }
            })).get();
            System.out.printf(Locale.ROOT, "compare_s=%.3f%n", elapsed(compare));
            System.out.printf(Locale.ROOT, "missing_present_in_dex=%d differing_with_non_dex_invokes=%d%n",
                lostRaw.get(), synthetic.get());
            System.out.printf(Locale.ROOT, "ok=%d errors=%d missing_calls_methods=%d extra_calls_methods=%d body_graph_invokes_s=%.3f soot_s=%.3f total_s=%.3f%n",
                completed.get(), errors.get(), missing.get(), extra.get(), bodySeconds, sootSeconds, elapsed(start));
        }
        if (errors.get() > 0 || completed.get() + empty.get() != methods.size()
                || missing.get() > 0 || extra.get() > 0 || completed.get() == 0) System.exit(2);
    }
}
