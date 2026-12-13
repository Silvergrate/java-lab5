package ua.kpi.comsys.polyglot;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import ua.kpi.comsys.polyglot.java.ConversionRequest;
import ua.kpi.comsys.polyglot.java.JavaRateRepository;
import ua.kpi.comsys.polyglot.java.RateFeePolicy;
import ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor;
import ua.kpi.comsys.polyglot.kotlin.RateRepositoryExtensionsKt;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CurrencyRiskInteropTest {
    private static final List<ConversionRequest> REQUEST_WITHOUT_RATE =
            List.of(new ConversionRequest("USD", "JPY", BigDecimal.TEN));

    @Test
    void convertsKnownAndMissingRatesInInputOrder() throws Exception {
        List<ConversionRequest> requests = List.of(
                new ConversionRequest("USD", "EUR", BigDecimal.valueOf(100)),
                new ConversionRequest("USD", "JPY", BigDecimal.valueOf(50)));

        try (var processor = new CurrencyRiskProcessor(new JavaRateRepository())) {
            assertEquals(
                    List.of(new BigDecimal("92.9200"), new BigDecimal("50.50")),
                    processor.convertBatchAsync(requests).get(5, SECONDS));
        }
    }

    @Test
    void callsTheInstanceOverloadsFromJava() throws Exception {
        var repository = new TierRecordingRepository();
        var fallback = new BigDecimal("2");

        try (var processor = new CurrencyRiskProcessor(repository)) {
            assertEquals(List.of(new BigDecimal("10.10")),
                    processor.convertBatchAsync(REQUEST_WITHOUT_RATE).get(5, SECONDS));
            assertEquals("STANDARD", repository.lastTier.get());

            assertEquals(List.of(new BigDecimal("20.20")),
                    processor.convertBatchAsync(REQUEST_WITHOUT_RATE, fallback).get(5, SECONDS));
            assertEquals("STANDARD", repository.lastTier.get());

            assertEquals(List.of(new BigDecimal("20.20")),
                    processor.convertBatchAsync(REQUEST_WITHOUT_RATE, fallback, "VIP").get(5, SECONDS));
            assertEquals("VIP", repository.lastTier.get());
        }
    }

    @Test
    void callsStaticOverloadsDirectlyWithoutACompanionInstance() throws Exception {
        var repository = new TierRecordingRepository();
        var fallback = new BigDecimal("2");

        assertEquals(List.of(new BigDecimal("10.10")),
                CurrencyRiskProcessor.convertBatchAsync(repository, REQUEST_WITHOUT_RATE).get(5, SECONDS));
        assertEquals("STANDARD", repository.lastTier.get());

        assertEquals(List.of(new BigDecimal("20.20")),
                CurrencyRiskProcessor.convertBatchAsync(repository, REQUEST_WITHOUT_RATE, fallback)
                        .get(5, SECONDS));
        assertEquals("STANDARD", repository.lastTier.get());

        assertEquals(List.of(new BigDecimal("20.20")),
                CurrencyRiskProcessor.convertBatchAsync(repository, REQUEST_WITHOUT_RATE, fallback, "VIP")
                        .get(5, SECONDS));
        assertEquals("VIP", repository.lastTier.get());
    }

    @Test
    void runsEveryLookupInParallelOnAVirtualThread() throws Exception {
        List<ConversionRequest> requests = List.of(
                new ConversionRequest("USD", "EUR", BigDecimal.ONE),
                new ConversionRequest("USD", "JPY", BigDecimal.valueOf(2)),
                new ConversionRequest("USD", "UAH", BigDecimal.TEN));
        var started = new CountDownLatch(requests.size());
        var release = new CountDownLatch(1);
        var repository = new JavaRateRepository() {
            @Override
            public BigDecimal findExchangeRate(String from, String to) {
                assertTrue(Thread.currentThread().isVirtual());
                started.countDown();
                try {
                    assertTrue(release.await(10, SECONDS), "Test did not release the rate lookups");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Rate lookup interrupted", exception);
                }
                return BigDecimal.ONE;
            }
        };

        try (var processor = new CurrencyRiskProcessor(repository)) {
            var result = processor.convertBatchAsync(requests);
            try {
                assertTrue(started.await(5, SECONDS), "All lookup tasks should start before any can finish");
                assertFalse(result.isDone(), "The future should remain pending while lookups are blocked");
            } finally {
                release.countDown();
            }
            assertEquals(
                    List.of(new BigDecimal("1.01"), new BigDecimal("2.02"), new BigDecimal("10.10")),
                    result.get(5, SECONDS));
        }
    }

    @Test
    void rejectsInvalidFacadeArgumentsSynchronously() {
        var repository = new JavaRateRepository();
        try (var processor = new CurrencyRiskProcessor(repository)) {
            assertThrows(IllegalArgumentException.class,
                    () -> processor.convertBatchAsync(REQUEST_WITHOUT_RATE, BigDecimal.ZERO));
            assertThrows(IllegalArgumentException.class,
                    () -> processor.convertBatchAsync(REQUEST_WITHOUT_RATE, BigDecimal.ONE, " "));
        }
        assertThrows(IllegalArgumentException.class,
                () -> CurrencyRiskProcessor.convertBatchAsync(
                        repository, REQUEST_WITHOUT_RATE, BigDecimal.ONE.negate()));
    }

    @Test
    void exposesTheKotlinExtensionAsAJavaStaticMethod() {
        assertEquals("[PROVIDER: FX-RISK-25]",
                RateRepositoryExtensionsKt.formatProviderHeader(new JavaRateRepository()));
    }

    @Test
    void keepsJavaRecordAndFeePolicyContracts() {
        assertThrows(IllegalArgumentException.class, () -> new ConversionRequest("USD", "EUR", null));
        assertThrows(IllegalArgumentException.class,
                () -> new ConversionRequest("USD", "EUR", BigDecimal.ZERO));
        assertThrows(NullPointerException.class,
                () -> new ConversionRequest(null, "EUR", BigDecimal.ONE));

        var repository = new JavaRateRepository();
        assertEquals(new RateFeePolicy(new BigDecimal("0.01"), false), repository.getFeePolicy("STANDARD"));
        assertEquals(new RateFeePolicy(new BigDecimal("0.01"), true), repository.getFeePolicy("vIp"));
    }

    private static final class TierRecordingRepository extends JavaRateRepository {
        private final AtomicReference<String> lastTier = new AtomicReference<>();

        @Override
        public @Nullable BigDecimal findExchangeRate(String from, String to) {
            return null;
        }

        @Override
        public RateFeePolicy getFeePolicy(String clientTier) {
            lastTier.set(clientTier);
            return super.getFeePolicy(clientTier);
        }
    }
}
