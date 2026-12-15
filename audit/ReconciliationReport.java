package bank.audit;
import bank.api.OperationStatus;
import bank.api.Transaction;
import bank.api.TransactionJournal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class ReconciliationReport {

    public record AccountCheck(long accountId, long calculated, long actual) {
        public boolean ok() { return calculated == actual && actual >= 0; }
    }
    //Итоговый отчёт сверки по всем счетам и общей сумме средств в банке
    public record Result(Map<Long, AccountCheck> checks, long sumCalculated, long sumActual) {
        public boolean allAccountsOk() { return checks.values().stream().allMatch(AccountCheck::ok); }
        public boolean sumPreserved()  { return sumCalculated == sumActual; }
        public boolean ok()            { return allAccountsOk() && sumPreserved(); }
    }
    //Пересчитывает балансы по успешным транзакциям из журнала и сравнивает их с фактическими
    public static Result reconcile(TransactionJournal journal,
                                   Map<Long, Long> initialBalances,
                                   Map<Long, Long> finalBalances) {
        Map<Long, Long> calc = new HashMap<>(initialBalances);

        for (Transaction t : journal.snapshot()) {
            if (t.status() != OperationStatus.SUCCESS) continue;
            switch (t.type()) {
                case CREATE_ACCOUNT -> {
                    if (t.fromAccountId() != null) {
                        calc.putIfAbsent(t.fromAccountId(), t.amount());
                    }
                }
                case DEPOSIT  -> add(calc, t.fromAccountId(),  t.amount());
                case WITHDRAW -> add(calc, t.fromAccountId(), -t.amount());
                case TRANSFER -> {
                    add(calc, t.fromAccountId(), -t.amount());
                    add(calc, t.toAccountId(),    t.amount());
                }
            }
        }

        Set<Long> allAccountIds = new HashSet<>(calc.keySet());
        allAccountIds.addAll(finalBalances.keySet());

        Map<Long, AccountCheck> checks = new HashMap<>();
        long sumCalc = 0, sumActual = 0;

        for (long id : allAccountIds) {
            long c = calc.getOrDefault(id, 0L);
            long a = finalBalances.getOrDefault(id, 0L);
            checks.put(id, new AccountCheck(id, c, a));
            sumCalc += c;
            sumActual += a;
        }
        return new Result(checks, sumCalc, sumActual);
    }

    private static void add(Map<Long, Long> m, Long id, long delta) {
        if (id != null) m.merge(id, delta, Long::sum);
    }
}
