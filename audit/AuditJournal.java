package bank.audit;
import bank.api.Transaction;
import bank.api.TransactionJournal;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class AuditJournal implements TransactionJournal {

    private final Queue<Transaction> queue = new ConcurrentLinkedQueue<>();

    @Override
    public void append(Transaction transaction) {
        if (transaction == null) throw new IllegalArgumentException("transaction must not be null");
        queue.add(transaction);
    }

    @Override
    public List<Transaction> snapshot() {
        return List.copyOf(queue);
    }
    //Возвращает все транзакции, в которых указанный счёт был отправителем или получателем.
    public List<Transaction> findByAccount(long accountId) {
        return snapshot().stream()
                .filter(t -> (t.fromAccountId() != null && t.fromAccountId() == accountId)
                          || (t.toAccountId()   != null && t.toAccountId()   == accountId))
                .toList();
    }
}
