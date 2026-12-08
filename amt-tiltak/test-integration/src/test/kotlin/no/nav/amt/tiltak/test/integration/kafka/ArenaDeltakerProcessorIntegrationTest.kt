package no.nav.amt.tiltak.test.integration.kafka

import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import no.nav.amt.tiltak.core.domain.tiltak.DeltakerStatus
import no.nav.amt.tiltak.core.domain.tiltak.Kilde
import no.nav.amt.tiltak.core.kafka.ArenaAclIngestor
import no.nav.amt.tiltak.core.port.DeltakerService
import no.nav.amt.tiltak.test.database.DbTestDataUtils
import no.nav.amt.tiltak.test.database.DbUtils.shouldBeEqualTo
import no.nav.amt.tiltak.test.database.data.TestData.BRUKER_1
import no.nav.amt.tiltak.test.database.data.TestData.DELTAKER_1
import no.nav.amt.tiltak.test.database.data.TestData.GJENNOMFORING_1
import no.nav.amt.tiltak.test.database.data.TestData.GJENNOMFORING_KURS
import no.nav.amt.tiltak.test.database.data.TestData.NAV_ENHET_1
import no.nav.amt.tiltak.test.integration.IntegrationTestBase
import no.nav.amt.tiltak.test.integration.mocks.mockNavBruker
import no.nav.amt.tiltak.test.integration.utils.DeltakerMessage
import no.nav.amt.tiltak.test.integration.utils.KafkaMessageCreator
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import java.util.UUID

class ArenaDeltakerProcessorIntegrationTest(
    private val arenaAclIngestor: ArenaAclIngestor,
    private val deltakerService: DeltakerService,
) : IntegrationTestBase() {
    @BeforeEach
    internal fun setUp() {
        DbTestDataUtils.cleanAndInitDatabaseWithTestData(dataSource)
        resetMockServersAndAddDefaultData()
    }

    @Test
    @Disabled
    fun `ingest deltaker - gjennomforing er ingestet`() {
        val mockNavBruker = mockNavBruker(
            BRUKER_1.copy(
                id = UUID.randomUUID(),
                personIdent = (1..Long.MAX_VALUE).random().toString(),
            ),
            NAV_ENHET_1,
        )

        mockAmtPersonHttpServer.addNavBrukerResponse(mockNavBruker)

        val message = DeltakerMessage(gjennomforingId = GJENNOMFORING_1.id, personIdent = mockNavBruker.personident)

        arenaAclIngestor.ingestKafkaRecord(KafkaMessageCreator.opprettAmtTiltakDeltakerMessage(message))

        run {
            val maybeDeltaker = deltakerService.hentDeltaker(message.id)

            maybeDeltaker shouldNotBe null

            val deltaker = maybeDeltaker!!
            deltaker.personIdent shouldBe message.personIdent
            deltaker.gjennomforingId shouldBe message.gjennomforingId
            deltaker.prosentStilling shouldBe message.prosentDeltid
            deltaker.dagerPerUke shouldBe message.dagerPerUke
            deltaker.registrertDato shouldBeEqualTo message.registrertDato
            deltaker.startDato shouldBe message.startDato
            deltaker.sluttDato shouldBe message.sluttDato
            deltaker.status.type shouldBe message.status
            deltaker.status.aarsak shouldBe message.statusAarsak
            deltaker.innsokBegrunnelse shouldBe message.innsokBegrunnelse
            deltaker.erSkjermet shouldBe false
            deltaker.fornavn shouldBe mockNavBruker.fornavn
            deltaker.etternavn shouldBe mockNavBruker.etternavn
            deltaker.kilde shouldBe Kilde.ARENA
        }
    }

    @Test
    @Disabled
    fun `ingest deltaker - gjennomforing er kurs - ingestes uten feil`() {
        val mockNavBruker = mockNavBruker(
            BRUKER_1.copy(
                id = UUID.randomUUID(),
                personIdent = (1..Long.MAX_VALUE).random().toString(),
            ),
            NAV_ENHET_1,
        )

        mockAmtPersonHttpServer.addNavBrukerResponse(mockNavBruker)

        val gjennomforing = GJENNOMFORING_KURS.copy(id = UUID.randomUUID())
        testDataRepository.insertGjennomforing(gjennomforing)
        val message = DeltakerMessage(
            gjennomforingId = gjennomforing.id,
            personIdent = mockNavBruker.personident,
            status = DeltakerStatus.Type.VURDERES,
        )

        arenaAclIngestor.ingestKafkaRecord(KafkaMessageCreator.opprettAmtTiltakDeltakerMessage(message))

        run {
            val maybeDeltaker = deltakerService.hentDeltaker(message.id)

            maybeDeltaker shouldNotBe null

            val deltaker = maybeDeltaker!!
            deltaker.personIdent shouldBe message.personIdent
            deltaker.gjennomforingId shouldBe message.gjennomforingId
            deltaker.prosentStilling shouldBe message.prosentDeltid
            deltaker.dagerPerUke shouldBe message.dagerPerUke
            deltaker.registrertDato shouldBeEqualTo message.registrertDato
            deltaker.startDato shouldBe message.startDato
            deltaker.sluttDato shouldBe message.sluttDato
            deltaker.status.type shouldBe message.status
            deltaker.status.aarsak shouldBe message.statusAarsak
            deltaker.innsokBegrunnelse shouldBe message.innsokBegrunnelse
            deltaker.erSkjermet shouldBe false
            deltaker.fornavn shouldBe mockNavBruker.fornavn
            deltaker.etternavn shouldBe mockNavBruker.etternavn
            deltaker.kilde shouldBe Kilde.ARENA
        }
    }

    @Test
    fun `ingest deltaker - deltaker er skjermet - skal inserte ny deltaker med skjermingsdata`() {
        val mockNavBruker = mockNavBruker(
            BRUKER_1.copy(
                id = UUID.randomUUID(),
                personIdent = (1..Long.MAX_VALUE).random().toString(),
                erSkjermet = true,
            ),
            NAV_ENHET_1,
        )

        mockAmtPersonHttpServer.addNavBrukerResponse(mockNavBruker)

        val message = DeltakerMessage(gjennomforingId = GJENNOMFORING_1.id, personIdent = mockNavBruker.personident)

        arenaAclIngestor.ingestKafkaRecord(KafkaMessageCreator.opprettAmtTiltakDeltakerMessage(message))

        run {
            val maybeDeltaker = deltakerService.hentDeltaker(message.id)

            maybeDeltaker shouldNotBe null

            val deltaker = maybeDeltaker!!
            deltaker.personIdent shouldBe message.personIdent
            deltaker.gjennomforingId shouldBe message.gjennomforingId
            deltaker.erSkjermet shouldBe true
            deltaker.fornavn shouldBe mockNavBruker.fornavn
            deltaker.etternavn shouldBe mockNavBruker.etternavn
        }
    }

    @Test
    @Disabled
    fun `ingest deltaker - status feilregistrert - skal oppdatere deltaker`() {
        val mockNavBruker = mockNavBruker(
            BRUKER_1.copy(
                id = UUID.randomUUID(),
                personIdent = (1..Long.MAX_VALUE).random().toString(),
            ),
            NAV_ENHET_1,
        )

        mockAmtPersonHttpServer.addNavBrukerResponse(mockNavBruker)

        val message = DeltakerMessage(
            gjennomforingId = GJENNOMFORING_1.id,
            personIdent = mockNavBruker.personident,
            status = DeltakerStatus.Type.FEILREGISTRERT,
        )

        arenaAclIngestor.ingestKafkaRecord(KafkaMessageCreator.opprettAmtTiltakDeltakerMessage(message))

        val deltaker = deltakerService.hentDeltaker(message.id)
        deltaker shouldNotBe null
        deltaker?.status?.type shouldBe DeltakerStatus.Type.FEILREGISTRERT
    }

    @Test
    fun `ingest deltaker - DELETE operation - skal slette deltaker`() {
        deltakerService.hentDeltaker(DELTAKER_1.id) shouldNotBe null

        val message =
            DeltakerMessage(id = DELTAKER_1.id, gjennomforingId = DELTAKER_1.gjennomforingId, operation = "DELETED")

        arenaAclIngestor.ingestKafkaRecord(KafkaMessageCreator.opprettAmtTiltakDeltakerMessage(message))

        deltakerService.hentDeltaker(DELTAKER_1.id) shouldBe null
    }

}
