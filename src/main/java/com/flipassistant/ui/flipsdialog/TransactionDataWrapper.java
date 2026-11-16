package com.flipassistant.ui.flipsdialog;

import com.flipassistant.model.AckedTransaction;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The transactions shown in the transactions tab, newest first, with paging and filtering by item and account. */
public class TransactionDataWrapper {

    private final List<AckedTransaction> data;

    public TransactionDataWrapper(List<AckedTransaction> transactions) {
        List<AckedTransaction> sorted = new ArrayList<>(transactions);
        sorted.sort(Comparator.comparingInt(AckedTransaction::getTime).reversed());
        this.data = sorted;
    }

    public List<AckedTransaction> getPage(Set<Integer> filteredItems, Integer selectedAccount, int page, int pageSize) {
        return stream(filteredItems, selectedAccount)
                .skip((long) pageSize * (page - 1))
                .limit(pageSize)
                .collect(Collectors.toList());
    }

    public int totalRecords(Set<Integer> filteredItems, Integer selectedAccount) {
        return (int) stream(filteredItems, selectedAccount).count();
    }

    public Stream<AckedTransaction> stream(Set<Integer> filteredItems, Integer selectedAccount) {
        return data.stream()
                .filter(t -> (filteredItems.isEmpty() || filteredItems.contains(t.getItemId()))
                        && (selectedAccount == null || selectedAccount.equals(t.getAccountId())));
    }
}
