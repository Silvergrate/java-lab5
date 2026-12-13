package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;

import org.jspecify.annotations.Nullable;

public class JavaRateRepository {
    public static final String MODULE_CODE = "FX-RISK-25";

    private final Map<CurrencyPair, BigDecimal> rates = Map.of(
            new CurrencyPair("USD", "EUR"), new BigDecimal("0.92"),
            new CurrencyPair("EUR", "USD"), new BigDecimal("1.09"),
            new CurrencyPair("USD", "UAH"), new BigDecimal("41.30"),
            new CurrencyPair("EUR", "UAH"), new BigDecimal("44.90"));

    public @Nullable BigDecimal findExchangeRate(String from, String to) {
        Objects.requireNonNull(from, "Source currency required");
        Objects.requireNonNull(to, "Target currency required");

        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(150, 251));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            var cancelled = new CancellationException("Exchange rate lookup interrupted");
            cancelled.initCause(interrupted);
            throw cancelled;
        }

        return rates.get(new CurrencyPair(from, to));
    }

    public RateFeePolicy getFeePolicy(String clientTier) {
        return new RateFeePolicy(new BigDecimal("0.01"), "VIP".equalsIgnoreCase(clientTier));
    }

    private record CurrencyPair(String from, String to) {
    }
}
