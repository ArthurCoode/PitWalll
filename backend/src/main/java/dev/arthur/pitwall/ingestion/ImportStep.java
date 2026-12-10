package dev.arthur.pitwall.ingestion;

/**
 * Etapas do import, na ordem em que rodam. O nome é gravado em {@code import_jobs.endpoint}.
 *
 * <p>Etapas leves trazem a sessão inteira numa requisição. As com janela ({@code windowed}) são as
 * volumosas e são buscadas em fatias de tempo; o progresso é salvo ao fim de cada fatia.
 */
public enum ImportStep {

	DRIVERS(false),
	LAPS(false),
	STINTS(false),
	PIT(false),
	RACE_CONTROL(false),
	WEATHER(false),
	POSITION(false),
	INTERVALS(true),
	LOCATION(true),
	CAR_DATA(true);

	private final boolean windowed;

	ImportStep(boolean windowed) {
		this.windowed = windowed;
	}

	public boolean windowed() {
		return windowed;
	}

}
