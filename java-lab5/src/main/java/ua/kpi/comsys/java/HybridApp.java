package ua.kpi.comsys.java;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import ua.kpi.comsys.polyglot.java.ConversionRequest;
import ua.kpi.comsys.polyglot.java.JavaRateRepository;
import ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor;
import ua.kpi.comsys.polyglot.kotlin.RateRepositoryExtensionsKt;

public final class HybridApp {
    private HybridApp() {
    }

    public static void main(String[] args) {
        System.out.println("=== Java 25 - Kotlin Polyglot Interop Application ===");

        var repository = new JavaRateRepository();
        String header = RateRepositoryExtensionsKt.formatProviderHeader(repository);
        System.out.println("Extension Result: " + header);

        List<ConversionRequest> requests = List.of(
                new ConversionRequest("USD", "EUR", new BigDecimal("100")),
                new ConversionRequest("USD", "JPY", new BigDecimal("50")));
        try (var service = new CurrencyRiskProcessor(repository)) {
            CompletableFuture<List<BigDecimal>> pending = service.convertBatchAsync(requests);
            System.out.println("Processed result: " + pending.join());
        }
    }
}
