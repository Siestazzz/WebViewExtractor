package org.example;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.*;
import org.jf.dexlib2.iface.Method;

/**
 * Run in a fresh JVM with the test classpath, ANDROID_HOME and arguments
 * {@code apk sampleSizeOrTraceFile [workers]}. A trace has one full DEX
 * method ID per line, e.g. the sorted keys of the scheduler's shared flow cache.
 * Measures one Jimple summary pass followed by cache reads. Exit 2 signals
 * missing, truncated or recomputed summaries, or a deadline overrun.
 */
public final class SelectiveJimpleBenchmark {
    private static double elapsed(long start) {
        return (System.nanoTime() - start) / 1e9;
    }

    public static void main(String[] args) throws Exception {
        Path apk = Path.of(args[0]).toAbsolutePath();
        long start = System.nanoTime(), deadline = start + 285_000_000_000L;
        var index = new CapabilityIndex();
        index.read(apk, deadline);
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
        var truncated = new AtomicInteger();
        var misses = new AtomicInteger();
        var cold = new DexFlow.Summary[methods.size()];
        try (var pool = new ForkJoinPool(workers)) {
            long summaryStart = System.nanoTime();
            pool.submit(() -> java.util.stream.IntStream.range(0, methods.size()).parallel().forEach(i -> {
                var method = methods.get(i);
                if (method.getImplementation() == null || System.nanoTime() >= deadline) return;
                cold[i] = flow.summary(method);
                if (cold[i].truncated()) truncated.incrementAndGet();
            })).get();
            double summarySeconds = elapsed(summaryStart);
            int decoded = flow.decoded;
            long warmStart = System.nanoTime();
            pool.submit(() -> java.util.stream.IntStream.range(0, methods.size()).parallel().forEach(i -> {
                if (cold[i] == null || flow.summary(methods.get(i)) != cold[i]) misses.incrementAndGet();
            })).get();
            System.out.printf(Locale.ROOT,
                "summary_s=%.3f warm_s=%.3f decoded=%d truncated=%d misses=%d total_s=%.3f%n",
                summarySeconds, elapsed(warmStart), decoded, truncated.get(), misses.get(), elapsed(start));
            if (decoded != methods.size() || flow.decoded != decoded || truncated.get() != 0
                    || misses.get() != 0 || System.nanoTime() >= deadline) System.exit(2);
        }
    }
}
