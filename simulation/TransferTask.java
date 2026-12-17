package bank.simulation;

import bank.api.Bank;
import bank.api.OperationStatus;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;

record TransferTask(Bank bank, List<Long> ids, int attempts, long maxAmount,
                    CountDownLatch ready, CountDownLatch start)
        implements Callable<Map<OperationStatus, Integer>> {

    @Override
    public Map<OperationStatus, Integer> call() throws InterruptedException {
        var counts = new EnumMap<OperationStatus, Integer>(OperationStatus.class);
        var random = ThreadLocalRandom.current();
        ready.countDown();
        start.await();
        for (int i = 0; i < attempts; i++) {
            if (Thread.interrupted()) {
                throw new InterruptedException();
            }
            int from = random.nextInt(ids.size());
            // Равномерно выбираем один из оставшихся счетов.
            int to = random.nextInt(ids.size() - 1);
            if (to >= from) {
                to++;
            }
            long amount = random.nextLong(maxAmount) + 1;
            var status = bank.transfer(ids.get(from), ids.get(to), amount, "Симуляция");
            counts.merge(status, 1, Integer::sum);
        }
        return counts;
    }
}
