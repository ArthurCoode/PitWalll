package dev.arthur.pitwall.ingestion.openf1;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Valor de gap da OpenF1 normalizado: segundos, ou número de voltas de atraso ("+1 LAP").
 * No máximo um dos dois campos é preenchido; os dois nulos significam "sem dado".
 */
public record GapValue(BigDecimal seconds, Integer lapsDown) {

	private static final Pattern LAPS = Pattern.compile("^\\+?(\\d+)\\s+LAPS?$", Pattern.CASE_INSENSITIVE);

	public static final GapValue EMPTY = new GapValue(null, null);

	public static GapValue parse(Object raw) {
		return switch (raw) {
			case null -> EMPTY;
			case Number number -> new GapValue(new BigDecimal(number.toString()), null);
			case String text -> parseText(text.trim());
			default -> EMPTY;
		};
	}

	private static GapValue parseText(String text) {
		Matcher laps = LAPS.matcher(text);
		if (laps.matches()) {
			return new GapValue(null, Integer.parseInt(laps.group(1)));
		}
		try {
			return new GapValue(new BigDecimal(text.startsWith("+") ? text.substring(1) : text), null);
		}
		catch (NumberFormatException e) {
			return EMPTY;
		}
	}

}
