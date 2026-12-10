package dev.arthur.pitwall.processing;

/**
 * ID de um registro de Redis Stream ({@code 1731170000000-3}). A ordem é: milissegundos, depois sequência.
 * Comparar como texto erraria ("9-0" > "10-0"), por isso o parse.
 */
record StreamId(long millis, long sequence) implements Comparable<StreamId> {

	static StreamId parse(String value) {
		int dash = value.indexOf('-');
		return new StreamId(Long.parseLong(value.substring(0, dash)), Long.parseLong(value.substring(dash + 1)));
	}

	@Override
	public int compareTo(StreamId other) {
		int byMillis = Long.compare(millis, other.millis);
		return byMillis != 0 ? byMillis : Long.compare(sequence, other.sequence);
	}

	@Override
	public String toString() {
		return millis + "-" + sequence;
	}

}
