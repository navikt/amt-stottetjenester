import io.kotest.matchers.shouldBe
import no.nav.amt.tiltak.core.domain.tiltak.Gjennomforing
import no.nav.amt.tiltak.kafka.tiltaksgjennomforing_ingestor.GjennomforingStatusConverter
import org.junit.jupiter.api.Test

class GjennomforingStatusConverterTest {

	@Test
	fun `convert() - konverterer avlyst til AVSLUTTET`() {
		GjennomforingStatusConverter.convert("AVLYST") shouldBe Gjennomforing.Status.AVSLUTTET
	}

	@Test
	fun `convert() - konverterer avbrutt til AVSLUTTET`() {
		GjennomforingStatusConverter.convert("AVBRUTT") shouldBe Gjennomforing.Status.AVSLUTTET
	}

	@Test
	fun `convert() - gjennomfores konverteres ikke`() {
		GjennomforingStatusConverter.convert("GJENNOMFORES") shouldBe Gjennomforing.Status.GJENNOMFORES
	}
}
