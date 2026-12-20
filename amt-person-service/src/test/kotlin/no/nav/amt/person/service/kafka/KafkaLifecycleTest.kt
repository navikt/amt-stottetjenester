package no.nav.amt.person.service.kafka

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.amt.person.service.kafka.config.KafkaConfiguration
import no.nav.amt.person.service.kafka.config.KafkaProperties
import no.nav.common.kafka.consumer.KafkaConsumerClient
import no.nav.common.kafka.consumer.feilhandtering.KafkaConsumerRecordProcessor
import no.nav.common.kafka.producer.KafkaProducerClient
import no.nav.common.kafka.producer.feilhandtering.KafkaProducerRecordProcessor
import no.nav.common.kafka.producer.feilhandtering.util.KafkaProducerRecordProcessorBuilder
import no.nav.common.kafka.producer.util.KafkaProducerClientBuilder
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import java.util.Properties
import java.util.function.Supplier

class KafkaLifecycleTest {
    private val consumerClient = mockk<KafkaConsumerClient>(relaxUnitFun = true)
    private val consumerRecordProcessor = mockk<KafkaConsumerRecordProcessor>(relaxUnitFun = true)
    private val producerRecordProcessor = mockk<KafkaProducerRecordProcessor>(relaxUnitFun = true)
    private val database = mockk<AutoCloseable>(relaxUnitFun = true)
    private val lifecycle = spyk(
        KafkaLifecycle(
            client = consumerClient,
            consumerRecordProcessor = consumerRecordProcessor,
            producerRecordProcessor = producerRecordProcessor,
        ),
    )

    @Test
    fun `starter og stopper Kafka-klienter og record-processorer i kontrollert rekkefølge`() {
        // Arrange
        val runningBeforeStart = lifecycle.isRunning

        // Act
        lifecycle.start()
        val runningAfterStart = lifecycle.isRunning
        lifecycle.stop()

        // Assert
        runningBeforeStart shouldBe false
        runningAfterStart shouldBe true
        lifecycle.isRunning shouldBe false
        verifyOrder {
            consumerClient.start()
            consumerRecordProcessor.start()
            producerRecordProcessor.start()
            consumerClient.close()
            consumerRecordProcessor.close()
            producerRecordProcessor.closeAndAwait()
        }
    }

    @Test
    fun `stopper alle Kafka-komponenter selv om flere stoppkall feiler`() {
        // Arrange
        val producerFailure = IllegalStateException("Simulert producer-lukkefeil")
        val recordProcessorFailure = IllegalStateException("Simulert record-processor-lukkefeil")
        val consumerFailure = IllegalStateException("Simulert consumer-lukkefeil")
        val callback = mockk<Runnable>(relaxUnitFun = true)
        every { producerRecordProcessor.closeAndAwait() } throws producerFailure
        every { consumerRecordProcessor.close() } throws recordProcessorFailure
        every { consumerClient.close() } throws consumerFailure
        lifecycle.start()

        // Act
        val thrown = shouldThrow<IllegalStateException> { lifecycle.stop(callback) }

        // Assert
        thrown shouldBe consumerFailure
        lifecycle.isRunning shouldBe false
        consumerFailure.suppressed.toList() shouldBe listOf(recordProcessorFailure, producerFailure)
        verifyOrder {
            consumerClient.close()
            consumerRecordProcessor.close()
            producerRecordProcessor.closeAndAwait()
            callback.run()
        }
    }

    @Test
    fun `beholder samme exception uten self-suppression og stopper alle komponentene`() {
        // Arrange
        val failure = IllegalStateException("Simulert felles stoppfeil")
        every { producerRecordProcessor.closeAndAwait() } throws failure
        every { consumerRecordProcessor.close() } throws failure
        every { consumerClient.close() } throws failure
        lifecycle.start()

        // Act
        val thrown = shouldThrow<IllegalStateException> { lifecycle.stop() }

        // Assert
        thrown shouldBe failure
        lifecycle.isRunning shouldBe false
        failure.suppressed.toList() shouldBe emptyList()
        verifyOrder {
            consumerClient.close()
            consumerRecordProcessor.close()
            producerRecordProcessor.closeAndAwait()
        }
    }

    @Test
    fun `Spring lukker Kafka-komponenter som aldri ble startet`() {
        // Arrange
        val context = context(autoStartup = false)

        // Act
        val runningBeforeClose = context.use { lifecycle.isRunning }

        // Assert
        runningBeforeClose shouldBe false
        verify(exactly = 0) { consumerClient.start() }
        verify(exactly = 0) { consumerRecordProcessor.start() }
        verify(exactly = 0) { producerRecordProcessor.start() }
        verify(exactly = 1) { consumerClient.close() }
        verify(exactly = 1) { consumerRecordProcessor.close() }
        verify(exactly = 1) { producerRecordProcessor.closeAndAwait() }
    }

    @Test
    fun `Spring drenerer consumere før producer og database lukkes`() {
        // Arrange
        val context = context(autoStartup = true)

        // Act
        val runningBeforeClose = context.use { lifecycle.isRunning }

        // Assert
        runningBeforeClose shouldBe true
        verifyOrder {
            consumerClient.start()
            consumerRecordProcessor.start()
            producerRecordProcessor.start()
            consumerClient.close()
            consumerRecordProcessor.close()
            producerRecordProcessor.closeAndAwait()
            database.close()
        }
        lifecycle.isRunning shouldBe false
    }

    @Test
    fun `prosessoren lukker produsenten én gang ved gjentatt lukking`() {
        // Arrange
        val producer = mockk<KafkaProducerClient<ByteArray, ByteArray>>(relaxUnitFun = true)
        val properties = mockk<KafkaProperties> { every { producer() } returns Properties() }
        withMockedProducerBuilder(producer) {
            val processor = KafkaConfiguration().kafkaProducerRecordProcessor(
                producerRepository = mockk(),
                kafkaProperties = properties,
                meterRegistry = SimpleMeterRegistry(),
                kafkaProducerLeaderElectionClient = { false },
                kafkaTopicProperties = mockk(relaxed = true),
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
        val properties = mockk<KafkaProperties> { every { producer() } returns Properties() }
        val failure = IllegalStateException("Simulert oppstartsfeil")

        withMockedProducerBuilder(producer) {
            mockkStatic(KafkaProducerRecordProcessorBuilder::class) {
                every { KafkaProducerRecordProcessorBuilder.builder() } throws failure

                // Act
                val thrown = shouldThrow<IllegalStateException> {
                    KafkaConfiguration().kafkaProducerRecordProcessor(
                        producerRepository = mockk(),
                        kafkaProperties = properties,
                        meterRegistry = SimpleMeterRegistry(),
                        kafkaProducerLeaderElectionClient = { false },
                        kafkaTopicProperties = mockk(relaxed = true),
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
        val properties = mockk<KafkaProperties> { every { producer() } returns Properties() }
        every { producer.close() } throws closeFailure

        withMockedProducerBuilder(producer) {
            mockkStatic(KafkaProducerRecordProcessorBuilder::class) {
                every { KafkaProducerRecordProcessorBuilder.builder() } throws startupFailure

                // Act
                val thrown = shouldThrow<IllegalStateException> {
                    KafkaConfiguration().kafkaProducerRecordProcessor(
                        producerRepository = mockk(),
                        kafkaProperties = properties,
                        meterRegistry = SimpleMeterRegistry(),
                        kafkaProducerLeaderElectionClient = { false },
                        kafkaTopicProperties = mockk(relaxed = true),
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

    private fun context(autoStartup: Boolean): AnnotationConfigApplicationContext {
        every { lifecycle.isAutoStartup } returns autoStartup
        val context = AnnotationConfigApplicationContext()

        fun registerResource(
            name: String,
            resource: Any,
            destroyMethod: String = "close",
        ) {
            context.registerBeanDefinition(
                name,
                RootBeanDefinition(resource.javaClass).apply {
                    instanceSupplier = Supplier { resource }
                    destroyMethodName = destroyMethod
                },
            )
        }
        registerResource("database", database)
        registerResource("kafkaConsumerClient", consumerClient)
        registerResource("kafkaConsumerRecordProcessor", consumerRecordProcessor)
        registerResource("kafkaProducerRecordProcessor", producerRecordProcessor, "closeAndAwait")
        context.registerBean("kafkaLifecycle", KafkaLifecycle::class.java, Supplier { lifecycle })
        context.refresh()
        return context
    }
}
