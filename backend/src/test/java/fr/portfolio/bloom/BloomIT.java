package fr.portfolio.bloom;

import java.time.LocalDate;
import java.util.List;

import fr.portfolio.bloom.catalog.CatalogItem;
import fr.portfolio.bloom.catalog.CatalogItem.Level;
import fr.portfolio.bloom.catalog.CatalogService;
import fr.portfolio.bloom.catalog.Criteria;
import fr.portfolio.bloom.news.NewsService;
import fr.portfolio.bloom.plan.PlanService;
import fr.portfolio.bloom.search.HybridSearch;
import fr.portfolio.bloom.search.Source;
import fr.portfolio.bloom.search.Source.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real database and real embedding model, without the news feeds. It empties plan_item and article, so point DB_URL at a
 * throwaway database (see README).
 */
@EnabledIfEnvironmentVariable(named = "BLOOM_IT", matches = "true")
@SpringBootTest(properties = "bloom.news.feeds=")
@AutoConfigureMockMvc
class BloomIT {

	@Autowired
	CatalogService catalog;

	@Autowired
	HybridSearch search;

	@Autowired
	NewsService news;

	@Autowired
	PlanService plan;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	MockMvc mvc;

	@BeforeEach
	void emptyPlan() {
		jdbc.sql("DELETE FROM plan_item").update();
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			COURSE        | I am a Java developer and want to use Spring AI | ms-genai-java
			COURSE        | learn RAG and vector databases                  | dl-rag
			COURSE        | AI course for non programmers                   | elements-ai
			COURSE        | apprendre à créer un serveur MCP                | anthropic-mcp
			CERTIFICATION | build agents on Azure                           | ms-ai-103
			CERTIFICATION | entry-level AWS exam                            | aws-aif-c01
			CERTIFICATION | certification for machine learning engineers    | gcp-pmle
			""")
	void findsTheRightEntry(Kind kind, String question, String expected) {
		assertThat(catalog.sources(question, kind, 3)).extracting(Source::id).contains(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = { "best pizza recipe", "how to fix my car engine", "recette de crêpes" })
	void findsNothingForAnOffTopicQuestion(String question) {
		for (Kind kind : Kind.values()) {
			assertThat(search.search(question, kind, 3)).isEmpty();
		}
	}

	@Test
	void comparesPricesAndLevels() {
		assertThat(catalog.sources("cheapest AI certification", Kind.CERTIFICATION, 3)).extracting(Source::id)
			.startsWith("gcp-genai-leader", "aws-aif-c01");
		assertThat(catalog.sources("cheapest AWS certification", Kind.CERTIFICATION, 3)).extracting(Source::id)
			.startsWith("aws-aif-c01");
		assertThat(catalog.search("AWS", Kind.CERTIFICATION, new Criteria(Level.ADVANCED, 300, false, false, ""), 5))
			.extracting(CatalogItem::id)
			.contains("aws-aip-c01")
			.doesNotContain("aws-aif-c01");
	}

	@Test
	void showsAnotherLevelRatherThanNothing() {
		assertThat(catalog.sources("advanced course on RAG", Kind.COURSE, 3)).extracting(Source::id).contains("dl-rag");
	}

	@Test
	void findsTheNewestArticlesThatMentionAName() {
		jdbc.sql("DELETE FROM article").update();
		article("Agents at work", "Written with OpenAI models", 3);
		article("OpenAI opens an office", "", 1);
		article("Something else", "", 0);

		assertThat(news.mentioning("openai", 5)).extracting(Source::title)
			.containsExactly("OpenAI opens an office", "Agents at work");
	}

	@Test
	void aSuggestionJoinsThePlanOnlyOnceAccepted() throws Exception {
		LocalDate date = LocalDate.now().plusDays(7);
		assertThat(plan.suggest("hf-agents", date, "Good start")).isTrue();
		assertThat(plan.suggest("hf-agents", date, "Again")).isFalse();
		assertThat(statuses()).containsExactly("SUGGESTED");

		String id = jdbc.sql("SELECT id::text FROM plan_item").query(String.class).single();
		act(id, "complete", 409); // not accepted yet
		act(id, "accept", 200);
		act(id, "accept", 409); // double click
		act(id, "complete", 200);
		assertThat(statuses()).containsExactly("DONE");
	}

	@Test
	void refusesUnknownItemsAndPastDates() throws Exception {
		add("unknown", LocalDate.now().plusDays(1), 400);
		add("hf-agents", LocalDate.now().minusDays(1), 400);
		add("hf-agents", LocalDate.now(), 201);
		// A form sent by another website cannot be JSON.
		mvc.perform(post("/api/plan").contentType(MediaType.APPLICATION_FORM_URLENCODED))
			.andExpect(status().isUnsupportedMediaType());
	}

	private void article(String title, String summary, int daysAgo) {
		jdbc.sql("""
				INSERT INTO article (id, title, url, source, language, summary, topic, published_at)
				VALUES (gen_random_uuid(), :title, 'https://x.test', 'Test', 'en', :summary, 'INDUSTRY', now() - :days * interval '1 day')""")
			.param("title", title)
			.param("summary", summary)
			.param("days", daysAgo)
			.update();
	}

	private List<String> statuses() {
		return jdbc.sql("SELECT status FROM plan_item").query(String.class).list();
	}

	private void act(String id, String action, int expected) throws Exception {
		mvc.perform(post("/api/plan/" + id + "/" + action).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().is(expected));
	}

	private void add(String catalogId, LocalDate date, int expected) throws Exception {
		mvc.perform(post("/api/plan").contentType(MediaType.APPLICATION_JSON)
			.content("{\"catalogId\":\"%s\",\"dueDate\":\"%s\"}".formatted(catalogId, date)))
			.andExpect(status().is(expected));
	}

}
