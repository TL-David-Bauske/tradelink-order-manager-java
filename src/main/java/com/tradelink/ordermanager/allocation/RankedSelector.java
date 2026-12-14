package com.tradelink.ordermanager.allocation;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class RankedSelector<T> {
    @FunctionalInterface
    public interface Qualifier<T> {
        boolean qualifies(T candidate) throws SQLException;
    }

    private final Comparator<T> comparator;
    private final Qualifier<T> qualifier;

    public RankedSelector(Comparator<T> comparator, Qualifier<T> qualifier) {
        this.comparator = comparator;
        this.qualifier = qualifier;
    }

    public Optional<T> select(List<T> candidates) throws SQLException {
        for (T candidate : candidates.stream().sorted(comparator).toList()) {
            if (qualifier.qualifies(candidate)) return Optional.of(candidate);
        }
        return Optional.empty();
    }
}
