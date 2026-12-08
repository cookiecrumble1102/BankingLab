package bank.api;
import java.util.*;

public interface Bank 
{
    void createAccount(long accountId, long initialBalance);
    OperationStatus deposit(long accountId, long amount);
    OperationStatus withdraw(long accountId, long amount);
    OperationStatus transfer(long fromId, long toId, long amount, String message);
    Map<Long, Long> balances();
}