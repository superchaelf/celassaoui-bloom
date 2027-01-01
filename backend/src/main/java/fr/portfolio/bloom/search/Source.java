package fr.portfolio.bloom.search;

/** A retrieved document, numbered so the answer can cite it as [1], [2]... */
public record Source(int number, Kind kind, String id, String title, String publisher, String url, String excerpt,
		double score) {

	public enum Kind {

		NEWS, COURSE, CERTIFICATION

	}

	public Source withNumber(int newNumber) {
		return new Source(newNumber, kind, id, title, publisher, url, excerpt, score);
	}

}
