package bank.simulation;

import bank.api.Bank;
import bank.api.OperationStatus;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

public final class BankSimulation {
    private final SimulationConfig config;

    public BankSimulation(SimulationConfig config) {
        this.config = config;
    }

    public SimulationResult run(Bank bank)
            throws InterruptedException, ExecutionException, TimeoutException {
        List<Long> ids = List.copyOf(bank.balances().keySet());
        if (ids.size() < 2) {
            throw new IllegalArgumentException("Нужно хотя бы два счёта");
        }

        int workers = Math.min(config.threads(), config.attempts());
        var ready = new CountDownLatch(workers);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(workers);
        var completed = new ExecutorCompletionService<Map<OperationStatus, Integer>>(pool);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(config.timeoutSeconds());
        try {
            int base = config.attempts() / workers;
            int extra = config.attempts() % workers;
            for (int i = 0; i < workers; i++) {
                int count = base + (i < extra ? 1 : 0);
                completed.submit(new TransferTask(bank, ids, count, config.maxAmount(), ready, start));
            }
            if (!ready.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                throw new TimeoutException("Потоки не успели подготовиться");
            }
            long started = System.nanoTime();
            start.countDown();
            var totals = new EnumMap<OperationStatus, Integer>(OperationStatus.class);
            for (int i = 0; i < workers; i++) {
                var future = completed.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (future == null) {
                    throw new TimeoutException("Превышено время симуляции");
                }
                future.get().forEach((status, count) -> totals.merge(status, count, Integer::sum));
            }
            long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            return new SimulationResult(workers, totals, millis);
        } finally {
            pool.shutdownNow();
        }
    }
}
