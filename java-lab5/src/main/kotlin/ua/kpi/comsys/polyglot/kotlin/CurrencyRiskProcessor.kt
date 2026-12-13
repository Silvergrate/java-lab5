package ua.kpi.comsys.polyglot.kotlin

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.runInterruptible
import ua.kpi.comsys.polyglot.java.ConversionRequest
import ua.kpi.comsys.polyglot.java.JavaRateRepository
import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

class CurrencyRiskProcessor(private val repository: JavaRateRepository) : AutoCloseable {
    private val loomDispatcher = Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()
    private val batchJob = SupervisorJob()
    private val batchScope = CoroutineScope(batchJob + loomDispatcher)

    suspend fun processBatchConversions(
        requests: List<ConversionRequest>,
        fallbackRate: BigDecimal,
        clientTier: String = "STANDARD",
    ): List<BigDecimal> = coroutineScope {
        validateArguments(fallbackRate, clientTier)
        check(batchJob.isActive) { "Currency risk processor is closed" }
        val feeMultiplier = BigDecimal.ONE.add(repository.getFeePolicy(clientTier).feePercent())

        requests.map { request ->
            async(loomDispatcher) {
                val rate: BigDecimal = runInterruptible {
                    repository.findExchangeRate(request.sourceCurrency(), request.targetCurrency())
                } ?: fallbackRate

                val baseAmount = request.amount().multiply(rate)
                baseAmount.multiply(feeMultiplier)
            }
        }.awaitAll()
    }

    @JvmOverloads
    @Throws(IllegalArgumentException::class)
    fun convertBatchAsync(
        requests: List<ConversionRequest>,
        fallbackRate: BigDecimal = BigDecimal.ONE,
        clientTier: String = "STANDARD",
    ): CompletableFuture<List<BigDecimal>> {
        validateArguments(fallbackRate, clientTier)
        check(batchJob.isActive) { "Currency risk processor is closed" }
        val batch = java.util.List.copyOf(requests)
        return batchScope.future { processBatchConversions(batch, fallbackRate, clientTier) }
    }

    override fun close() {
        batchJob.cancel()
        loomDispatcher.close()
    }

    companion object {
        @JvmStatic
        @JvmOverloads
        @Throws(IllegalArgumentException::class)
        fun convertBatchAsync(
            repository: JavaRateRepository,
            requests: List<ConversionRequest>,
            fallbackRate: BigDecimal = BigDecimal.ONE,
            clientTier: String = "STANDARD",
        ): CompletableFuture<List<BigDecimal>> {
            val processor = CurrencyRiskProcessor(repository)
            return try {
                processor.convertBatchAsync(requests, fallbackRate, clientTier).also { result ->
                    result.whenComplete { _, _ -> processor.close() }
                }
            } catch (failure: Throwable) {
                processor.close()
                throw failure
            }
        }

        private fun validateArguments(fallbackRate: BigDecimal, clientTier: String) {
            require(fallbackRate.signum() > 0) { "Fallback rate must be positive" }
            require(clientTier.isNotBlank()) { "Client tier is required" }
        }
    }
}
