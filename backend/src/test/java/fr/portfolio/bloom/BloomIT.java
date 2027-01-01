package fr.portfolio.bloom;

import java.time.LocalDate;
import java.util.List;

import fr.portfolio.bloom.catalog.CatalogItem;
import fr.portfolio.bloom.catalog.CatalogService;
import fr.portfolio.bloom.plan.PlanService;
import fr.portfolio.bloom.search.Source.Kind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
 * Real database and real embedding model, without the news feeds. It empties plan_item, so point DB_URL at a
 * throwaway database (see README).
 */
@EnabledIfEnvironmentVariable(named = "BLOOM_IT", matches = "true")
@SpringBootTest(properties = "bloom.news.feeds=")
@AutoConfigureMockMvc
class BloomIT {

	@Autowired
	CatalogService catalog;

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
		assertThat(catalog.search(question, kind, 3)).extracting(CatalogItem::id).contains(expected);
	}

	@Test
	void findsNothingForAnOffTopicQuestion() {
		assertThat(catalog.search("best pizza recipe", Kind.COURSE, 3)).isEmpty();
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
