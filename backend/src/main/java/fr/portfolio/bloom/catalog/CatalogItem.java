package fr.portfolio.bloom.catalog;

import java.time.LocalDate;
import java.util.List;

import fr.portfolio.bloom.search.Source.Kind;

/** A course or a certification. "note" holds what to know before signing up, and may be null. */
public record CatalogItem(String id, Kind kind, String title, String provider, String url, String level,
		List<String> skills, String cost, String duration, String validity, String pick, String why, String note,
		LocalDate checkedOn) {

	String searchText() {
		return "%s by %s. Level: %s. Skills: %s. Cost: %s. Duration: %s. %s%s".formatted(
				kind == Kind.COURSE ? "Course" : "Certification exam", provider, level, String.join(", ", skills), cost,
				duration, why, note == null ? "" : " " + note);
	}

}
