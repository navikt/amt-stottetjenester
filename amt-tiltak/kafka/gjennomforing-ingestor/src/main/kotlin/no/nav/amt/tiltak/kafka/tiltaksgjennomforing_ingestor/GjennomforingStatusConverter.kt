package no.nav.amt.tiltak.kafka.tiltaksgjennomforing_ingestor

import no.nav.amt.tiltak.core.domain.tiltak.Gjennomforing

object GjennomforingStatusConverter {

	private val avsluttendeStatuser = setOf("AVLYST", "AVSLUTTET", "AVBRUTT")
	private val gjennomforesStatuser = setOf("GJENNOMFORES")

	fun convert (status: String) : Gjennomforing.Status {
		return when (status) {
			in avsluttendeStatuser -> Gjennomforing.Status.AVSLUTTET
			in gjennomforesStatuser -> Gjennomforing.Status.GJENNOMFORES
			else -> throw RuntimeException("Ukjent status fra mulighetsrommet: $status")
		}

	}
}
