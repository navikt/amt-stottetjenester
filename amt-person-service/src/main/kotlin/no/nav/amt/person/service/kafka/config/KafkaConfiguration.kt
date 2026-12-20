package no.nav.amt.person.service.kafka.config

import io.micrometer.core.instrument.MeterRegistry
import net.javacrumbs.shedlock.core.LockProvider
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider
import no.nav.common.job.leader_election.LeaderElectionClient
import no.nav.common.job.leader_election.ShedLockLeaderElectionClient
import no.nav.common.kafka.consumer.KafkaConsumerClient
import no.nav.common.kafka.consumer.feilhandtering.KafkaConsumerRecordProcessor
import no.nav.common.kafka.consumer.feilhandtering.util.KafkaConsumerRecordProcessorBuilder
import no.nav.common.kafka.consumer.util.KafkaConsumerClientBuilder
import no.nav.common.kafka.producer.feilhandtering.KafkaProducerRecordProcessor
import no.nav.common.kafka.producer.feilhandtering.KafkaProducerRecordStorage
import no.nav.common.kafka.producer.feilhandtering.publisher.BatchedKafkaProducerRecordPublisher
import no.nav.common.kafka.producer.feilhandtering.util.KafkaProducerRecordProcessorBuilder
import no.nav.common.kafka.producer.util.KafkaProducerClientBuilder
import no.nav.common.kafka.spring.PostgresJdbcTemplateConsumerRepository
import no.nav.common.kafka.spring.PostgresJdbcTemplateProducerRepository
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.serialization.ByteArraySerializer
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.core.JdbcTemplate
import java.util.Properties

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("kafka.enabled", havingValue = "true", matchIfMissing = true)
class KafkaConfiguration {
    @Bean(destroyMethod = "close")
    fun kafkaConsumerClient(
        kafkaProperties: KafkaProperties,
        topicConfigs: List<KafkaConsumerClientBuilder.TopicConfig<*, *>>,
    ): KafkaConsumerClient = KafkaConsumerClientBuilder
        .builder()
        .withProperties(kafkaProperties.consumer())
        .withTopicConfigs(topicConfigs)
        .withShutdownHookEnabled(false)
        .build()

    @Bean(destroyMethod = "close")
    fun kafkaConsumerRecordProcessor(
        topicConfigs: List<KafkaConsumerClientBuilder.TopicConfig<*, *>>,
        consumerRepository: PostgresJdbcTemplateConsumerRepository,
        jdbcTemplate: JdbcTemplate,
        meterRegistry: MeterRegistry,
    ): KafkaConsumerRecordProcessor = KafkaConsumerRecordProcessorBuilder
        .builder()
        .withLockProvider(JdbcTemplateLockProvider(jdbcTemplate))
        .withKafkaConsumerRepository(consumerRepository)
        .withTopicConfigs(topicConfigs)
        .withMetrics(meterRegistry)
        .withShutdownHookEnabled(false)
        .build()

    @Bean(destroyMethod = "close")
    fun kafkaProducerLeaderElectionClient(lockProvider: LockProvider) = ShedLockLeaderElectionClient(lockProvider)

    @Bean(destroyMethod = "closeAndAwait")
    fun kafkaProducerRecordProcessor(
        producerRepository: PostgresJdbcTemplateProducerRepository,
        kafkaProperties: KafkaProperties,
        meterRegistry: MeterRegistry,
        @Qualifier("kafkaProducerLeaderElectionClient")
        kafkaProducerLeaderElectionClient: LeaderElectionClient,
        kafkaTopicProperties: KafkaTopicProperties,
    ): KafkaProducerRecordProcessor {
        val properties = Properties().apply {
            putAll(kafkaProperties.producer())
            put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer::class.java)
            put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer::class.java)
        }

        val producer = KafkaProducerClientBuilder
            .builder<ByteArray, ByteArray>()
            .withProperties(properties)
            .withMetrics(meterRegistry)
            .withShutdownHookEnabled(false)
            .build()

        return try {
            KafkaProducerRecordProcessorBuilder
                .builder()
                .withProducerRepository(producerRepository)
                .withRecordPublisher(BatchedKafkaProducerRecordPublisher(producer))
                .withLeaderElectionClient(kafkaProducerLeaderElectionClient)
                .withTopicWhitelist(
                    listOf(
                        kafkaTopicProperties.amtNavBrukerTopic,
                        kafkaTopicProperties.amtArrangorAnsattPersonaliaTopic,
                        kafkaTopicProperties.amtNavAnsattPersonaliaTopic,
                        kafkaTopicProperties.amtNavEnhetTopic,
                    ),
                ).withRecordsBatchSize(100)
                .withShutdownHookEnabled(false)
                .build()
        } catch (failure: Throwable) {
            try {
                producer.close()
            } catch (closeFailure: Throwable) {
                failure.addSuppressed(closeFailure)
            }
            throw failure
        }
    }
}

@Configuration(proxyBeanMethods = false)
class KafkaOutboxStorageConfiguration {
    @Bean
    fun kafkaProducerRepository(jdbcTemplate: JdbcTemplate) = PostgresJdbcTemplateProducerRepository(jdbcTemplate)

    @Bean
    fun kafkaProducerRecordStorage(producerRepository: PostgresJdbcTemplateProducerRepository) =
        KafkaProducerRecordStorage(producerRepository)
}
