package fr.portfolio.bloom.ask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import fr.portfolio.bloom.news.NewsService;
import fr.portfolio.bloom.news.Topic;
import fr.portfolio.bloom.search.SemanticSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;

import org.springframework.stereotype.Service;

/** Chooses the sources of an answer. */
@Service
class Retriever {

	/** Vector search ignores dates, so "what's new?" is answered with the newest headlines instead. */
	private static final Pattern RECENT = Pattern.compile(
			"\\b(latest|newest|recent|today|this week|what'?s new|news|headlines|actualités?|actus?|nouveautés|nouvelles|aujourd'hui|cette semaine)\\b",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private static final Pattern CERTIFICATION = Pattern.compile("\\b(certif\\w*|exams?|examens?)",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern COURSE = Pattern.compile(
			"\\b(courses?|learn\\w*|training|tutorials?|cours|formations?|apprendre)\\b", Pattern.CASE_INSENSITIVE);

	private final SemanticSearch search;

	private final NewsService news;

	Retriever(SemanticSearch search, NewsService news) {
		this.search = search;
		this.news = news;
	}

	List<Source> retrieve(String rawQuestion) {
		String question = rawQuestion.replace('’', '\'');
		boolean certification = CERTIFICATION.matcher(question).find();
		boolean course = COURSE.matcher(question).find();
		List<Source> found = new ArrayList<>();
		if (certification) {
			found.addAll(search.search(question, Kind.CERTIFICATION, 5));
		}
		if (course) {
			found.addAll(search.search(question, Kind.COURSE, 5));
		}
		if (RECENT.matcher(question).find()) {
			// "What's new in agents?": the newest articles on that topic, then the closest ones in meaning.
			Topic topic = Topic.of(question, "", Topic.INDUSTRY);
			List<Source> headlines = topic == Topic.INDUSTRY ? news.headlines(6) : news.headlines(topic, 6);
			found.addAll(headlines);
			search.search(question, Kind.NEWS, 3)
				.stream()
				.filter(close -> headlines.stream().noneMatch(h -> h.id().equals(close.id())))
				.forEach(found::add);
		}
		if (found.isEmpty()) {
			for (Kind kind : Kind.values()) {
				found.addAll(search.search(question, kind, 3));
			}
			found.sort(Comparator.comparingDouble(Source::score).reversed());
		}
		List<Source> numbered = new ArrayList<>();
		for (Source source : found) {
			numbered.add(source.withNumber(numbered.size() + 1));
		}
		return numbered;
	}

}
