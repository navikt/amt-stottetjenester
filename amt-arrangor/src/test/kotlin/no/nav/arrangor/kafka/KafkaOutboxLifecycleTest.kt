package no.nav.arrangor.kafka

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.arrangor.kafka.config.KafkaOutboxProcessorConfig
import no.nav.common.kafka.producer.KafkaProducerClient
import no.nav.common.kafka.producer.feilhandtering.KafkaProducerRecordProcessor
import no.nav.common.kafka.producer.feilhandtering.util.KafkaProducerRecordProcessorBuilder
import no.nav.common.kafka.producer.util.KafkaProducerClientBuilder
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.util.Properties

class KafkaOutboxLifecycleTest {
    private val processor = mockk<KafkaProducerRecordProcessor>(relaxUnitFun = true)
    private val lifecycle = KafkaOutboxLifecycle(processor)

    @Test
    fun `bruker bekreftet lukking ved stopp`() {
        // Arrange
        val runningBeforeStart = lifecycle.isRunning

        // Act
        lifecycle.start()
        lifecycle.stop()

        // Assert
        runningBeforeStart shouldBe false
        lifecycle.isRunning shouldBe false
        verifyOrder {
            processor.start()
            processor.closeAndAwait()
        }
    }

    @Test
    fun `setter status til stoppet selv om lukking feiler`() {
        // Arrange
        val failure = IllegalStateException("Simulert lukkefeil")
        every { processor.closeAndAwait() } throws failure
        lifecycle.start()

        // Act
        val thrown = shouldThrow<IllegalStateException> { lifecycle.stop() }

        // Assert
        thrown shouldBe failure
        lifecycle.isRunning shouldBe false
    }

    @Test
    fun `prosessoren lukker produsenten én gang ved gjentatt lukking`() {
        // Arrange
        val producer = mockk<KafkaProducerClient<ByteArray, ByteArray>>(relaxUnitFun = true)
        withMockedProducerBuilder(producer) {
            val processor = KafkaOutboxProcessorConfig().kafkaProducerRecordProcessor(
                producerRepository = mockk(),
                kafkaOutboxProducerProperties = Properties(),
                meterRegistry = SimpleMeterRegistry(),
                kafkaProducerLeaderElectionClient = { false },
                metricsService = mockk(),
            )

            // Act
            processor.start()
            processor.closeAndAwait()
            processor.closeAndAwait()

            // Assert
            verify(exactly = 1) { producer.close() }
        }
    }

    @Test
    fun `lukker produsenten når opprettelse av prosessoren feiler`() {
        // Arrange
        val producer = mockk<KafkaProducerClient<ByteArray, ByteArray>>(relaxUnitFun = true)
        val failure = IllegalStateException("Simulert oppstartsfeil")

        withMockedProducerBuilder(producer) {
            mockkStatic(KafkaProducerRecordProcessorBuilder::class) {
                every { KafkaProducerRecordProcessorBuilder.builder() } throws failure

                // Act
                val thrown = shouldThrow<IllegalStateException> {
                    KafkaOutboxProcessorConfig().kafkaProducerRecordProcessor(
                        producerRepository = mockk(),
                        kafkaOutboxProducerProperties = Properties(),
                        meterRegistry = SimpleMeterRegistry(),
                        kafkaProducerLeaderElectionClient = { false },
                        metricsService = mockk(),
                    )
                }

                // Assert
                thrown shouldBe failure
                verify(exactly = 1) { producer.close() }
            }
        }
    }

    @Test
    fun `beholder oppstartsfeilen når lukking av produsenten også feiler`() {
        // Arrange
        val startupFailure = IllegalStateException("Simulert oppstartsfeil")
        val closeFailure = IllegalStateException("Simulert lukkefeil")
        val producer = mockk<KafkaProducerClient<ByteArray, ByteArray>>()
        every { producer.close() } throws closeFailure

        withMockedProducerBuilder(producer) {
            mockkStatic(KafkaProducerRecordProcessorBuilder::class) {
                every { KafkaProducerRecordProcessorBuilder.builder() } throws startupFailure

                // Act
                val thrown = shouldThrow<IllegalStateException> {
                    KafkaOutboxProcessorConfig().kafkaProducerRecordProcessor(
                        producerRepository = mockk(),
                        kafkaOutboxProducerProperties = Properties(),
                        meterRegistry = SimpleMeterRegistry(),
                        kafkaProducerLeaderElectionClient = { false },
                        metricsService = mockk(),
                    )
                }

                // Assert
                assertSame(startupFailure, thrown)
                thrown.suppressed.toList() shouldBe listOf(closeFailure)
                verify(exactly = 1) { producer.close() }
            }
        }
    }

    private fun withMockedProducerBuilder(
        producer: KafkaProducerClient<ByteArray, ByteArray>,
        block: () -> Unit,
    ) {
        val builder = mockk<KafkaProducerClientBuilder<ByteArray, ByteArray>>()
        every { builder.withProperties(any()) } returns builder
        every { builder.withMetrics(any()) } returns builder
        every { builder.withShutdownHookEnabled(false) } returns builder
        every { builder.build() } returns producer
        mockkStatic(KafkaProducerClientBuilder::class) {
            every { KafkaProducerClientBuilder.builder<ByteArray, ByteArray>() } returns builder
            block()
            verifyOrder {
                builder.withShutdownHookEnabled(false)
                builder.build()
            }
        }
    }
}
