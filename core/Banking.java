package bank.core;


import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.*;
import java.util.concurrent.locks.ReentrantLock;

import bank.api.Bank;
import bank.api.OperationStatus;
import bank.api.Transaction;
import bank.api.TransactionJournal;
import bank.api.TransactionType;


public class Banking implements Bank
{
    TransactionJournal journal = null;
    public Banking(TransactionJournal journal)
    {
        this.journal = journal;
    }

    // Логгирование
    // Уточню, что если у нас в операциях участвует только один счет, то он будет записан в fromID, вне зависимости от операции
    void journalLog(TransactionType type, Long fromID, Long toID, Long amount, OperationStatus status, String message) throws LogException
    {
        if (this.journal == null) {throw new LogException("Журнал отсутствует. Логирование невозможно.");}
        Transaction t = new Transaction(type, fromID, toID, amount, status, message);
        journal.append(t);
    }
    
    // Кастомная ошибка, которая показывает отсутствие средств на балансе
    public class BankException extends RuntimeException
    {
        public BankException(String message)
        {
            super(message);
        }
    }

    // Кастомная ошибка, которая показывает невозможность логирования в журнал
    public class LogException extends RuntimeException
    {
        public LogException(String message)
        {
            super(message);
        }
    }

    private final AtomicLong AccountID = new AtomicLong(0);
    private ConcurrentHashMap<Long, Account> balances = new ConcurrentHashMap<>();

    // Класс счета
    private class Account
    {
        // Кастомная ошибка, которая показывает отсутствие средств на балансе
        public class InsufficientFundsException extends IOException
        {
            public InsufficientFundsException(String message)
            {
                super(message);
            }
        }

        // Функции обработки замка
        public void lock() {this.lock.lock();}
        public void unlock() {this.lock.unlock();}

        private long id;
        private volatile long balance;
        private volatile boolean available;
        private final ReentrantLock lock = new ReentrantLock();

        public Account(long id, long balance, boolean available) 
        { 
            this.id = id;
            this.balance = balance;
            this.available = available;
        }

        // Геттеры
        public long getId() {return this.id;}
        public long getBalance() {return this.balance;}
        public boolean isAvailable() {return this.available;}
        
        // Сеттеры
        public void setAvailable() {this.available = true;}
        public void setNotAvailable() {this.available = false;}

        // Простые функции выполняемые в рамках одного счёта
        public void deposit(long amount) throws ArithmeticException
        {
            this.lock();
            try 
            {
                if (this.balance > Long.MAX_VALUE - amount) {throw new ArithmeticException("Переполнение баланса. Операция должна быть отменена!");}
                this.balance += amount;
            }
            finally
            {
                this.unlock();
            } 
        }


        public void withdraw(long amount) throws InsufficientFundsException
        {
            this.lock();
            try 
            {
                if (this.balance < amount) {throw new InsufficientFundsException("Недостаточно средств на балансе!");}
                this.balance -= amount;
            }
            finally
            {
                this.unlock();
            } 
        }

        //　Функции взаимодействия между счетами
        public void deposit(long amount, String message) throws ArithmeticException
        {
            if (this.balance > Long.MAX_VALUE - amount) {throw new ArithmeticException("Переполнение баланса. Операция должна быть отменена!");}
            this.balance += amount;
        }

        public void withdraw(long amount, String message) throws InsufficientFundsException
        {
            // 
            if (this.balance < amount) {throw new InsufficientFundsException("Недостаточно средств на балансе!");}
            this.balance -= amount;
        }
    }

    // Создание аккаунта
    public void createAccount(long id, long balance) throws BankException
    {
        if (balance < 0) {throw new BankException("Неправильное значение баланса! Обязано быть неотрицательным!");}
        if (id < 0) {throw new BankException("Неправильное значение ID! Обязано быть неотрицательным!");}
        
        Account newAcc = new Account(id, balance, true);
        if (balances.putIfAbsent(id, newAcc) != null) {throw new BankException("Попытка создать уже существующий аккаунт!");}

        //　Важно, в интерфейсах, на которые мы изначально ориентировались нет статусов для CREATE ACCOUNT
        journalLog(TransactionType.CREATE_ACCOUNT, id, null, balance, null, null);
    }

    // Пополнение счёта
    public OperationStatus deposit(long accountId, long amount) 
    {
        OperationStatus status = null;
        if (amount <= 0) 
        {
            status = OperationStatus.INVALID_AMOUNT;
            journalLog(TransactionType.DEPOSIT, accountId, null, amount, status, null);
            return status;
        }

        Account item = balances.get(accountId);
        if (item == null || !item.isAvailable()) 
        {    
            status = OperationStatus.ACCOUNT_NOT_FOUND;
            journalLog(TransactionType.DEPOSIT, accountId, null, amount, status, null);
            return status;
        }
        try
        {

            item.deposit(amount);
            status = OperationStatus.SUCCESS;
        }
        catch (ArithmeticException e) {status =  OperationStatus.BALANCE_OVERFLOW;}
        
        journalLog(TransactionType.DEPOSIT, accountId, null, amount, status, null);
        return status;

    }

    // Снятие денег со счёта
    public OperationStatus withdraw(long accountId, long amount) 
    {
        OperationStatus status = null;
        if (amount <= 0) 
        {
            status =  OperationStatus.INVALID_AMOUNT;
            journalLog(TransactionType.WITHDRAW, accountId, null, amount, status, null);
            return status;
        }
        Account item = balances.get(accountId);
        if (item == null || !item.isAvailable()) 
        {
            status = OperationStatus.ACCOUNT_NOT_FOUND;
            journalLog(TransactionType.WITHDRAW, accountId, null, amount, status, null);
            return status;
        }
        try
        {
            item.withdraw(amount);
            status = OperationStatus.SUCCESS;
        }
        catch (Account.InsufficientFundsException e) {status = OperationStatus.INSUFFICIENT_FUNDS;}
        
        journalLog(TransactionType.WITHDRAW, accountId, null, amount, status, null);
        return status;
    }

    // Перевод денег с счёта на счёт
    public OperationStatus transfer(long fromId, long toId, long amount, String message) 
    {
        OperationStatus status = null;
        if (amount <= 0) 
        {
                status = OperationStatus.INVALID_AMOUNT;
                journalLog(TransactionType.TRANSFER, fromId, toId, amount, status, message);
                return status;
        }
        if (fromId == toId) 
        {
            status = OperationStatus.SAME_ACCOUNT;
            journalLog(TransactionType.TRANSFER, fromId, toId, amount, status, message);
            return status;
        }
        if (message == null || message.isBlank()) {message = "Перевод средств";}

        Account from = balances.get(fromId);
        Account to = balances.get(toId);

        if (from == null || !from.isAvailable() || to == null || !to.isAvailable()) 
        {
            status = OperationStatus.ACCOUNT_NOT_FOUND;
            journalLog(TransactionType.TRANSFER, fromId, toId, amount, status, message);
            return status;
        }


        // Сделали для захвата локов в порядке возрастания, помогает избежать ситуации Deadlockа при одновременном запросе
        Account first = (fromId < toId)? from : to;
        Account second = (fromId < toId)? to : from;

        
        first.lock();
        try 
        {
            second.lock();
            try
            {
                from.withdraw(amount, message);
                try
                {
                    to.deposit(amount, message);
                    status = OperationStatus.SUCCESS;
                }
                //  Попали в ситуацию, когда не удалось зачислить другому - поэтому возвращаем деньги
                catch (ArithmeticException e)
                {
                    from.deposit(amount, "Возврат средств.");
                    status = OperationStatus.BALANCE_OVERFLOW;
                }
            }
             // Ситуация, если изначально на счету недостаточно средств
            catch (Account.InsufficientFundsException e)
            {
                status = OperationStatus.INSUFFICIENT_FUNDS;
            }
            
            finally {second.unlock();}
        }
        finally {first.unlock();}

        journalLog(TransactionType.TRANSFER, fromId, toId, amount, status, message);
        return status;
    }


    public Map<Long, Long> balances() 
    {
        Map<Long, Long> outputBalances = new HashMap<Long, Long>();
        for (Map.Entry<Long, Account> item : balances.entrySet())
        {
            long id = item.getKey();
            Account account = item.getValue();
            account.lock();
            try
            {
                long balance = account.getBalance();
                outputBalances.put(id, balance);
            }
            finally
            {
                account.unlock();
            }
        }
        return outputBalances;
    }
}
