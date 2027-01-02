![CElassaoui Bloom](frontend/public/logo.svg)

# CElassaoui Bloom

The latest AI news for IT people, the courses worth following and the certifications that count, with an AI coach that builds a learning plan **and lets you decide**.

**Stack:** Java 17, Spring Boot 4.2, Spring AI 2.1, MCP, Python, LangChain, PostgreSQL + pgvector, Angular 21, Claude

## How it works

```mermaid
flowchart LR
  F[RSS feeds] -- every hour --> B[Spring Boot]
  B -- local E5 vectors --> D[(PostgreSQL + pgvector)]
  A[Angular] -- question --> B
  B -- question + sources --> C[Claude]
  A -- goal --> P[LangChain coach]
  P <-- reasoning --> C
  P -- MCP tools --> B
  B -- suggestions to accept --> A
```

- **News:** nine feeds, sorted by topic. "AI in IT" hides general industry news. One broken source never blocks the others, and it is tried again every five minutes.
- **Courses and certifications:** a hand-picked list in `backend/src/main/resources/catalog.json`. Each entry has the date it was checked. It does not update itself.
- **Ask:** RAG over the three, in English or French, with clickable citations.
- **Search:** by meaning (E5 vectors) and by words (PostgreSQL full text), merged by rank. A small local model then rereads the 12 best candidates and rejects the ones that do not answer. A rare word of the question, such as "Java", counts more than a common one. Price, level and "no coding needed" are real fields, so "the cheapest AWS exam" or "without coding" is a filter, not a guess.
- **My plan:** the coach chooses its own tools, then suggests steps.

## The agent cannot act alone

| MCP tool | Effect |
|---|---|
| `search_courses`, `search_certifications`, `search_news` | Read |
| `suggest_plan_item` | Saves a suggestion, never a plan step |

No tool can accept a suggestion: only the web page does. The agent stops after 10 model calls.

## Run it

Requires Java 17+, Node 22.12+ and Python 3.11+. The first start downloads the embedding model and the reranker (about 270 MB in all).

```bash
./start.sh
```

Then open http://localhost:4300. Without an API key the app runs in demo mode: real news, search and tools, but no generative AI. For answers written by Claude, set `ANTHROPIC_API_KEY` before starting. `CLAUDE_MODEL` changes the model.

Any MCP client can also use the tools at `http://127.0.0.1:8180/mcp`.

## Test it

```bash
cd backend && ./mvnw test
```

```bash
cd agent-python && .venv/bin/pip install -r requirements-dev.txt && .venv/bin/python -m pytest
```

```bash
cd frontend && npx ng test --watch=false
```

`BloomIT` also checks search quality and the plan on a real database. It empties the plan and the articles, so give it a throwaway one:

```bash
cd db-local && DB_PORT=5435 DB_DIR=/tmp/bloom-test node server.mjs
```

```bash
cd backend && BLOOM_IT=true SPRING_PROFILES_ACTIVE=local SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5435/bloom?prepareThreshold=0' ./mvnw test -Dtest=BloomIT
```

## Measure it

Fifty questions in `backend/src/test/resources/eval/questions.json` list the sources each one should find. The news is replaced by 18 invented articles, so the score does not move with the day's news.

**Search** (free, also runs in CI, which fails if the score drops). The report is in `backend/target/eval/search.md`. Start the throwaway database above, then:

```bash
cd backend && BLOOM_IT=true SPRING_PROFILES_ACTIVE=local SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5435/bloom?prepareThreshold=0' ./mvnw test -Dtest=SearchEvalIT
```

| Version | Questions that pass | Off-topic rejected | Mean reciprocal rank |
|---|---|---|---|
| Vectors only | 40 of 50 | 5 of 7 | 0.82 |
| Hybrid search and reranker | 47 of 50 | 7 of 7 | 0.94 |
| Rare words count more, "no coding" is a field | 50 of 50 | 7 of 7 | 1.00 |

**Claude's answers** (real calls, roughly $1 to $3 by estimate, never in CI). Code checks the citations, the facts, the length and the format. A second model, `claude-sonnet-5-6` unless `JUDGE_MODEL` says otherwise, checks that each claim is in the sources, that the question is answered, and the language. Set `ANTHROPIC_API_KEY` yourself, start the same database, then:

```bash
cd backend && BLOOM_EVAL_ANSWERS=true SPRING_PROFILES_ACTIVE=local,claude SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5435/bloom?prepareThreshold=0' ./mvnw test -Dtest=AnswerEvalIT
```

Every answer is kept in `backend/target/eval/answers.json`. Read some: a judge can be wrong too.

The last line was obtained after studying the three failures, so it is flattering. On 24 new questions written before that change, it went from 22 to 23. The questions were written by the author of the search, not taken from real users, and 50 is a small number: a change of one or two questions proves little.

## Limits

- No login: one plan, and the servers only listen on this machine.
- Topics come from keywords, so an article is sometimes filed in the wrong place.
- The reranker underrates news headlines. A general question about the news, without a name or "latest", can find nothing.
- The answers written by Claude can be scored (see above), but have not been yet.
