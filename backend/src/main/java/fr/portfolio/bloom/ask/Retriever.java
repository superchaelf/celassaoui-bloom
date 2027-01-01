package fr.portfolio.bloom.ask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

import fr.portfolio.bloom.catalog.CatalogService;
import fr.portfolio.bloom.catalog.Criteria;
import fr.portfolio.bloom.news.NewsService;
import fr.portfolio.bloom.news.Topic;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import fr.portfolio.bloom.search.Words;

import org.springframework.stereotype.Service;

/** Chooses the sources of an answer. */
@Service
class Retriever {

	/** Search ignores dates, so "what's new?" is answered with the newest headlines instead. */
	private static final Pattern RECENT = Pattern.compile(
			"\\b(latest|newest|recent|recently|today|this week|what'?s new|news|headlines|actualités?|actus?|nouveautés|nouvelles|aujourd'hui|cette semaine)\\b",
			Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

	private static final Pattern CERTIFICATION = Pattern.compile("\\b(certif\\w*|exams?|examens?)",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern COURSE = Pattern.compile(
			"\\b(courses?|(?<!machine )(?<!deep )learn\\w*|training|tutorials?|cours|formations?|apprendre)\\b", Pattern.CASE_INSENSITIVE);

	private final HybridSearch search;

	private final CatalogService catalog;

	private final NewsService news;

	Retriever(HybridSearch search, CatalogService catalog, NewsService news) {
		this.search = search;
		this.catalog = catalog;
		this.news = news;
	}

	List<Source> retrieve(String rawQuestion) {
		String question = rawQuestion.replace('’', '\'');
		boolean certification = CERTIFICATION.matcher(question).find();
		boolean course = COURSE.matcher(question).find();
		List<Source> found = new ArrayList<>();
		if (certification) {
			found.addAll(catalog.sources(question, Kind.CERTIFICATION, 5));
		}
		if (course) {
			found.addAll(catalog.sources(question, Kind.COURSE, 5));
		}
		if (RECENT.matcher(question).find()) {
			List<Source> newest = newest(question);
			found.addAll(newest);
			search.search(question, Kind.NEWS, 3)
				.stream()
				.filter(close -> newest.stream().noneMatch(n -> n.id().equals(close.id())))
				.forEach(found::add);
		}
		if (found.isEmpty() && (certification || course) && !Criteria.in(question).none()) {
			return List.of(); // nothing at this price or level: say so rather than answer another question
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

	/** "What's new at OpenAI?": the newest articles naming it. If few do, the newest ones of the same topic. */
	private List<Source> newest(String question) {
		String subject = Words.important(question);
		if (subject.isEmpty()) {
			return news.headlines(6);
		}
		List<Source> newest = new ArrayList<>(news.mentioning(subject, 6));
		Topic topic = Topic.of(question, "", Topic.INDUSTRY);
		if (newest.size() < 3 && topic != Topic.INDUSTRY) {
			news.headlines(topic, 6)
				.stream()
				.filter(headline -> newest.stream().noneMatch(n -> n.id().equals(headline.id())))
				.limit(6 - newest.size())
				.forEach(newest::add);
		}
		return newest;
	}

}
