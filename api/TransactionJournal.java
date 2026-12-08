package bank.api;
import java.util.*;


public interface TransactionJournal 
{
    void append(Transaction transaction);
    List<Transaction> snapshot();
}