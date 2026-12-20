package no.nav.amt.person.service.kafka.producer

import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.common.kafka.producer.KafkaProducerClient
import no.nav.common.kafka.producer.feilhandtering.StoredProducerRecord
import no.nav.common.kafka.producer.feilhandtering.publisher.QueuedKafkaProducerRecordPublisher
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class KafkaProducerRecordPublisherTest {
    private val producerClient = mockk<KafkaProducerClient<ByteArray, ByteArray>>()
    private val publisher = QueuedKafkaProducerRecordPublisher(producerClient)
    private val record = StoredProducerRecord(
        1L,
        "topic",
        "key".toByteArray(),
        "value".toByteArray(),
        "[]",
    )

    @Nested
    inner class PublishStoredRecords {
        @Test
        fun `bekreftet publisering markerer raden for sletting`() {
            // Arrange
            every { producerClient.sendSync(any()) } returns mockk()

            // Act
            val idsToDelete = publisher.publishStoredRecords(listOf(record))

            // Assert
            idsToDelete shouldContainExactly listOf(record.id)
            verify(exactly = 1) { producerClient.sendSync(any()) }
        }

        @Test
        fun `publiseringsfeil stopper køen slik at neste rad ikke passerer`() {
            // Arrange
            val nextRecord = StoredProducerRecord(2L, record.topic, record.key, "next value".toByteArray(), "[]")
            every { producerClient.sendSync(any()) } throws IllegalStateException("Kafka er utilgjengelig")

            // Act
            val idsToDelete = publisher.publishStoredRecords(listOf(record, nextRecord))

            // Assert
            idsToDelete shouldContainExactly emptyList()
            verify(exactly = 1) { producerClient.sendSync(any()) }
        }
    }
}
