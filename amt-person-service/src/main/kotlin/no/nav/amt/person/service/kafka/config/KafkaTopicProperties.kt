package no.nav.amt.person.service.kafka.config

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

@Component
data class KafkaTopicProperties(
    @Value($$"${SISTE_OPPFOLGINGSPERIODE_TOPIC}")
    val sisteOppfolgingsperiodeTopic: String,
    @Value($$"${SISTE_TILORDNET_VEILEDER_TOPIC}")
    val sisteTilordnetVeilederTopic: String,
    @Value($$"${AKTOR_V2_TOPIC}")
    val aktorV2Topic: String,
    @Value($$"${SKJERMEDE_PERSONER_STATUS_TOPIC}")
    val skjermedePersonerTopic: String,
    @Value($$"${LEESAH_TOPIC}")
    val leesahTopic: String,
    @Value($$"${DELTAKER_V2_TOPIC}")
    val deltakerV2Topic: String,
    @Value($$"${OPPFOLGINGSPERIODE_TOPIC}")
    val oppfolgingsperiodeTopic: String,
    @Value($$"${INNSATSGRUPPE_TOPIC}")
    val innsatsgruppeTopic: String,
    // Producer topics:
    @Value($$"${AMT_NAV_BRUKER_TOPIC}")
    val amtNavBrukerTopic: String,
    @Value($$"${AMT_ARRANGOR_ANSATT_PERSONALIA_TOPIC}")
    val amtArrangorAnsattPersonaliaTopic: String,
    @Value($$"${AMT_NAV_ANSATT_PERSONALIA_TOPIC}")
    val amtNavAnsattPersonaliaTopic: String,
    @Value($$"${AMT_NAV_ENHET_TOPIC}")
    val amtNavEnhetTopic: String,
)
